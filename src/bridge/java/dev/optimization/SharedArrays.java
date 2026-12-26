package dev.optimization;

import net.minecraft.core.Direction;

public final class SharedArrays {
    public static final Direction[] DIRECTIONS = Direction.values();
    public static final int[] NO_SLOTS = new int[0];
    public static final int[] FIRST_SLOT = {0};

    private SharedArrays() {
    }
}
