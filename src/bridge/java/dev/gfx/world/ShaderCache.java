package dev.gfx.world;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

public final class ShaderCache {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/shader-cache");
    private static final Path DIR = FabricLoader.getInstance().getGameDir().resolve("ruhtles").resolve("shader-cache");
    private static volatile @Nullable String salt;
    private static volatile boolean broken;

    private ShaderCache() {
    }

    private static synchronized String salt() {
        String value = salt;
        if (value != null) return value;
        StringBuilder all = new StringBuilder("v1|");
        Map<String, String> mods = new TreeMap<>();
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            mods.put(mod.getMetadata().getId(), mod.getMetadata().getVersion().getFriendlyString());
        }
        mods.forEach((id, version) -> all.append(id).append('=').append(version).append(';'));
        // The Fabric mod ID differs from the resource namespace.
        FabricLoader.getInstance().getModContainer("dev").flatMap(mod -> mod.findPath("assets/ruhtles/shaders")).ifPresent(root -> {
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(Files::isRegularFile).sorted().forEach(file -> {
                    try {
                        all.append(root.relativize(file).toString().replace('\\', '/')).append(':')
                            .append(hash(Files.readAllBytes(file))).append(';');
                    } catch (Exception ignored) {
                    }
                });
            } catch (Exception ignored) {
            }
        });
        value = hash(all.toString().getBytes(StandardCharsets.UTF_8));
        salt = value;
        return value;
    }

    private static String hash(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static String key(String name, String source, String type, Map<String, String> defines, Iterable<String> flags, boolean zeroToOne, boolean drawParameters) {
        StringBuilder text = new StringBuilder(salt()).append('|').append(name).append('|').append(type).append('|')
            .append(zeroToOne).append(drawParameters).append('|');
        new TreeMap<>(defines).forEach((k, v) -> text.append(k).append('=').append(v).append(';'));
        for (String flag : flags) text.append(flag).append(';');
        text.append('|').append(source);
        return hash(text.toString().getBytes(StandardCharsets.UTF_8));
    }

    public static @Nullable ByteBuffer load(String key) {
        if (broken) return null;
        try {
            Path file = DIR.resolve(key + ".spv");
            if (!Files.isRegularFile(file)) return null;
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length < 20 || (bytes[0] & 0xFF) != 0x03 || (bytes[1] & 0xFF) != 0x02 || (bytes[2] & 0xFF) != 0x23 || (bytes[3] & 0xFF) != 0x07) return null;
            ByteBuffer buffer = MemoryUtil.memAlloc(bytes.length);
            buffer.put(bytes).flip();
            return buffer;
        } catch (Exception e) {
            return null;
        }
    }

    public static void store(String key, ByteBuffer spv) {
        if (broken) return;
        try {
            Files.createDirectories(DIR);
            byte[] bytes = new byte[spv.remaining()];
            spv.duplicate().get(bytes);
            Path temp = Files.createTempFile(DIR, key, ".tmp");
            Files.write(temp, bytes);
            Files.move(temp, DIR.resolve(key + ".spv"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            broken = true;
            LOGGER.warn("Shader cache turned off, could not write it", e);
        }
    }
}
