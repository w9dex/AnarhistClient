package dev.features.pizza.logic;

import dev.features.misc.CherryDebug;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

public final class CherrySpread {
    private CherrySpread() {
    }

    public static final double MOVING_SPEED = 0.08;
    public static final double CROUCH_FACTOR = 0.65;

    public static final double AWP_SCOPED = 0.10;
    public static final double SSG_SCOPED = 0.15;
    public static final double AUTO_SNIPER_SCOPED = 0.30;
    public static final double AWP_UNSCOPED = 6.0;
    public static final double SSG_UNSCOPED = 4.0;
    public static final double AUTO_SNIPER_UNSCOPED = 5.0;
    public static final double RIFLE = 0.6;
    public static final double PISTOL = 1.0;
    public static final double DEAGLE = 1.3;
    public static final double SMG = 1.3;
    public static final double SHOTGUN = 4.0;
    public static final double MACHINE_GUN = 2.0;
    public static final double UNKNOWN = 1.5;

    public static final double MOVE_SNIPER = 5.0;
    public static final double MOVE_RIFLE = 3.0;
    public static final double MOVE_PISTOL = 1.5;
    public static final double MOVE_SMG = 1.5;
    public static final double MOVE_SHOTGUN = 2.0;
    public static final double MOVE_OTHER = 2.5;
    public static final double AIR = 6.0;

    public static boolean sniper(String weapon) {
        return weapon.equals("AWP") || weapon.equals("SSG 08") || weapon.equals("SCAR-20") || weapon.equals("G3SG1") || weapon.equals("Sniper");
    }

    public static boolean scopedRifle(String weapon) {
        return weapon.equals("AUG") || weapon.equals("SG 553");
    }

    private static boolean pistol(String w) {
        return w.equals("Glock-18") || w.equals("USP-S") || w.equals("P2000") || w.equals("P250") || w.equals("Five-SeveN")
            || w.equals("CZ75-Auto") || w.equals("Tec-9") || w.equals("Dual Berettas");
    }

    private static boolean rifle(String w) {
        return w.equals("AK-47") || w.equals("M4A4") || w.equals("M4A1-S") || w.equals("Galil AR") || w.equals("FAMAS")
            || w.equals("AUG") || w.equals("SG 553");
    }

    private static boolean smg(String w) {
        return w.equals("MP9") || w.equals("MAC-10") || w.equals("MP7") || w.equals("MP5-SD") || w.equals("UMP-45")
            || w.equals("P90") || w.equals("PP-Bizon") || w.equals("SMG");
    }

    private static boolean shotgun(String w) {
        return w.equals("Nova") || w.equals("MAG-7") || w.equals("XM1014") || w.equals("Sawed-off") || w.equals("Sawed off");
    }

    public static double degrees(String w, boolean scoped, boolean moving, boolean inAir, boolean crouched) {
        double base;
        double move;
        if (sniper(w)) {
            base = switch (w) {
                case "AWP" -> scoped ? AWP_SCOPED : AWP_UNSCOPED;
                case "SSG 08" -> scoped ? SSG_SCOPED : SSG_UNSCOPED;
                default -> scoped ? AUTO_SNIPER_SCOPED : AUTO_SNIPER_UNSCOPED;
            };
            move = MOVE_SNIPER;
        } else if (rifle(w)) {
            base = RIFLE;
            move = MOVE_RIFLE;
        } else if (w.equals("Desert Eagle") || w.equals("R8 Revolver")) {
            base = DEAGLE;
            move = MOVE_PISTOL;
        } else if (pistol(w)) {
            base = PISTOL;
            move = MOVE_PISTOL;
        } else if (smg(w)) {
            base = SMG;
            move = MOVE_SMG;
        } else if (shotgun(w)) {
            base = SHOTGUN;
            move = MOVE_SHOTGUN;
        } else if (w.equals("M249") || w.equals("Negev")) {
            base = MACHINE_GUN;
            move = MOVE_OTHER;
        } else {
            base = UNKNOWN;
            move = MOVE_OTHER;
        }
        double spread = base + (moving ? move : 0) + (inAir ? AIR : 0);
        if (crouched && !moving && !inAir) spread *= CROUCH_FACTOR;
        return spread;
    }

    public static double current() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return UNKNOWN;
        boolean moving = player.getDeltaMovement().horizontalDistance() > MOVING_SPEED;
        boolean inAir = !player.onGround();
        boolean crouched = player.isShiftKeyDown();
        if (CherryDebug.gunHeld()) return CherryDebug.spread(CherryDebug.scoped(), moving, inAir, crouched);
        return degrees(CherryWeapons.held(), dev.features.pizza.visuals.NoCherry.scoped(), moving, inAir, crouched);
    }

    public static double hitChance(Vec3 eye, float yaw, float pitch, AABB box, double spread, int rays) {
        if (rays <= 0) return 0;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double reach = Math.sqrt(box.distanceToSqr(eye)) + box.getSize() * 2 + 4;
        int hits = 0;
        for (int i = 0; i < rays; i++) {
            float y = yaw + (float) (random.nextGaussian() * spread * 0.5);
            float p = pitch + (float) (random.nextGaussian() * spread * 0.5);
            Vec3 end = eye.add(Vec3.directionFromRotation(p, y).scale(reach));
            if (box.contains(eye) || box.clip(eye, end).isPresent()) hits++;
        }
        return hits * 100.0 / rays;
    }

    public static double radiusAt(double distance, double spread) {
        return distance * Math.tan(Math.toRadians(spread * 0.5));
    }
}
