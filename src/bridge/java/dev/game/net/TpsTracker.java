package dev.game.net;

import dev.boot.Ruhtles;
import dev.core.event.game.GameJoinedEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.event.bus.EventHandler;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;

public final class TpsTracker {
    private static final TpsTracker INSTANCE = new TpsTracker();
    private static final int SAMPLES = 8;
    private static final float MIN_SYNC_TPS = 5;

    private final float[] samples = new float[SAMPLES];
    private int count;
    private int next;
    private volatile long lastPacket;
    private volatile float tps = 20;

    private TpsTracker() {
    }

    public static TpsTracker get() {
        return INSTANCE;
    }

    public void init() {
        Ruhtles.EVENT_BUS.subscribe(this);
    }

    public float tps() {
        return tps;
    }

    public float liveTps() {
        long last = lastPacket;
        float average = tps;
        if (last == 0) return average;
        float since = (System.nanoTime() - last) / 1.0e9f;
        if (since <= 1.25f) return average;
        return Math.min(average, Math.max(MIN_SYNC_TPS, 20 / since));
    }

    public float syncFactor() {
        float live = liveTps();
        if (live >= 19.4f) return 1;
        return 20 / Math.max(MIN_SYNC_TPS, live);
    }

    @EventHandler
    private void onJoin(GameJoinedEvent event) {
        synchronized (samples) {
            count = 0;
            next = 0;
            lastPacket = 0;
            tps = 20;
        }
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundSetTimePacket)) return;

        synchronized (samples) {
            long now = System.nanoTime();
            if (lastPacket != 0) {
                float seconds = (now - lastPacket) / 1.0e9f;
                if (seconds > 0.05f) {
                    samples[next] = Math.clamp(20 / seconds, 0, 20);
                    next = (next + 1) % SAMPLES;
                    count = Math.min(count + 1, SAMPLES);

                    float sum = 0;
                    for (int i = 0; i < count; i++) sum += samples[i];
                    tps = sum / count;
                }
            }
            lastPacket = now;
        }
    }
}
