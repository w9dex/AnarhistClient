package dev.game.rotation;

import net.minecraft.client.player.LocalPlayer;

public record RotationContext(
        LocalPlayer player,
        Rotation current,
        Rotation previous,
        Rotation start,
        Rotation target,
        float yawSpeed,
        float pitchSpeed,
        int tick,
        boolean returning,
        Rotation velocity
) {
    public float distance() {
        return current.distanceTo(target);
    }

    public float deltaYaw() {
        return current.deltaYaw(target);
    }

    public float deltaPitch() {
        return current.deltaPitch(target);
    }

    public float travelled() {
        return start.distanceTo(current);
    }
}
