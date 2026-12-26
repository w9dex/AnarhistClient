package dev.features.pizza.logic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

public final class CherryPredict {
    private static final double TELEPORT = 1.5;
    private static final int HISTORY = 4;

    private static final class Track {
        final Deque<Vec3> feet = new ArrayDeque<>();
        Vec3 velocity = Vec3.ZERO;
        double lastDy;
    }

    private static final Map<Integer, Track> TRACKS = new HashMap<>();
    private static long updatedTick = Long.MIN_VALUE;
    private static double smoothPing = -1;

    private CherryPredict() {
    }

    private static void update() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            TRACKS.clear();
            smoothPing = -1;
            return;
        }
        long tick = mc.level.getGameTime();
        if (tick == updatedTick) return;
        if (tick != updatedTick + 1) TRACKS.clear();
        updatedTick = tick;

        Map<Integer, Track> seen = new HashMap<>();
        for (CherryPlayers.Rig rig : CherryPlayers.get().rigs()) {
            int id = rig.root.getId();
            Track track = TRACKS.getOrDefault(id, new Track());
            Vec3 last = track.feet.peekLast();
            if (last != null) {
                Vec3 step = rig.feet.subtract(last);
                Vec3 flat = new Vec3(step.x, 0, step.z);
                boolean teleport = step.length() > TELEPORT;
                boolean reversed = track.velocity.horizontalDistance() > 0.03 && flat.horizontalDistance() > 0.03
                    && flat.dot(track.velocity) < 0;
                boolean jumped = step.y > 0.08 && Math.abs(track.lastDy) < 0.02;
                if (teleport || reversed || jumped) {
                    track.feet.clear();
                    track.velocity = Vec3.ZERO;
                }
                track.lastDy = teleport ? 0 : step.y;
            }
            track.feet.addLast(rig.feet);
            while (track.feet.size() > HISTORY + 1) track.feet.removeFirst();
            if (track.feet.size() >= 2) {
                Vec3 span = track.feet.peekLast().subtract(track.feet.peekFirst()).scale(1.0 / (track.feet.size() - 1));
                track.velocity = new Vec3(span.x, 0, span.z);
            }
            seen.put(id, track);
        }
        TRACKS.clear();
        TRACKS.putAll(seen);

        int ping = latency();
        if (ping >= 0) smoothPing = smoothPing < 0 ? ping : smoothPing + (ping - smoothPing) * 0.1;
    }

    private static int latency() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null || mc.player == null) return -1;
        PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? -1 : info.getLatency();
    }

    public static Vec3 velocity(CherryPlayers.Rig rig) {
        update();
        Track track = TRACKS.get(rig.root.getId());
        return track == null ? Vec3.ZERO : track.velocity;
    }

    public static double ping() {
        update();
        return Math.max(0, smoothPing);
    }

    public static double lagTicks(double scale, double interp, double capMs) {
        double ms = ping() / 2 * scale + interp;
        return Math.max(0, Math.min(ms, capMs)) / 50.0;
    }

    public static Vec3 lead(CherryPlayers.Rig rig, Vec3 point, double ticks) {
        return point.add(velocity(rig).scale(ticks));
    }

    public static boolean visibleFrom(Vec3 eye, Vec3 point) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return false;
        HitResult hit = mc.level.clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(eye) >= point.distanceToSqr(eye) - 0.01;
    }

    public record Peek(int ticks, Vec3 point) {
    }

    public static @Nullable Peek peek(CherryPlayers.Rig rig, Vec3 point, int maxTicks) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return null;
        Vec3 own = player.getDeltaMovement();
        Vec3 ownFlat = new Vec3(own.x, 0, own.z);
        Vec3 enemy = velocity(rig);
        if (ownFlat.horizontalDistance() < 0.02 && enemy.horizontalDistance() < 0.02) return null;
        Vec3 eye = player.getEyePosition();
        double[] heights = { rig.top + 0.2, rig.top * 0.62, rig.top * 0.45 };
        for (int t = 1; t <= maxTicks; t++) {
            Vec3 eyeThen = eye.add(ownFlat.scale(t));
            Vec3 shift = enemy.scale(t);
            Vec3 aimed = point.add(shift);
            if (visibleFrom(eyeThen, aimed)) return new Peek(t, aimed);
            Vec3 feet = rig.feet.add(shift);
            for (double h : heights) {
                if (visibleFrom(eyeThen, feet.add(0, h, 0))) return new Peek(t, aimed);
            }
        }
        return null;
    }
}
