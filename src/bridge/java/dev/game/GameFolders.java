package dev.game;

import com.mojang.blaze3d.Blaze3D;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class GameFolders {
    private GameFolders() {
    }

    public static Path mods() {
        String override = System.getProperty("fabric.modsFolder");
        return override == null ? FabricLoader.getInstance().getGameDir().resolve("mods") : Path.of(override);
    }

    public static boolean open(Path directory) {
        try {
            Files.createDirectories(directory);
            Blaze3D.openPath(directory);
            return true;
        } catch (IOException | SecurityException e) {
            LogUtils.getLogger().warn("Could not prepare folder {}", directory, e);
            return false;
        }
    }
}
