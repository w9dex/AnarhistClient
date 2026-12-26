package dev.features.pizza.logic;

import dev.core.event.pizza.CombatEvent;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

public final class SpreadRecorder {
    private static final Path FILE = FabricLoader.getInstance().getGameDir().resolve("dumps").resolve("spread.csv");
    private static final long WINDOW = 400;
    private static final double MAX_ANGLE = 15;

    private record Pending(CombatEvent.Shot shot, long gameTime, int index, long sincePrevious, int ping) {
    }

    private static final Deque<Pending> PENDING = new ArrayDeque<>();
    private static long lastShot;
    private static int index;
    private static boolean header;

    private SpreadRecorder() {
    }

    static void shot(CombatEvent.Shot shot) {
        Minecraft mc = Minecraft.getInstance();
        long since = lastShot == 0 ? -1 : shot.time - lastShot;
        index = since >= 0 && since < 400 ? index + 1 : 0;
        lastShot = shot.time;
        int ping = 0;
        if (mc.getConnection() != null && mc.player != null) {
            var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
            if (info != null) ping = info.getLatency();
        }
        PENDING.addLast(new Pending(shot, mc.level == null ? -1 : mc.level.getGameTime(), index, since, ping));
        long now = System.currentTimeMillis();
        while (!PENDING.isEmpty() && now - PENDING.peekFirst().shot().time > WINDOW) PENDING.pollFirst();
    }

    static void impact(Vec3 at, String what) {
        long now = System.currentTimeMillis();
        while (!PENDING.isEmpty() && now - PENDING.peekFirst().shot().time > WINDOW) PENDING.pollFirst();
        for (Pending p : PENDING) {
            Vec3 to = at.subtract(p.shot().from);
            if (to.length() < 1) continue;
            Vec3 dir = to.normalize();
            double angle = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dir.dot(p.shot().direction)))));
            if (angle > MAX_ANGLE) continue;
            PENDING.remove(p);
            write(p, at, what, now);
            return;
        }
    }

    private static void write(Pending p, Vec3 at, String what, long now) {
        CombatEvent.Shot s = p.shot();
        double aimYaw = Math.toDegrees(Math.atan2(-s.direction.x, s.direction.z));
        double aimPitch = -Math.toDegrees(Math.asin(s.direction.y));
        Vec3 to = at.subtract(s.from);
        double hitYaw = Math.toDegrees(Math.atan2(-to.x, to.z));
        double hitPitch = -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
        double dYaw = wrap(hitYaw - aimYaw);
        double dPitch = hitPitch - aimPitch;
        String line = String.format(Locale.ROOT, "%d,%d,%d,%d,%d,%s,%b,%b,%b,%.4f,%.4f,%.4f,%.4f,%.2f,%d,%s%n",
            s.time, p.gameTime(), p.index(), p.sincePrevious(), now - s.time, s.weapon, s.moving, s.inAir, s.unscopedSniper,
            aimYaw, aimPitch, dYaw, dPitch, to.length(), p.ping(), what.replace(',', ' '));
        try {
            Files.createDirectories(FILE.getParent());
            if (!header && !Files.exists(FILE)) {
                Files.writeString(FILE, "time,gameTime,index,sincePrev,delay,weapon,moving,inAir,unscoped,aimYaw,aimPitch,dYaw,dPitch,distance,ping,what\n",
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            }
            header = true;
            Files.writeString(FILE, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
        }
    }

    private static double wrap(double degrees) {
        degrees %= 360;
        if (degrees >= 180) degrees -= 360;
        if (degrees < -180) degrees += 360;
        return degrees;
    }
}
