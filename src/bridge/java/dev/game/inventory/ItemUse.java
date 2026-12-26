package dev.game.inventory;

import dev.game.rotation.Rotation;
import dev.game.rotation.RotationDriver;
import dev.game.rotation.RotationProcess;
import dev.game.rotation.RotationRequest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;

public final class ItemUse {
    private ItemUse() {
    }

    public static void use() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null) return;
        mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
    }

    public static boolean lookDown(float pitch, int priority) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return false;
        new RotationRequest(new Rotation(player.getYRot(), pitch))
            .priority(priority)
            .silent(false)
            .speed(60)
            .driver(RotationDriver.INSTANT)
            .timeout(4)
            .submit();
        return Math.abs(player.getXRot() - pitch) < 3 && Math.abs(RotationProcess.get().getServerRotation().pitch() - pitch) < 3;
    }
}
