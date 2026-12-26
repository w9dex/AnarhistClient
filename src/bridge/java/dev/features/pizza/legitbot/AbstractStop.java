package dev.features.pizza.legitbot;

import dev.core.module.Category;
import dev.core.module.Module;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

public abstract class AbstractStop extends Module {
    protected AbstractStop(String name, String description, Category category) {
        super(name, description, category);
    }

    public static void brake(LocalPlayer player) {
        if (!player.onGround()) return;
        Vec3 v = player.getDeltaMovement();
        player.setDeltaMovement(0, v.y, 0);
    }
}
