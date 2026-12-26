package dev.optimization;

import java.util.Arrays;

public final class QuadOrder {
    private static final int MAX_REUSABLE = 65_536;
    private static final int BYTE_VALUES = 256;
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(() -> new Scratch(256));

    private QuadOrder() {
    }

    public static void byDistance(int[] order, float[] distances) {
        int length = order.length;
        if (length < 2) return;

        Scratch scratch = scratch(distances.length);
        int[] keys = scratch.keys;
        int[] starts = scratch.starts;
        Arrays.fill(starts, 0);

        int first = distanceKey(distances[order[0]]);
        int varying = 0;
        for (int index : order) {
            int key = distanceKey(distances[index]);
            keys[index] = key;
            varying |= key ^ first;
            starts[key & 255]++;
            starts[BYTE_VALUES + ((key >>> 8) & 255)]++;
            starts[2 * BYTE_VALUES + ((key >>> 16) & 255)]++;
            starts[3 * BYTE_VALUES + (key >>> 24)]++;
        }

        int[] source = order;
        int[] target = scratch.indices;
        for (int digit = 0; digit < Integer.BYTES; digit++) {
            int shift = digit * Byte.SIZE;
            if ((varying & (255 << shift)) == 0) continue;

            int offset = digit * BYTE_VALUES;
            int cursor = 0;
            for (int bucket = offset; bucket < offset + BYTE_VALUES; bucket++) {
                int size = starts[bucket];
                starts[bucket] = cursor;
                cursor += size;
            }
            // Scan in input order so equal distances keep the vanilla blend order.
            for (int i = 0; i < length; i++) {
                int index = source[i];
                int bucket = offset + ((keys[index] >>> shift) & 255);
                target[starts[bucket]++] = index;
            }
            int[] previous = source;
            source = target;
            target = previous;
        }
        if (source != order) System.arraycopy(source, 0, order, 0, length);
    }

    private static int distanceKey(float distance) {
        int bits = Float.floatToIntBits(distance);
        // Convert Float.compare's order (including signed zeros and NaN) to unsigned descending keys.
        int ascending = bits < 0 ? bits ^ Integer.MAX_VALUE : bits;
        return ~ascending ^ Integer.MIN_VALUE;
    }

    private static Scratch scratch(int required) {
        Scratch scratch = SCRATCH.get();
        if (scratch.keys.length >= required) return scratch;
        if (required > MAX_REUSABLE) return new Scratch(required);

        scratch = new Scratch(Integer.highestOneBit(required - 1) << 1);
        SCRATCH.set(scratch);
        return scratch;
    }

    private static final class Scratch {
        final int[] keys;
        final int[] indices;
        final int[] starts = new int[Integer.BYTES * BYTE_VALUES];

        Scratch(int capacity) {
            keys = new int[capacity];
            indices = new int[capacity];
        }
    }
}
