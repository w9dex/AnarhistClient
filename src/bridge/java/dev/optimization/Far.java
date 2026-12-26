package dev.optimization;

import dev.features.misc.Optimization;

public final class Far {
    private static final double MOB_DETAIL = 35;
    private static final double PLAYER_DETAIL = 35;
    private static final double ANIMATION = 16;
    private static final double FLAT_ITEM = 8;
    private static final double SPAWNER_MOB = 16;
    private static final double SPAWNER_REPLAY = 6;
    private static final double PARTICLE_HALF = 16;
    private static final double PARTICLE_QUARTER = 32;

    private Far() {
    }

    public static boolean mobDetail(double distanceSq) {
        return Optimization.running() && distanceSq > MOB_DETAIL * MOB_DETAIL;
    }

    public static boolean playerDetail(double distanceSq) {
        return Optimization.running() && distanceSq > PLAYER_DETAIL * PLAYER_DETAIL;
    }

    public static boolean animation(double distanceSq) {
        return Optimization.slowFarAnimation() && distanceSq > ANIMATION * ANIMATION;
    }

    public static boolean flatItem(double distanceSq) {
        return Optimization.running() && distanceSq > FLAT_ITEM * FLAT_ITEM;
    }

    public static boolean spawnerMob(double distanceSq) {
        return Optimization.running() && distanceSq > SPAWNER_MOB * SPAWNER_MOB;
    }

    public static boolean spawnerReplay(double distanceSq) {
        return Optimization.running() && distanceSq > SPAWNER_REPLAY * SPAWNER_REPLAY;
    }

    public static int particleStride(double distanceSq) {
        if (!Optimization.running()) return 1;
        if (distanceSq > PARTICLE_QUARTER * PARTICLE_QUARTER) return 4;
        return distanceSq > PARTICLE_HALF * PARTICLE_HALF ? 2 : 1;
    }
}
