package dev.optimization;

import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemorySlot;

import java.util.concurrent.atomic.AtomicInteger;

public final class ClientBrains {
    public static final MemorySlot<?> EMPTY_SLOT = MemorySlot.create();
    public static final Brain<?> EMPTY_BRAIN = emptyBrain();
    private static final AtomicInteger MOST_LIKELY_PARTICLE = new AtomicInteger(Float.floatToIntBits(0.0F));

    public interface EveryMemory {
        void ruhtles$everyMemoryIs(MemorySlot<?> slot);
    }

    private ClientBrains() {
    }

    private static Brain<?> emptyBrain() {
        Brain<?> brain = new Brain<>();
        ((EveryMemory) brain).ruhtles$everyMemoryIs(EMPTY_SLOT);
        return brain;
    }

    public static void particleChance(float probability) {
        int known = MOST_LIKELY_PARTICLE.get();
        while (probability > Float.intBitsToFloat(known)) known = MOST_LIKELY_PARTICLE.compareAndExchange(known, Float.floatToIntBits(probability));
    }

    public static float highestParticleChance() {
        return Float.intBitsToFloat(MOST_LIKELY_PARTICLE.get());
    }
}
