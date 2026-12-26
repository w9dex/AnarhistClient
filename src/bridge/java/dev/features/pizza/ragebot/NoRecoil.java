package dev.features.pizza.ragebot;

import dev.boot.Ruhtles;
import dev.core.module.Category;
import dev.core.module.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

public class NoRecoil extends Module {
    private static float savedYaw;
    private static float savedPitch;
    private static boolean saved;

    public NoRecoil() {
        super("NoRecoil", "Keeps your aim when the server kicks the camera on a shot", Category.RAGEBOT);
    }

    public static boolean active() {
        NoRecoil module = Ruhtles.MODULES.get(NoRecoil.class);
        return module != null && module.isEnabled();
    }

    public static void before() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!active() || player == null || !Minecraft.getInstance().isSameThread()) return;
        savedYaw = player.getYRot();
        savedPitch = player.getXRot();
        saved = true;
    }

    public static void after() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!saved || player == null) return;
        saved = false;
        if (!active()) return;
        player.setYRot(savedYaw);
        player.setXRot(savedPitch);
        player.yRotO = savedYaw;
        player.xRotO = savedPitch;
    }
}
