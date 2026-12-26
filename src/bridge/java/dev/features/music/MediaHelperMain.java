package dev.features.music;

import dev.redstones.mediaplayerinfo.IMediaSession;
import dev.redstones.mediaplayerinfo.MediaInfo;
import dev.redstones.mediaplayerinfo.MediaPlayerInfo;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class MediaHelperMain {
    private MediaHelperMain() {
    }

    public static void main(String[] args) throws Exception {
        PrintStream out = new PrintStream(System.out, false, StandardCharsets.UTF_8);
        System.setOut(System.err);
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        Map<String, byte[]> lastArt = new HashMap<>();
        Base64.Encoder b64 = Base64.getEncoder();
        String line;
        while ((line = in.readLine()) != null) {
            if (line.equals("poll")) {
                List<IMediaSession> sessions = MediaPlayerInfo.Instance.getMediaSessions();
                StringBuilder sb = new StringBuilder();
                sb.append("N ").append(sessions.size()).append('\n');
                for (IMediaSession session : sessions) {
                    MediaInfo media = session.getMedia();
                    String owner = session.getOwner();
                    byte[] png = media.getArtworkPng();
                    String art;
                    if (png == null || png.length == 0) {
                        art = "-";
                        lastArt.remove(owner);
                    } else if (Arrays.equals(lastArt.get(owner), png)) {
                        art = "=";
                    } else {
                        art = b64.encodeToString(png);
                        lastArt.put(owner, png);
                    }
                    sb.append(text(b64, owner)).append('\t')
                        .append(text(b64, media.getTitle())).append('\t')
                        .append(text(b64, media.getArtist())).append('\t')
                        .append(media.getPosition()).append('\t')
                        .append(media.getDuration()).append('\t')
                        .append(media.getPlaying()).append('\t')
                        .append(art).append('\n');
                }
                out.print(sb);
                out.flush();
            } else if (line.startsWith("vol ")) {
                try {
                    volumeKey(line.endsWith("up"));
                } catch (Throwable ignored) {
                }
                out.print("ok\n");
                out.flush();
            } else if (line.equals("vget")) {
                float level = -1;
                try {
                    level = CoreAudio.get();
                } catch (Throwable ignored) {
                }
                out.print("v " + level + "\n");
                out.flush();
            } else if (line.startsWith("vset ")) {
                try {
                    CoreAudio.set(Math.clamp(Float.parseFloat(line.substring(5).trim()), 0f, 1f));
                } catch (Throwable ignored) {
                }
                out.print("ok\n");
                out.flush();
            } else if (line.startsWith("ctl ")) {
                String[] parts = line.split(" ");
                if (parts.length == 3) {
                    String owner = new String(Base64.getDecoder().decode(parts[2]), StandardCharsets.UTF_8);
                    for (IMediaSession session : MediaPlayerInfo.Instance.getMediaSessions()) {
                        if (!session.getOwner().equals(owner)) continue;
                        switch (parts[1]) {
                            case "play" -> session.playPause();
                            case "next" -> session.next();
                            case "prev" -> session.previous();
                            default -> {
                            }
                        }
                        break;
                    }
                }
                out.print("ok\n");
                out.flush();
            }
        }
    }

    private static java.lang.invoke.MethodHandle keybdEvent;

    private static void volumeKey(boolean up) throws Throwable {
        if (!System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win")) return;
        if (keybdEvent == null) {
            java.lang.foreign.Linker linker = java.lang.foreign.Linker.nativeLinker();
            java.lang.foreign.SymbolLookup user32 = java.lang.foreign.SymbolLookup.libraryLookup("user32", java.lang.foreign.Arena.global());
            keybdEvent = linker.downcallHandle(user32.find("keybd_event").orElseThrow(), java.lang.foreign.FunctionDescriptor.ofVoid(
                java.lang.foreign.ValueLayout.JAVA_BYTE, java.lang.foreign.ValueLayout.JAVA_BYTE, java.lang.foreign.ValueLayout.JAVA_INT, java.lang.foreign.ValueLayout.JAVA_LONG));
        }
        byte key = (byte) (up ? 0xAF : 0xAE);
        keybdEvent.invokeExact(key, (byte) 0, 0, 0L);
        keybdEvent.invokeExact(key, (byte) 0, 2, 0L);
    }

    private static final class CoreAudio {
        private static final java.lang.foreign.Linker LINKER = java.lang.foreign.Linker.nativeLinker();
        private static final java.lang.foreign.AddressLayout PTR = java.lang.foreign.ValueLayout.ADDRESS;
        private static final java.lang.foreign.ValueLayout.OfInt INT = java.lang.foreign.ValueLayout.JAVA_INT;
        private static final int CLSCTX_ALL = 0x17;
        private static java.lang.invoke.MethodHandle coCreateInstance;

        private CoreAudio() {
        }

        static float get() throws Throwable {
            try (java.lang.foreign.Arena arena = java.lang.foreign.Arena.ofConfined()) {
                java.lang.foreign.MemorySegment volume = endpointVolume(arena);
                try {
                    java.lang.foreign.MemorySegment level = arena.allocate(java.lang.foreign.ValueLayout.JAVA_FLOAT);
                    check((int) call(volume, 9, java.lang.foreign.FunctionDescriptor.of(INT, PTR, PTR), volume, level));
                    java.lang.foreign.MemorySegment muted = arena.allocate(INT);
                    if ((int) call(volume, 15, java.lang.foreign.FunctionDescriptor.of(INT, PTR, PTR), volume, muted) >= 0 && muted.get(INT, 0) != 0) return 0;
                    return level.get(java.lang.foreign.ValueLayout.JAVA_FLOAT, 0);
                } finally {
                    release(volume);
                }
            }
        }

        static void set(float level) throws Throwable {
            try (java.lang.foreign.Arena arena = java.lang.foreign.Arena.ofConfined()) {
                java.lang.foreign.MemorySegment volume = endpointVolume(arena);
                try {
                    check((int) call(volume, 7, java.lang.foreign.FunctionDescriptor.of(INT, PTR, java.lang.foreign.ValueLayout.JAVA_FLOAT, PTR),
                        volume, level, java.lang.foreign.MemorySegment.NULL));
                    if (level > 0) call(volume, 14, java.lang.foreign.FunctionDescriptor.of(INT, PTR, INT, PTR), volume, 0, java.lang.foreign.MemorySegment.NULL);
                } finally {
                    release(volume);
                }
            }
        }

        private static java.lang.foreign.MemorySegment endpointVolume(java.lang.foreign.Arena arena) throws Throwable {
            if (!System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win")) throw new UnsupportedOperationException();
            if (coCreateInstance == null) {
                java.lang.foreign.SymbolLookup ole32 = java.lang.foreign.SymbolLookup.libraryLookup("ole32", java.lang.foreign.Arena.global());
                java.lang.invoke.MethodHandle init = LINKER.downcallHandle(ole32.find("CoInitializeEx").orElseThrow(),
                    java.lang.foreign.FunctionDescriptor.of(INT, PTR, INT));
                int ignored = (int) init.invokeExact(java.lang.foreign.MemorySegment.NULL, 0);
                coCreateInstance = LINKER.downcallHandle(ole32.find("CoCreateInstance").orElseThrow(),
                    java.lang.foreign.FunctionDescriptor.of(INT, PTR, PTR, INT, PTR, PTR));
            }
            java.lang.foreign.MemorySegment out = arena.allocate(PTR);
            check((int) coCreateInstance.invokeExact(guid(arena, "BCDE0395-E52F-467C-8E3D-C4579291692E"), java.lang.foreign.MemorySegment.NULL, CLSCTX_ALL,
                guid(arena, "A95664D2-9614-4F35-A746-DE8DB63617E6"), out));
            java.lang.foreign.MemorySegment enumerator = out.get(PTR, 0);
            java.lang.foreign.MemorySegment device;
            try {
                check((int) call(enumerator, 4, java.lang.foreign.FunctionDescriptor.of(INT, PTR, INT, INT, PTR), enumerator, 0, 1, out));
                device = out.get(PTR, 0);
            } finally {
                release(enumerator);
            }
            try {
                check((int) call(device, 3, java.lang.foreign.FunctionDescriptor.of(INT, PTR, PTR, INT, PTR, PTR), device,
                    guid(arena, "5CDF2C82-841E-4546-9722-0CF74078229A"), CLSCTX_ALL, java.lang.foreign.MemorySegment.NULL, out));
                return out.get(PTR, 0);
            } finally {
                release(device);
            }
        }

        private static Object call(java.lang.foreign.MemorySegment object, int slot, java.lang.foreign.FunctionDescriptor descriptor, Object... args) throws Throwable {
            if (object.address() == 0) throw new IllegalStateException("null COM object");
            java.lang.foreign.MemorySegment vtable = object.reinterpret(PTR.byteSize()).get(PTR, 0);
            java.lang.foreign.MemorySegment function = vtable.reinterpret(PTR.byteSize() * (slot + 1)).getAtIndex(PTR, slot);
            return LINKER.downcallHandle(function, descriptor).invokeWithArguments(args);
        }

        private static void release(java.lang.foreign.MemorySegment object) {
            try {
                if (object.address() != 0) call(object, 2, java.lang.foreign.FunctionDescriptor.of(INT, PTR), object);
            } catch (Throwable ignored) {
            }
        }

        private static void check(int hresult) {
            if (hresult < 0) throw new IllegalStateException("HRESULT 0x" + Integer.toHexString(hresult));
        }

        private static java.lang.foreign.MemorySegment guid(java.lang.foreign.Arena arena, String text) {
            String hex = text.replace("-", "");
            java.lang.foreign.MemorySegment guid = arena.allocate(16, 4);
            guid.set(INT, 0, (int) Long.parseLong(hex.substring(0, 8), 16));
            guid.set(java.lang.foreign.ValueLayout.JAVA_SHORT, 4, (short) Integer.parseInt(hex.substring(8, 12), 16));
            guid.set(java.lang.foreign.ValueLayout.JAVA_SHORT, 6, (short) Integer.parseInt(hex.substring(12, 16), 16));
            for (int i = 0; i < 8; i++) {
                guid.set(java.lang.foreign.ValueLayout.JAVA_BYTE, 8 + i, (byte) Integer.parseInt(hex.substring(16 + i * 2, 18 + i * 2), 16));
            }
            return guid;
        }
    }

    private static String text(Base64.Encoder b64, String value) {
        return b64.encodeToString((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
    }
}
