package dev.game.rotation.modes;

import dev.game.rotation.Rotation;
import net.minecraft.world.entity.LivingEntity;

public interface AimContext {

    float attackRange();

    float preRange();

    boolean canAttack(LivingEntity target, long cooldownMsOffset);

    long msSinceAttack();

    Rotation serverRotation();

    boolean isRotating();

    Rotation camera();

    boolean swingJustStarted();
}
