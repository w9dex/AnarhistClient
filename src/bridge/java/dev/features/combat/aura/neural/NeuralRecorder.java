package dev.features.combat.aura.neural;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

public final class NeuralRecorder {

    private static final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();

    private static final int QUEUE = 4096;

    private static final class Item {
        final float[] f = new float[NeuralFeatures.SIZE];
        float ly, lp;
        boolean cont;
    }

    private static final BlockingQueue<Item> queue = new ArrayBlockingQueue<>(QUEUE);
    private static final BlockingQueue<Item> pool = new ArrayBlockingQueue<>(QUEUE + 8);
    private static volatile Thread writerThread;
    private static volatile boolean writerRun;

    private static Item pending;
    private static boolean pendingCont;
    private static boolean lastTickHadSample;
    private static float pitchAtPending;
    private static final float[] labelOut = new float[2];

    private NeuralRecorder() {
    }

    public static NeuralStats.RecState state() {
        return NeuralStats.recState;
    }

    public static boolean isRecording() {
        return NeuralStats.recState == NeuralStats.RecState.RECORDING;
    }

    public static void start() {
        if (NeuralStats.recState != NeuralStats.RecState.OFF) {
            NeuralStats.recState = NeuralStats.RecState.RECORDING;
            return;
        }
        NeuralPaths.ensureDirs();
        NeuralStats.resetRecorder();
        DatasetQuality.reset();
        pending = null;
        lastTickHadSample = false;

        String name = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date()) + ".bin";
        Path file = NeuralPaths.DATASET.resolve(name);
        float sens = mc.options.sensitivity().get().floatValue();
        writerRun = true;
        Thread t = new Thread(() -> writerLoop(file, sens), "neural-recorder");
        t.setDaemon(true);
        writerThread = t;
        NeuralStats.recState = NeuralStats.RecState.RECORDING;
        t.start();
    }

    public static void pause() {
        if (NeuralStats.recState == NeuralStats.RecState.RECORDING) {
            NeuralStats.recState = NeuralStats.RecState.PAUSED;
            pending = null;
            lastTickHadSample = false;
        }
    }

    public static void stop() {
        if (NeuralStats.recState == NeuralStats.RecState.OFF) return;
        NeuralStats.recState = NeuralStats.RecState.OFF;
        pending = null;
        writerRun = false;
        Thread t = writerThread;
        if (t != null) t.interrupt();
    }

    private static void writerLoop(Path file, float sens) {
        try (NeuralDataset.Writer w = NeuralDataset.openWriter(file, sens)) {
            long lastFlush = System.currentTimeMillis();
            while (writerRun || !queue.isEmpty()) {
                Item it;
                try {
                    it = queue.poll(200, java.util.concurrent.TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    it = queue.poll();
                }
                if (it != null) {
                    w.write(it.f, it.ly, it.lp, it.cont);
                    NeuralStats.bytesWritten.set(w.bytes());
                    pool.offer(it);
                }
                long now = System.currentTimeMillis();
                if (now - lastFlush > 2000) {
                    w.flush();
                    lastFlush = now;
                }
            }
            w.flush();
        } catch (IOException e) {
            NeuralStats.phaseDetail = "Ошибка записи: " + e.getMessage();
        }
    }

    public static void tick() {
        if (NeuralStats.recState != NeuralStats.RecState.RECORDING) return;

        if (pending != null) {
            if (DatasetQuality.checkLabel(NeuralFeatures.lastYawDelta(), NeuralFeatures.lastPitchDelta(),
                    pitchAtPending, labelOut) == null) {
                pending.ly = labelOut[0];
                pending.lp = labelOut[1];
                pending.cont = pendingCont;
                if (queue.offer(pending)) {
                    lastTickHadSample = true;
                } else {
                    lastTickHadSample = false;
                }
            } else {
                lastTickHadSample = false;
            }
            pending = null;
        }

        LivingEntity target = pickTarget();
        if (DatasetQuality.checkState(target) != null) {
            lastTickHadSample = false;
            return;
        }
        Item it = pool.poll();
        if (it == null) it = new Item();
        if (!NeuralFeatures.build(target, it.f)) {
            NeuralStats.rejected.incrementAndGet();
            NeuralStats.rejectByReason[NeuralStats.Reject.INVALID.ordinal()].incrementAndGet();
            lastTickHadSample = false;
            return;
        }
        pending = it;
        pendingCont = lastTickHadSample;
        pitchAtPending = NeuralMc.pitch();
    }

    private static LivingEntity pickTarget() {
        if (mc.player == null || mc.level == null) return null;
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = NeuralMc.lookVec(NeuralMc.cameraYaw(), NeuralMc.cameraPitch()).normalize();
        LivingEntity best = null;
        double bestAngle = Math.toRadians(70.0);
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity le) || le == mc.player || !le.isAlive()) continue;
            if (le instanceof net.minecraft.world.entity.decoration.ArmorStand) continue;
            if (mc.player.distanceToSqr(le) > DatasetQuality.MAX_DIST * DatasetQuality.MAX_DIST) continue;
            Vec3 to = le.position().add(0, le.getBbHeight() * 0.5, 0).subtract(eye).normalize();
            double angle = Math.acos(Mth.clamp(look.dot(to), -1.0, 1.0));
            if (angle < bestAngle) {
                bestAngle = angle;
                best = le;
            }
        }
        return best;
    }
}
