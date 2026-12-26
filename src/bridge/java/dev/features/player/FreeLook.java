package dev.features.player;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ModeSetting;
import dev.core.event.bus.EventHandler;
import dev.game.rotation.MoveFix;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationDriver;
import dev.game.rotation.RotationProcess;
import dev.game.rotation.RotationRequest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import org.jspecify.annotations.Nullable;

import java.util.List;

public class FreeLook extends Module {

    private static final int PRIORITY = 10;

    private final ModeSetting move = add(new ModeSetting("Move", "Where walking goes while free looking",
            "Body", List.of("Body", "Camera")));

    private @Nullable Rotation held;
    private @Nullable LocalPlayer heldFor;

    public FreeLook() {
        super("FreeLook", "Look around freely while your body keeps facing forward", Category.PLAYER);
    }

    @Override
    protected void onEnable() {
        held = null;
        heldFor = null;
    }

    @Override
    protected void onDisable() {
        RotationProcess.get().stopRotation(PRIORITY);
        held = null;
        heldFor = null;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        if (held == null || heldFor != player) {
            held = Rotation.fromPlayer(player);
            heldFor = player;
        }

        new RotationRequest(held)
                .priority(PRIORITY)
                .silent(true)
                .gcd(false)
                .driver(RotationDriver.HOLD)
                .moveFix(move.is("Body") ? MoveFix.FOCUSED : MoveFix.FREE)
                .submit();
    }
}
