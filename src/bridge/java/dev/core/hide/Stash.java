package dev.core.hide;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Hides the client data folders ({@code <gameDir>/ruhtles} and {@code <gameDir>/baritone}) on {@code .unhook} and brings
 * them back on the next launch — obfuscated so the stash is not recognisable at a glance.
 *
 * <p>Each folder is copied, file by file, into a stash folder with a random, innocuous name (a bare hex string, nothing
 * containing "ruhtles" or "baritone") in the system temp directory, and every byte is XOR'd with an embedded key
 * ({@link #KEY}) so accounts/config/scripts/waypoints become opaque bytes on disk; the original file is deleted as it is
 * copied. Restore reverses the XOR (it is symmetric: {@code x ^ k ^ k == x}) to reproduce the exact original bytes at
 * the exact original paths. The cache the compiler keeps open lives outside these folders (in temp), so there is nothing
 * to lock the copy; anything that nevertheless fails is retried by a JVM shutdown hook at process exit.
 *
 * <p>A single marker file with a fixed, neutral name ({@link #MARKER_NAME}) in the temp directory maps each stash back
 * to its original. Its contents (the paths) are XOR'd with the same key so they too are opaque, and the marker persists
 * until the restore succeeds, so a crash between hide and the next launch is harmless.
 *
 * <p>XOR here is obfuscation, not encryption — the key ships in the mod. The goal is only that the stash is not readable
 * at a glance and not obviously ours.
 */
public final class Stash {
    /** Fixed, neutral marker name (no "ruhtles"/"baritone"), so the next launch can always find it. */
    private static final String MARKER_NAME = "~a7f3c1d9.tmp";

    /** Embedded obfuscation key, cycled over the bytes. Not a secret (it is in the mod); just makes the stash opaque. */
    private static final byte[] KEY = {
        (byte) 0x7A, (byte) 0xC4, (byte) 0x19, (byte) 0xE2, (byte) 0x5B, (byte) 0x8F, (byte) 0x03, (byte) 0xD1,
        (byte) 0x66, (byte) 0x2E, (byte) 0xB9, (byte) 0x40, (byte) 0xF7, (byte) 0x1C, (byte) 0xA5, (byte) 0x93,
        (byte) 0x08, (byte) 0xDE, (byte) 0x71, (byte) 0x3B, (byte) 0xC6, (byte) 0x9A, (byte) 0x2D, (byte) 0x54
    };

    private static volatile boolean hookRegistered;

    private Stash() {
    }

    private static Path marker() {
        return tmp().resolve(MARKER_NAME);
    }

    private static Path tmp() {
        return Paths.get(System.getProperty("java.io.tmpdir", "."));
    }

    /** A fresh random, innocuous stash folder name under temp (nothing that names the client). */
    private static Path randomStash() {
        return tmp().resolve(UUID.randomUUID().toString().replace("-", ""));
    }

    /**
     * Records the folders that must be moved away and arranges for the obfuscated move. The marker is written now; the
     * move is attempted immediately (best effort, after releasing our holds) and whatever remains is performed by a JVM
     * shutdown hook at process exit. Best effort throughout.
     *
     * @return true if a marker was written (the folders will be restored on the next launch).
     */
    public static boolean hide(Path... folders) {
        try {
            List<Path[]> pairs = new ArrayList<>();
            for (Path folder : folders) {
                if (folder != null && Files.isDirectory(folder)) pairs.add(new Path[] { folder, randomStash() });
            }
            if (pairs.isEmpty()) return false;

            // Write the (obfuscated) marker up front: stash dir, then original dir, one pair per two lines.
            StringBuilder body = new StringBuilder();
            for (Path[] pair : pairs) {
                body.append(pair[1].toAbsolutePath()).append('\n').append(pair[0].toAbsolutePath()).append('\n');
            }
            byte[] markerBytes = body.toString().getBytes(StandardCharsets.UTF_8);
            xor(markerBytes);
            Files.write(marker(), markerBytes);

            // Release our own holds (stop + dispose the Kotlin compiler) so nothing of ours touches the folders.
            releaseHolds();

            boolean allDone = true;
            for (Path[] pair : pairs) {
                if (!stashOne(pair[0], pair[1])) allDone = false;
            }

            // Anything still in place is retried at exit, when any stray handle is freed.
            if (!allDone) registerShutdownMove(pairs);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Copies one folder into its stash, XOR'ing every file and deleting the originals as it goes. Returns true when the
     * original folder no longer exists (fully hidden); false (e.g. a locked file could not be moved) asks for a retry.
     */
    private static boolean stashOne(Path folder, Path stash) {
        try {
            if (!Files.isDirectory(folder)) return true;
            Files.createDirectories(stash);
            boolean complete = xorCopyTree(folder, stash);
            try {
                Files.deleteIfExists(folder); // succeeds only once it is empty
            } catch (IOException ignored) {
            }
            return complete && !Files.exists(folder);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void registerShutdownMove(List<Path[]> pairs) {
        if (hookRegistered) return;
        hookRegistered = true;
        try {
            List<Path[]> copy = new ArrayList<>(pairs);
            Runtime.getRuntime().addShutdownHook(new Thread(() -> moveAtExit(copy), "jvm-cleanup"));
        } catch (Throwable ignored) {
        }
    }

    /** Runs at JVM exit: release holds once more, then retry the leftover folders for a short while as handles free. */
    private static void moveAtExit(List<Path[]> pairs) {
        try {
            releaseHolds();
            System.gc();
            for (int attempt = 0; attempt < 25; attempt++) {
                boolean remaining = false;
                for (Path[] pair : pairs) {
                    if (!Files.exists(pair[0])) continue;   // already moved
                    if (!stashOne(pair[0], pair[1])) remaining = true;
                }
                if (!remaining) return;
                try {
                    Thread.sleep(80);
                } catch (InterruptedException e) {
                    return;
                }
                System.gc();
            }
        } catch (Throwable ignored) {
        }
    }

    /** Stops the script compiler and disposes it so nothing of ours keeps touching the folders during the move. */
    private static void releaseHolds() {
        try {
            dev.scripting.ScriptManager.get().shutdown();
        } catch (Throwable ignored) {
        }
    }

    /**
     * If a marker is present, de-obfuscates each stashed folder back to its original location (byte-exact) and deletes
     * the marker. Safe to call on every launch; does nothing when no marker exists. Must run before anything reads the
     * data folders.
     */
    public static void restoreOnLaunch() {
        try {
            Path marker = marker();
            if (!Files.isRegularFile(marker)) return;
            byte[] bytes = Files.readAllBytes(marker);
            xor(bytes);
            String[] lines = new String(bytes, StandardCharsets.UTF_8).split("\n", -1);
            for (int i = 0; i + 1 < lines.length; i += 2) {
                String stashLine = lines[i];
                String originalLine = lines[i + 1];
                if (stashLine.isBlank() || originalLine.isBlank()) continue;
                restoreOne(Paths.get(stashLine.trim()), Paths.get(originalLine.trim()));
            }
            Files.deleteIfExists(marker);
        } catch (Throwable ignored) {
        }
    }

    private static void restoreOne(Path stash, Path original) {
        try {
            if (!Files.isDirectory(stash)) return;
            if (Files.exists(original)) {
                // Leftovers (e.g. a locked file the move could not take) or a fresh folder: clear the way.
                Path aside = original.resolveSibling(original.getFileName() + "-conflict-" + Long.toHexString(System.nanoTime()));
                try {
                    plainMove(original, aside);
                } catch (Throwable keep) {
                    deleteRecursively(original);
                }
            }
            Files.createDirectories(original.getParent());
            Files.createDirectories(original);
            xorCopyTree(stash, original); // de-XOR back to the exact original bytes
            deleteRecursively(stash);
        } catch (Throwable ignored) {
        }
    }

    // ---- obfuscated copy ----

    /** XORs {@code data} in place with the embedded key, cycled from offset 0. Symmetric: applying it twice is identity. */
    private static void xor(byte[] data) {
        for (int i = 0; i < data.length; i++) {
            data[i] ^= KEY[i % KEY.length];
        }
    }

    /**
     * Copies the tree at {@code from} into {@code to}, XOR'ing every file's bytes and deleting each source file (and
     * then the emptied source directories) as it goes. Returns true when the whole tree was copied and removed.
     */
    private static boolean xorCopyTree(Path from, Path to) {
        boolean ok = true;
        List<Path> children;
        try (Stream<Path> list = Files.list(from)) {
            children = list.toList();
        } catch (IOException e) {
            return false;
        }
        for (Path child : children) {
            Path dest = to.resolve(child.getFileName().toString());
            try {
                if (Files.isDirectory(child)) {
                    Files.createDirectories(dest);
                    ok &= xorCopyTree(child, dest);
                    try {
                        Files.deleteIfExists(child); // only once it is empty
                    } catch (IOException ignored) {
                        ok = false;
                    }
                } else {
                    byte[] bytes = Files.readAllBytes(child);
                    xor(bytes);
                    Files.write(dest, bytes); // CREATE + TRUNCATE: a retry simply rewrites
                    Files.delete(child);
                }
            } catch (Throwable locked) {
                ok = false; // leave the source in place; the shutdown hook retries
            }
        }
        return ok;
    }

    // ---- plain moves used by restore for the conflict folder ----

    private static void plainMove(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException retry) {
            Files.move(from, to);
        }
    }

    private static void deleteRecursively(Path root) {
        if (root == null || !Files.exists(root)) return;
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }
}
