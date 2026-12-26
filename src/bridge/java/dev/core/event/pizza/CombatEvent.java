package dev.core.event.pizza;

import dev.features.pizza.logic.CherryPlayers;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class CombatEvent {
    private CombatEvent() {
    }

    public enum Zone { HEAD, BODY, LEGS }

    public static final class Shot {
        public final long time;
        public final Vec3 from;
        public final Vec3 direction;
        public final String weapon;
        public @Nullable Vec3 end;
        public boolean hit;
        public boolean decided;
        public CherryPlayers.@Nullable Rig aimedAt;
        public boolean moving;
        public boolean inAir;
        public boolean unscopedSniper;
        public double wall;

        public Shot(long time, Vec3 from, Vec3 direction, String weapon) {
            this.time = time;
            this.from = from;
            this.direction = direction;
            this.weapon = weapon;
        }
    }

    public static final class Hit {
        public final Shot shot;
        public final CherryPlayers.Rig target;
        public final Vec3 point;
        public final Zone zone;

        public Hit(Shot shot, CherryPlayers.Rig target, Vec3 point, Zone zone) {
            this.shot = shot;
            this.target = target;
            this.point = point;
            this.zone = zone;
        }
    }

    public enum Reason {
        NO_TARGET("no target"), DEATH("death"), TARGET_DIED("target died"), WALL("wall"), MOVING("moving"),
        IN_AIR("in air"), NO_SCOPE("no scope"), SPREAD("spread");

        public final String text;

        Reason(String text) {
            this.text = text;
        }
    }

    public static final class Miss {
        public final Shot shot;
        public final Reason reason;

        public Miss(Shot shot, Reason reason) {
            this.shot = shot;
            this.reason = reason;
        }
    }

    public static final class Kill {
        public final String weapon;
        public final CherryPlayers.@Nullable Rig target;
        public final boolean headshot;
        public final boolean throughWall;

        public Kill(String weapon, CherryPlayers.@Nullable Rig target, boolean headshot, boolean throughWall) {
            this.weapon = weapon;
            this.target = target;
            this.headshot = headshot;
            this.throughWall = throughWall;
        }
    }
}
