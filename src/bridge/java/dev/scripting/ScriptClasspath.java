package dev.scripting;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The classpath the Kotlin compiler sees: everything the game runs with. Under Knot the libraries bundled jar-in-jar
 * (Kotlin itself, Baritone, Fabric API modules...) live only in memory, so the nested jars of every mod jar are copied
 * once into a {@code classpath} subfolder of the compiler cache (kept outside the data folder); the classes still come from the game's class loader at
 * run time.
 */
final class ScriptClasspath {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles-scripts");

    private ScriptClasspath() {
    }

    static List<File> build(Path cache) {
        Set<File> out = new LinkedHashSet<>();
        String cp = System.getProperty("java.class.path", "");
        for (String entry : cp.split(File.pathSeparator)) {
            if (entry.isBlank()) continue;
            File file = new File(entry);
            if (file.exists()) out.add(canonical(file));
        }

        List<Path> jars = new ArrayList<>();
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            try {
                ModOrigin origin = mod.getOrigin();
                if (origin.getKind() != ModOrigin.Kind.PATH) continue;
                for (Path path : origin.getPaths()) {
                    if (path.getFileSystem() != FileSystems.getDefault() || !Files.exists(path)) continue;
                    out.add(canonical(path.toFile()));
                    if (Files.isRegularFile(path) && path.toString().endsWith(".jar")) jars.add(path);
                }
            } catch (Throwable t) {
                LOGGER.debug("No origin for mod {}", mod.getMetadata().getId(), t);
            }
        }

        Path nested = cache.resolve("classpath");
        for (Path jar : jars) extractNested(jar, nested, out, 0);
        return new ArrayList<>(out);
    }

    private static void extractNested(Path jar, Path into, Set<File> out, int depth) {
        if (depth > 3) return;
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (entry.isDirectory() || !name.startsWith("META-INF/jars/") || !name.endsWith(".jar")) continue;
                String fileName = name.substring(name.lastIndexOf('/') + 1);
                Path target = into.resolve(fileName);
                if (!Files.isRegularFile(target) || Files.size(target) != entry.getSize()) {
                    Files.createDirectories(into);
                    Path temp = into.resolve(fileName + ".tmp");
                    try (InputStream in = zip.getInputStream(entry)) {
                        Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
                    }
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                }
                out.add(canonical(target.toFile()));
                extractNested(target, into, out, depth + 1);
            }
        } catch (IOException e) {
            LOGGER.warn("Could not read nested jars of {}", jar, e);
        }
    }

    private static File canonical(File file) {
        try {
            return file.getCanonicalFile();
        } catch (IOException e) {
            return file.getAbsoluteFile();
        }
    }
}
