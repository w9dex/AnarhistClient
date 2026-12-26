package dev.optimization;

import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class FullBlockShapes {
    private static final int SIZE = 1024;
    private static final Entry[] TABLE = new Entry[SIZE];

    private FullBlockShapes() {
    }

    public static boolean isFull(VoxelShape shape) {
        int slot = System.identityHashCode(shape) & SIZE - 1;
        Entry entry = TABLE[slot];
        if (entry != null && entry.shape == shape) {
            return entry.full;
        }
        boolean full = !Shapes.joinIsNotEmpty(Shapes.block(), shape, BooleanOp.NOT_SAME);
        TABLE[slot] = new Entry(shape, full);
        return full;
    }

    private record Entry(VoxelShape shape, boolean full) {
    }
}
