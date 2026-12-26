package dev.mixin.client;

import com.mojang.blaze3d.Blaze3D;
import com.mojang.logging.LogUtils;
import com.sun.jna.platform.win32.Shell32;
import com.sun.jna.platform.win32.WinUser;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;

@Mixin(Blaze3D.class)
public abstract class Blaze3DPathMixin {
    @Inject(method = "openPath", at = @At("HEAD"), cancellable = true)
    private static void ruhtles$openWindowsPath(Path path, CallbackInfo ci) {
        if (Util.getPlatform() != Util.OS.WINDOWS || path.getFileSystem() != FileSystems.getDefault()) return;

        // Minecraft runs with AWT headless. Send a native directory path directly to the Windows shell.
        Path target = path.toAbsolutePath().normalize();
        Util.nonCriticalIoPool().execute(() -> {
            try {
                if (Files.isDirectory(target)) {
                    long result = Shell32.INSTANCE.ShellExecute(null, "open", target.toString(), null, null, WinUser.SW_SHOWNORMAL).longValue();
                    if (result > 32) return;
                    LogUtils.getLogger().warn("Windows shell could not open folder {} (code {})", target, result);
                }
            } catch (RuntimeException | LinkageError e) {
                LogUtils.getLogger().warn("Could not open folder {} through the Windows shell", target, e);
            }
            Blaze3D.openUri(target.toUri());
        });
        ci.cancel();
    }
}
