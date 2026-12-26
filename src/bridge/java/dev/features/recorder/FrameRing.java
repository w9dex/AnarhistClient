package dev.features.recorder;

import org.jspecify.annotations.Nullable;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReferenceArray;

final class FrameRing {
    private final AtomicReferenceArray<Frame> slots;
    private final int mask;
    private final AtomicLong head = new AtomicLong();
    private final AtomicLong tail = new AtomicLong();

    FrameRing(int minCapacity) {
        int capacity = Integer.highestOneBit(Math.max(2, minCapacity - 1)) << 1;
        slots = new AtomicReferenceArray<>(capacity);
        mask = capacity - 1;
    }

    void offer(Frame frame) {
        long t = tail.get();
        slots.set((int) (t & mask), frame);
        tail.set(t + 1);
    }

    @Nullable Frame poll() {
        while (true) {
            long h = head.get();
            if (h >= tail.get()) return null;
            Frame frame = slots.get((int) (h & mask));
            if (head.compareAndSet(h, h + 1)) return frame;
        }
    }

    int size() {
        return (int) Math.max(0, tail.get() - head.get());
    }
}
