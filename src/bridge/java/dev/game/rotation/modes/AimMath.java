package dev.game.rotation.modes;

import net.minecraft.client.Minecraft;

import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

public final class AimMath {

    private static final Random RANDOM = new Random();

    private AimMath() {
    }

    public static float randomValue(float min, float max) {
        validateRange(min, max);
        return min + ThreadLocalRandom.current().nextFloat() * (max - min);
    }

    private static void validateRange(double min, double max) {
        if (max < min) throw new IllegalArgumentException("max < min");
    }

    public static float randomGaussian(double min, double max) {
        double mean = (min + max) * 0.5;
        double deviation = (max - min) / 6.0;
        double value = mean + RANDOM.nextGaussian() * deviation;
        return (float) Math.max(min, Math.min(max, value));
    }

    public static float randomSin(double min, double max, double time) {
        return (float) (Math.sin(System.currentTimeMillis() / time) * GaussianNoise.randomGaussian(min, max, 30));
    }

    public static float randomCos(double min, double max, double time) {
        return (float) (Math.cos(System.currentTimeMillis() / time) * GaussianNoise.randomGaussian(min, max, 30));
    }

    public static final class GaussianNoise {
        private static final int OCTAVES = 6;
        private static final double[] FREQS = new double[OCTAVES];
        private static final double[] PHASES = new double[OCTAVES];
        private static final double[] AMPLITUDES = new double[OCTAVES];
        private static final double NORM_FACTOR;

        static {
            Random rng = new Random();
            double totalAmp = 0;
            double phi = 1.618033988749895;
            double baseFreq = 0.001;

            for (int i = 0; i < OCTAVES; i++) {
                FREQS[i] = baseFreq * Math.pow(phi, i * 0.73) * Math.sqrt(2.0 + i);
                PHASES[i] = rng.nextDouble() * 2.0 * Math.PI;
                AMPLITUDES[i] = 1.0 / (i + 1.0);
                totalAmp += AMPLITUDES[i] * AMPLITUDES[i];
            }
            NORM_FACTOR = Math.sqrt(2.0 / totalAmp);
        }

        private GaussianNoise() {
        }

        public static double sampleGaussian(double timeScale) {
            double t = (double) System.currentTimeMillis() / timeScale;
            double sum = 0.0;
            for (int i = 0; i < OCTAVES; i++) {
                sum += AMPLITUDES[i] * Math.sin(t * FREQS[i] * 1000.0 + PHASES[i]);
            }
            return sum * NORM_FACTOR;
        }

        public static float randomGaussian(double min, double max, double timeScale) {
            double raw = sampleGaussian(timeScale);
            double clamped = Math.max(-3.0, Math.min(3.0, raw));
            double normalized = (clamped + 3.0) / 6.0;
            return (float) (min + normalized * (max - min));
        }
    }

    private static float sensitivity() {
        Minecraft mc = Minecraft.getInstance();
        return mc.options != null && mc.options.sensitivity() != null ? mc.options.sensitivity().get().floatValue() : 0.5F;
    }

    public static float getGCD() {
        float f1 = sensitivity() * 0.6F + 0.2F;
        return f1 * f1 * f1 * 8.0F;
    }

    public static float getGCDValue() {
        return (float) dev.game.rotation.Rotation.gcdFactor();
    }

    public static float getDeltaMouse(float delta) {
        float gcd = getGCDValue();
        if (gcd == 0F) return delta;
        return Math.round(delta / gcd);
    }

    public static float getSensitivity(float rot) {
        return getDeltaMouse(rot) * getGCDValue();
    }

    public static float applyGCD(float targetRotation, float currentRotation) {
        float step = getGCDValue();
        if (step == 0F) return targetRotation;

        float delta = net.minecraft.util.Mth.wrapDegrees(targetRotation - currentRotation);
        float adjustedDelta = Math.round(delta / step) * step;

        return currentRotation + adjustedDelta;
    }
}
