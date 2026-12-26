package dev.game.rotation.modes;

import net.minecraft.world.entity.LivingEntity;

import java.util.List;

public final class ModeRotations {

    public static final String MATRIX = "Matrix";
    public static final String REALLYWORLD = "ReallyWorld";
    public static final List<String> MODES = List.of(MATRIX, REALLYWORLD);

    private final MatrixRotation matrix = new MatrixRotation();
    private final ReallyWorldRotation reallyWorld = new ReallyWorldRotation();

    public static boolean isMode(String mode) {
        return MODES.contains(mode);
    }

    public AimStep update(String mode, LivingEntity target, AimContext ctx) {
        return switch (mode) {
            case MATRIX -> matrix.update(target, ctx);
            case REALLYWORLD -> reallyWorld.update(target);
            default -> null;
        };
    }

    public void resetAll() {
        matrix.reset();
        reallyWorld.reset();
    }
}
