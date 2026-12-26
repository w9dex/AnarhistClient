package dev.features.pizza.logic;

import dev.boot.Ruhtles;
import dev.core.event.entity.EntityAddedEvent;
import dev.core.event.game.ReceiveMessageEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.pizza.CombatEvent;
import dev.core.event.world.PlaySoundEvent;
import dev.features.pizza.misc.CombatLogger;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.world.entity.Display;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CherryCombat {
    public static final long WINDOW = 400;
    private static final Pattern KILL = Pattern.compile("neutralizing an enemy with (?:the |an? )?(.+?)\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Set<ParticleType<?>> NEVER = Set.of(ParticleTypes.FLAME, ParticleTypes.SMALL_FLAME, ParticleTypes.SOUL_FIRE_FLAME,
        ParticleTypes.LAVA, ParticleTypes.SMOKE, ParticleTypes.LARGE_SMOKE, ParticleTypes.CAMPFIRE_COSY_SMOKE,
        ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, ParticleTypes.ASH, ParticleTypes.WHITE_ASH, ParticleTypes.RAIN, ParticleTypes.DRIPPING_WATER);

    private static final CherryCombat INSTANCE = new CherryCombat();

    private final Deque<CombatEvent.Shot> pending = new ArrayDeque<>();
    private final List<CombatEvent.Shot> recent = new ArrayList<>();
    private boolean attackWasDown;
    private long lastShot;
    private CombatEvent.@Nullable Hit lastHit;

    public int shots;
    public int hits;
    public int headshots;
    public int kills;

    private CherryCombat() {
    }

    private static boolean subscribed;

    public static void init() {
        if (subscribed) return;
        subscribed = true;
        Ruhtles.EVENT_BUS.subscribe(INSTANCE);
    }

    public static CherryCombat get() {
        return INSTANCE;
    }

    public List<CombatEvent.Shot> recentShots() {
        return recent;
    }

    private static boolean on() {
        return CherryPlayers.active() && Minecraft.getInstance().player != null;
    }

    private static boolean armed() {
        String weapon = CherryWeapons.held();
        return !weapon.isEmpty() && !weapon.equals("Knife") && !weapon.equals("C4") && !weapon.contains("Grenade") && !weapon.equals("Molotov");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (!on()) {
            pending.clear();
            return;
        }
        boolean down = mc.options.keyAttack.isDown() && mc.gui.screen() == null;
        if (down && !attackWasDown && armed() && !dev.features.misc.CherryDebug.gunHeld()) pressedAt = System.currentTimeMillis();
        attackWasDown = down;

        long now = System.currentTimeMillis();
        while (!pending.isEmpty() && now - pending.peekFirst().time > WINDOW) {
            CombatEvent.Shot shot = pending.pollFirst();
            shot.decided = true;
            CombatEvent.Reason reason = reason(shot, now);
            Ruhtles.EVENT_BUS.post(new CombatEvent.Miss(shot, reason));
            if (reason == CombatEvent.Reason.NO_TARGET) CombatLogger.log(CombatLogger.Kind.MISS, "no target");
            else CombatLogger.log(CombatLogger.Kind.MISS, reason.text);
        }
        recent.removeIf(s -> now - s.time > 3000);
    }

    private CombatEvent.Reason reason(CombatEvent.Shot shot, long now) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.isDeadOrDying() || player.isSpectator() || now - diedAt < WINDOW + 500) return CombatEvent.Reason.DEATH;
        if (shot.aimedAt == null) return CombatEvent.Reason.NO_TARGET;
        CherryPlayers.Rig now2 = CherryPlayers.get().rigOf(shot.aimedAt.root);
        if (now2 == null || !now2.alive || now2.corpse) return CombatEvent.Reason.TARGET_DIED;
        if (shot.wall > 0) return CombatEvent.Reason.WALL;
        if (shot.inAir) return CombatEvent.Reason.IN_AIR;
        if (shot.unscopedSniper) return CombatEvent.Reason.NO_SCOPE;
        if (shot.moving) return CombatEvent.Reason.MOVING;
        return CombatEvent.Reason.SPREAD;
    }

    private long diedAt;
    private long lastBlood;

    @EventHandler
    private void onDeath(dev.core.event.entity.player.PlayerDeathEvent event) {
        diedAt = System.currentTimeMillis();
    }

    public static void recoil() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !Minecraft.getInstance().isSameThread()) return;
        INSTANCE.pitchBefore = player.getXRot();
    }

    private float pitchBefore;
    private long pressedAt;
    private static final long PRESS_WINDOW = 300;

    public static void recoilAfter() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!on() || player == null || !mc.isSameThread()) return;
        boolean pressed = System.currentTimeMillis() - INSTANCE.pressedAt < PRESS_WINDOW;
        if (!mc.options.keyAttack.isDown() && !pressed) return;
        if (INSTANCE.pitchBefore - player.getXRot() < 0.05f) return;
        if (System.currentTimeMillis() - INSTANCE.lastShot < 80 || !armed()) return;
        INSTANCE.shot();
    }

    public static void extraShot() {
        if (!on() || !armed()) return;
        INSTANCE.lastShot = 0;
        INSTANCE.shot();
    }

    private void shot() {
        LocalPlayer player = Minecraft.getInstance().player;
        long now = System.currentTimeMillis();
        if (now - lastShot < 60) return;
        lastShot = now;
        dev.game.rotation.RotationProcess process = dev.game.rotation.RotationProcess.get();
        Vec3 direction = process.isSilent()
            ? Vec3.directionFromRotation(process.getServerRotation().pitch(), process.getServerRotation().yaw())
            : player.getLookAngle();
        CombatEvent.Shot shot = new CombatEvent.Shot(now, player.getEyePosition(), direction, CherryWeapons.held());
        shot.aimedAt = CherryAim.along(shot.from, direction, 256, 3);
        if (shot.aimedAt != null) shot.wall = CherryAim.wallThickness(CherryAim.body(shot.aimedAt));
        shot.inAir = !player.onGround();
        shot.moving = player.getDeltaMovement().horizontalDistance() > 0.08;
        String w = shot.weapon;
        shot.unscopedSniper = (w.equals("AWP") || w.equals("SSG 08") || w.equals("SCAR-20") || w.equals("G3SG1") || w.equals("Sniper"))
            && !dev.features.pizza.visuals.NoCherry.scoped();
        pending.addLast(shot);
        recent.add(shot);
        shots++;
        Ruhtles.EVENT_BUS.post(shot);
        SpreadRecorder.shot(shot);
        CombatLogger.log(CombatLogger.Kind.SHOT, shot.weapon);
    }

    public static void particle(ClientboundLevelParticlesPacket packet) {
        if (!on()) return;
        ParticleType<?> type = packet.particle().getType();
        if (NEVER.contains(type)) return;
        Vec3 at = new Vec3(packet.x(), packet.y(), packet.z());
        String name = String.valueOf(BuiltInRegistries.PARTICLE_TYPE.getKey(type));
        if (type == ParticleTypes.BLOCK) SpreadRecorder.impact(at, name);
        INSTANCE.sign(at, "particle " + name + " x" + packet.count(), type == ParticleTypes.ITEM);
    }

    @EventHandler
    private void onEntity(EntityAddedEvent event) {
        if (!on() || !(event.entity instanceof Display.ItemDisplay display) || display.getVehicle() != null) return;
        if (CherryPlayers.get().rigOf(display) != null) return;
        SpreadRecorder.impact(display.position(), "display");
        sign(display.position(), "display " + display.getId(), false);
    }

    @EventHandler
    private void onSound(PlaySoundEvent event) {
        if (!on() || pending.isEmpty()) return;
        CombatLogger.log(CombatLogger.Kind.RAW, "sound " + event.sound.getIdentifier()
            + String.format(Locale.ROOT, " %.1f %.1f %.1f", event.sound.getX(), event.sound.getY(), event.sound.getZ()));
    }

    private void sign(Vec3 at, String what, boolean blood) {
        if (pending.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (CherryPlayers.Rig rig : CherryPlayers.get().rigs()) {
            if (!rig.alive || rig.teammate) continue;
            AABB body = rig.box().inflate(0.35);
            if (!blood || !body.contains(at)) continue;
            CombatLogger.log(CombatLogger.Kind.RAW, what + " on an enemy");
            if (lastHit != null && lastHit.target.root == rig.root && now - lastBlood < 120) {
                lastBlood = now;
                return;
            }
            lastBlood = now;
            CombatEvent.Shot shot = pending.pollFirst();
            if (shot == null || now - shot.time > WINDOW) return;
            hit(shot, rig, at);
            return;
        }
        for (CombatEvent.Shot shot : pending) {
            if (shot.end != null) continue;
            Vec3 to = at.subtract(shot.from);
            double along = to.dot(shot.direction);
            if (along < 0.5 || along > 200) continue;
            if (to.subtract(shot.direction.scale(along)).length() < 0.6 + along * 0.03) {
                shot.end = at;
                CombatLogger.log(CombatLogger.Kind.RAW, what + " on the shot line at " + Math.round(along) + "m");
                return;
            }
        }
        if (at.distanceTo(Minecraft.getInstance().player.position()) < 40) CombatLogger.log(CombatLogger.Kind.RAW, what);
    }

    private CombatEvent.Hit hit(CombatEvent.Shot shot, CherryPlayers.Rig rig, Vec3 at) {
        shot.hit = true;
        shot.decided = true;
        shot.end = at;
        CombatEvent.Zone zone = zone(rig, at);
        CombatEvent.Hit hit = new CombatEvent.Hit(shot, rig, at, zone);
        lastHit = hit;
        lastBlood = System.currentTimeMillis();
        hits++;
        if (zone == CombatEvent.Zone.HEAD) headshots++;
        Ruhtles.EVENT_BUS.post(hit);
        CombatLogger.log(CombatLogger.Kind.HIT, zone.name().toLowerCase(Locale.ROOT) + " | " + (rig.name.isEmpty() ? "enemy" : rig.name)
            + " | " + shot.weapon + conditions(shot));
        return hit;
    }

    private static String conditions(CombatEvent.Shot shot) {
        List<String> parts = new ArrayList<>();
        if (shot.inAir) parts.add("in air");
        if (shot.moving) parts.add("moving");
        if (shot.unscopedSniper) parts.add("no scope");
        if (shot.wall > 0) parts.add("wall");
        return parts.isEmpty() ? "" : " | " + String.join(", ", parts);
    }

    public static CombatEvent.@Nullable Hit debugHit(CombatEvent.Shot shot, CherryPlayers.Rig rig, Vec3 at) {
        if (!INSTANCE.pending.remove(shot)) return null;
        return INSTANCE.hit(shot, rig, at);
    }

    public static void debugMiss(CombatEvent.Shot shot, @Nullable Vec3 end) {
        if (!INSTANCE.pending.remove(shot)) return;
        shot.decided = true;
        if (end != null) shot.end = end;
        CombatEvent.Reason reason = INSTANCE.reason(shot, System.currentTimeMillis());
        Ruhtles.EVENT_BUS.post(new CombatEvent.Miss(shot, reason));
        CombatLogger.log(CombatLogger.Kind.MISS, reason == CombatEvent.Reason.NO_TARGET ? "no target" : reason.text);
    }

    public static void debugKill(String weapon) {
        INSTANCE.kill(weapon, false);
    }

    public static CombatEvent.Zone zoneOf(CherryPlayers.Rig rig, Vec3 at) {
        return zone(rig, at);
    }

    private static CombatEvent.Zone zone(CherryPlayers.Rig rig, Vec3 at) {
        double share = (at.y - rig.feet.y) / Math.max(rig.top, 0.5);
        if (share > 0.8) return CombatEvent.Zone.HEAD;
        if (share < 0.45) return CombatEvent.Zone.LEGS;
        return CombatEvent.Zone.BODY;
    }

    @EventHandler
    private void onChat(ReceiveMessageEvent event) {
        if (!CherryPlayers.active()) return;
        String text = event.message.getString();
        if (!text.toLowerCase(Locale.ROOT).contains("neutralizing an enemy")) return;
        Matcher matcher = KILL.matcher(text);
        String weapon = matcher.find() ? matcher.group(1) : CherryWeapons.held();
        kill(weapon, text.toLowerCase(Locale.ROOT).contains("head"));
    }

    private void kill(String weapon, boolean saysHead) {
        CombatEvent.Hit last = lastHit != null && System.currentTimeMillis() - lastHit.shot.time < 3000 ? lastHit : null;
        boolean headshot = saysHead || last != null && last.zone == CombatEvent.Zone.HEAD;
        boolean wall = last != null && CherryAim.wallThickness(last.point) > 0;
        kills++;
        Ruhtles.EVENT_BUS.post(new CombatEvent.Kill(weapon, last == null ? null : last.target, headshot, wall));
        CombatLogger.log(CombatLogger.Kind.KILL, weapon + (headshot ? " | headshot" : "") + (wall ? " | wallbang" : ""));
    }
}
