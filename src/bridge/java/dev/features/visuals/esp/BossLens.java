package dev.features.visuals.esp;

import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.world.JapanFx;
import dev.gfx.world.Projector;
import dev.gfx.world.World3D;
import dev.lib.Color;
import dev.ui.kit.Animation;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.hurtingprojectile.DragonFireball;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class BossLens extends Module {
    private static final int DRAGON = 0xFFC77DFF;
    private static final int WITHER = 0xFFB9B9D6;
    private static final int GUARDIAN = 0xFF4FE3C8;
    private static final int ELDER = 0xFFE8D9A8;
    private static final int WARDEN = 0xFF26C6DA;
    private static final int DANGER = 0xFFFF4A5A;
    private static final int CALM = 0xCCFFFFFF;

    private static final float CARD_WIDTH = 132;
    private static final float PAD = 7;

    private final BooleanSetting dragon = add(new BooleanSetting("Dragon", "The ender dragon: its phase, the fireball and breath landing spots, the perch on the portal", true));
    private final BooleanSetting wither = add(new BooleanSetting("Wither", "The wither: the spawn countdown with its blast radius, the armor at half health and what each head is aiming at", true));
    private final BooleanSetting guardians = add(new BooleanSetting("Guardians", "Guardians and elder guardians: the laser target and how far the beam has charged", true));
    private final BooleanSetting warden = add(new BooleanSetting("Warden", "The warden: its pose and the sonic boom charge with a countdown to the hit", true));
    private final BooleanSetting showCard = add(new BooleanSetting("Show Card", "A panel over each boss with its name, health, current phase and the timer to the next attack", true));
    private final BooleanSetting showLines = add(new BooleanSetting("Show Attack Lines", "Lines, rings and markers in the world where the attack will land, visible through walls", true));
    private final NumberSetting range = add(new NumberSetting("Range", "How far away bosses are read, in blocks", 128, 16, 256, 8));

    private record Reading(LivingEntity boss, String name, int color, String phase, int phaseColor, float timer, float progress,
                           boolean estimate, @Nullable String chip, boolean danger) {
    }

    private record PhaseMark(EnderDragonPhase<?> phase, long start) {
    }

    private final Map<Integer, PhaseMark> dragonPhases = new HashMap<>();
    private final Map<Integer, Animation> appear = new HashMap<>();
    private final Map<Integer, Animation> healthShown = new HashMap<>();
    private long ticks;
    private long lastFrame;
    private float partial;

    public BossLens() {
        super("BossLens", "Shows each boss's attack phase, the timer to its next attack and where it will land", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        dragonPhases.clear();
        appear.clear();
        healthShown.clear();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        onDisable();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        onDisable();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        ticks++;
        Map<Integer, Boolean> seen = new HashMap<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof EnderDragon dragonEntity)) continue;
            seen.put(dragonEntity.getId(), true);
            EnderDragonPhase<?> phase = dragonEntity.getPhaseManager().getCurrentPhase().getPhase();
            PhaseMark mark = dragonPhases.get(dragonEntity.getId());
            if (mark == null || mark.phase != phase) dragonPhases.put(dragonEntity.getId(), new PhaseMark(phase, ticks));
        }
        dragonPhases.keySet().removeIf(id -> !seen.containsKey(id));
    }

    private float phaseAge(EnderDragon dragonEntity) {
        PhaseMark mark = dragonPhases.get(dragonEntity.getId());
        return mark == null ? 0 : ticks - mark.start + partial;
    }

    private List<Reading> readings(float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        List<Reading> out = new ArrayList<>();
        if (mc.level == null || mc.player == null) return out;
        partial = partialTicks;
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        double max = range.get();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !living.isAlive() && !(living instanceof EnderDragon)) continue;
            if (living.getPosition(partialTicks).distanceTo(camera) > max) continue;
            Reading reading = null;
            if (living instanceof EnderDragon d && dragon.isEnabled()) reading = readDragon(d);
            else if (living instanceof WitherBoss w && wither.isEnabled()) reading = readWither(w);
            else if (living instanceof Guardian g && guardians.isEnabled()) reading = readGuardian(g, partialTicks);
            else if (living instanceof Warden w && warden.isEnabled()) reading = readWarden(w, partialTicks);
            if (reading != null) out.add(reading);
        }
        return out;
    }

    private Reading readDragon(EnderDragon d) {
        Minecraft mc = Minecraft.getInstance();
        EnderDragonPhase<?> phase = d.getPhaseManager().getCurrentPhase().getPhase();
        float age = phaseAge(d);
        String name = "Ender Dragon";
        if (phase == EnderDragonPhase.STRAFE_PLAYER) {
            Player target = strafeTarget(d);
            return new Reading(d, name, DRAGON, "Strafing, fireball incoming", DANGER, -1, 0, true,
                target == mc.player ? "YOU" : null, target == mc.player);
        }
        if (phase == EnderDragonPhase.CHARGING_PLAYER) {
            boolean atMe = chargeAimsAt(d, mc.player);
            return new Reading(d, name, DRAGON, atMe ? "Charging you" : "Charging", DANGER, -1, 0, false, atMe ? "YOU" : null, atMe);
        }
        if (phase == EnderDragonPhase.SITTING_SCANNING) {
            boolean close = closeToPerch(d, mc.player);
            float total = close ? 25 : 100;
            return new Reading(d, name, DRAGON, close ? "Perched, about to roar" : "Perched, looking around", 0xFFFFD166,
                Math.max(0, (total - age) / 20), Math.min(1, age / total), true, "PERCHED", false);
        }
        if (phase == EnderDragonPhase.SITTING_ATTACKING) {
            float total = 41;
            return new Reading(d, name, DRAGON, "Roaring, breath next", 0xFFFF9F43, Math.max(0, (total - age) / 20), Math.min(1, age / total),
                false, "PERCHED", false);
        }
        if (phase == EnderDragonPhase.SITTING_FLAMING) {
            float total = 200;
            return new Reading(d, name, DRAGON, age < 10 ? "Breath landing" : "Breathing", DANGER, Math.max(0, (total - age) / 20),
                Math.min(1, age / total), false, "PERCHED", false);
        }
        String label;
        int color = CALM;
        if (phase == EnderDragonPhase.HOLDING_PATTERN) label = "Circling";
        else if (phase == EnderDragonPhase.LANDING_APPROACH) {
            label = "Heading for the portal";
            color = 0xFFFFD166;
        } else if (phase == EnderDragonPhase.LANDING) {
            label = "Landing on the portal";
            color = 0xFFFFD166;
        } else if (phase == EnderDragonPhase.TAKEOFF) label = "Taking off";
        else if (phase == EnderDragonPhase.DYING) label = "Dying";
        else label = "Hovering";
        return new Reading(d, name, DRAGON, label, color, -1, 0, false, null, false);
    }

    private Reading readWither(WitherBoss w) {
        Minecraft mc = Minecraft.getInstance();
        String name = "Wither";
        int invulnerable = w.getInvulnerableTicks();
        if (invulnerable > 0) {
            float left = Math.max(0, invulnerable - partial);
            return new Reading(w, name, WITHER, "Charging up, blast at 0", 0xFFFFD166, left / 20, 1 - left / 220f, false, "SPAWNING", false);
        }
        boolean atMe = false;
        for (int i = 0; i < 3; i++) atMe |= w.getAlternativeTarget(i) == mc.player.getId();
        String chip = w.isPowered() ? "ARMORED" : null;
        String label = w.isPowered() ? "Armored, arrows bounce" : atMe ? "Aiming at you" : "Hunting";
        int color = atMe ? DANGER : w.isPowered() ? 0xFF9AA8FF : CALM;
        return new Reading(w, name, WITHER, label, color, -1, 0, false, atMe ? "YOU" : chip, atMe);
    }

    private @Nullable Reading readGuardian(Guardian g, float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        boolean elder = g instanceof ElderGuardian;
        if (!elder && !g.hasActiveAttackTarget()) return null;
        String name = elder ? "Elder Guardian" : "Guardian";
        int color = elder ? ELDER : GUARDIAN;
        if (!g.hasActiveAttackTarget()) return new Reading(g, name, color, "Watching", CALM, -1, 0, false, null, false);
        LivingEntity target = g.getActiveAttackTarget();
        float duration = g.getAttackDuration();
        float scale = Math.clamp(g.getAttackAnimationScale(partialTicks), 0, 1);
        boolean atMe = target == mc.player;
        return new Reading(g, name, color, atMe ? "Beam locked on you" : "Charging beam", atMe ? DANGER : 0xFFFFD166,
            (1 - scale) * duration / 20, scale, false, atMe ? "YOU" : null, atMe);
    }

    private Reading readWarden(Warden w, float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        String name = "Warden";
        float boom = sonicBoomAge(w, partialTicks);
        if (boom >= 0) {
            boolean atMe = boomAimsAt(w, mc.player, partialTicks);
            return new Reading(w, name, WARDEN, atMe ? "Sonic boom at you" : "Sonic boom charging", DANGER,
                Math.max(0, (34 - boom) / 20), Math.min(1, boom / 34), true, atMe ? "YOU" : null, atMe);
        }
        Pose pose = w.getPose();
        String label = switch (pose) {
            case ROARING -> "Roaring";
            case SNIFFING -> "Sniffing";
            case EMERGING -> "Emerging";
            case DIGGING -> "Digging away";
            default -> "Hunting";
        };
        return new Reading(w, name, WARDEN, label, pose == Pose.ROARING ? 0xFFFF9F43 : CALM, -1, 0, false, null, false);
    }

    private static float sonicBoomAge(Warden w, float partialTicks) {
        if (!w.sonicBoomAnimationState.isStarted()) return -1;
        float age = w.sonicBoomAnimationState.getTimeInMillis(w.tickCount + partialTicks) / 50f;
        return age >= 0 && age < 60 ? age : -1;
    }

    private static Vec3 wardenChest(Warden w, float partialTicks) {
        return w.getPosition(partialTicks).add(w.getAttachments().get(EntityAttachment.WARDEN_CHEST, 0, w.getYRot()));
    }

    private static boolean boomAimsAt(Warden w, @Nullable Player player, float partialTicks) {
        if (player == null || !w.closerThan(player, 15, 20)) return false;
        Vec3 look = Vec3.directionFromRotation(w.getXRot(), w.getYHeadRot());
        Vec3 to = player.getEyePosition(partialTicks).subtract(wardenChest(w, partialTicks));
        Vec3 flatLook = new Vec3(look.x, 0, look.z);
        Vec3 flatTo = new Vec3(to.x, 0, to.z);
        if (flatLook.lengthSqr() < 1.0e-6 || flatTo.lengthSqr() < 1.0e-6) return true;
        return flatLook.normalize().dot(flatTo.normalize()) > Math.cos(Math.toRadians(35));
    }

    private static @Nullable Player strafeTarget(EnderDragon d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        Vec3 podium = Vec3.atBottomCenterOf(EnderDragonFight.getPodiumLocation(d.getFightOrigin()));
        Player best = null;
        double bestDistance = 150 * 150;
        for (Player player : mc.level.players()) {
            if (player.isSpectator() || player.isCreative() || !player.isAlive()) continue;
            double distance = player.position().distanceToSqr(podium.x, player.getY(), podium.z);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = player;
            }
        }
        return best;
    }

    private static Vec3 flightDirection(EnderDragon d) {
        Vec3 moved = new Vec3(d.getX() - d.xo, d.getY() - d.yo, d.getZ() - d.zo);
        if (moved.lengthSqr() < 1.0e-4) return d.getViewVector(1).scale(-1);
        return moved.normalize();
    }

    private static boolean chargeAimsAt(EnderDragon d, @Nullable Player player) {
        if (player == null) return false;
        Vec3 from = d.position();
        Vec3 direction = flightDirection(d);
        Vec3 to = player.position().subtract(from);
        double along = to.dot(direction);
        if (along < 0 || along > 150) return false;
        return to.subtract(direction.scale(along)).length() < 6;
    }

    private static boolean closeToPerch(EnderDragon d, @Nullable Player player) {
        return player != null && !player.isCreative() && !player.isSpectator() && player.distanceTo(d) <= 20 && Math.abs(player.getY() - d.getY()) <= 10;
    }

    private static Vec3 dragonHead(EnderDragon d, float partialTicks) {
        Vec3 offset = d.head.position().subtract(d.position());
        return d.getPosition(partialTicks).add(offset).add(0, d.head.getBbHeight() * 0.5, 0);
    }

    private static @Nullable Vec3 ground(double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Math.floor(x), Math.min(y, mc.level.getMaxY()), Math.floor(z));
        if (!mc.level.hasChunkAt(pos)) return null;
        for (int i = 0; i < 128 && pos.getY() >= mc.level.getMinY(); i++) {
            if (!mc.level.getBlockState(pos).isAir()) return new Vec3(x, pos.getY() + 1, z);
            pos.move(0, -1, 0);
        }
        return null;
    }

    private static @Nullable Vec3 perch(EnderDragon d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        BlockPos podium = EnderDragonFight.getPodiumLocation(d.getFightOrigin());
        return ground(podium.getX() + 0.5, mc.level.getMaxY(), podium.getZ() + 0.5);
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        if (!showLines.isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        float pt = event.partialTicks;
        float time = (System.currentTimeMillis() % 1_000_000L) / 1000f;
        Vec3 camera = event.world.camera();
        World3D.Mesh lines = event.world.mesh(World3D.Layer.GLOW_XRAY);
        World3D.Mesh floor = event.world.mesh(World3D.Layer.GLOW);

        boolean anyDragon = false;
        for (Reading reading : readings(pt)) {
            switch (reading.boss) {
                case EnderDragon d -> {
                    anyDragon = true;
                    drawDragon(lines, floor, camera, d, reading, pt, time);
                }
                case WitherBoss w -> drawWither(lines, floor, camera, w, pt, time);
                case Guardian g -> drawGuardian(lines, floor, camera, g, reading, pt, time);
                case Warden w -> drawWarden(lines, camera, w, reading, pt, time);
                default -> {
                }
            }
        }
        if (anyDragon) {
            Vec3 me = mc.player.position();
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (entity instanceof DragonFireball fireball) drawFireball(lines, floor, camera, fireball, pt, time);
                else if (entity instanceof AreaEffectCloud cloud && cloud.position().distanceTo(me) < range.get()) {
                    float r = cloud.getRadius();
                    boolean inside = cloud.position().distanceToSqr(me.x, cloud.getY(), me.z) < r * r && Math.abs(me.y - cloud.getY()) < 2;
                    int c = inside ? DANGER : DRAGON;
                    Vec3 at = cloud.getPosition(pt).add(0, 0.05, 0);
                    JapanFx.disc(floor, at, new Vec3(1, 0, 0), new Vec3(0, 0, 1), r, Color.withAlpha(c, 0.10f), Color.withAlpha(c, 0.22f), 48);
                    JapanFx.ring(floor, at, r, 0.18, Color.withAlpha(c, 0.8f), 64);
                }
            }
        }
        lines.submit();
        floor.submit();
    }

    private void drawDragon(World3D.Mesh lines, World3D.Mesh floor, Vec3 camera, EnderDragon d, Reading reading, float pt, float time) {
        Minecraft mc = Minecraft.getInstance();
        EnderDragonPhase<?> phase = d.getPhaseManager().getCurrentPhase().getPhase();
        Vec3 head = dragonHead(d, pt);
        if (phase == EnderDragonPhase.STRAFE_PLAYER) {
            Player target = strafeTarget(d);
            if (target != null) {
                Vec3 at = target.getPosition(pt).add(0, target.getBbHeight() * 0.5, 0);
                dashed(lines, camera, head, at, 0.12, Color.withAlpha(target == mc.player ? DANGER : DRAGON, 0.9f), time);
                targetMarker(floor, target.getPosition(pt).add(0, 0.05, 0), 1.2, target == mc.player ? DANGER : DRAGON, time);
            }
        } else if (phase == EnderDragonPhase.CHARGING_PLAYER) {
            Vec3 direction = flightDirection(d);
            Vec3 end = head.add(direction.scale(48));
            int c = reading.danger ? DANGER : DRAGON;
            JapanFx.streak(lines, camera, head, end, 0.35, Color.withAlpha(c, 0.95f), Color.withAlpha(c, 0));
            chevrons(lines, camera, head, direction, 40, c, time);
        } else if (phase == EnderDragonPhase.LANDING_APPROACH || phase == EnderDragonPhase.LANDING) {
            Vec3 perch = perch(d);
            if (perch != null) {
                Vec3 at = perch.add(0, 0.05, 0);
                float pulse = (time * 0.8f) % 1f;
                JapanFx.ring(floor, at, 3, 0.25, Color.withAlpha(0xFFFFD166, 0.9f), 64);
                JapanFx.ring(floor, at, 1 + pulse * 5, 0.15, Color.withAlpha(0xFFFFD166, 0.6f * (1 - pulse)), 64);
                JapanFx.beam(floor, at, 6, 0.6, Color.withAlpha(0xFFFFD166, 0.35f), 16);
                if (phase == EnderDragonPhase.LANDING) JapanFx.streak(lines, camera, head, perch.add(0, 1, 0), 0.1,
                    Color.withAlpha(0xFFFFD166, 0.7f), Color.withAlpha(0xFFFFD166, 0.15f));
            }
        } else if (phase == EnderDragonPhase.SITTING_ATTACKING || phase == EnderDragonPhase.SITTING_FLAMING) {
            Vec3 headNow = d.head.position();
            Vec3 flat = new Vec3(headNow.x - d.getX(), 0, headNow.z - d.getZ());
            if (flat.lengthSqr() > 1.0e-6) {
                flat = flat.normalize();
                Vec3 center = ground(headNow.x + flat.x * 2.5, headNow.y + d.head.getBbHeight() * 0.5, headNow.z + flat.z * 2.5);
                if (center != null) {
                    float fill = reading.progress;
                    Vec3 at = center.add(0, 0.06, 0);
                    int c = phase == EnderDragonPhase.SITTING_FLAMING ? DANGER : 0xFFFF9F43;
                    JapanFx.ring(floor, at, 5, 0.2, Color.withAlpha(c, 0.85f), 64);
                    arc(floor, at, 5.45, 0.12, 0, fill * Math.PI * 2, Color.withAlpha(c, 0.95f), 64);
                    if (phase == EnderDragonPhase.SITTING_ATTACKING) {
                        float pulse = (time * 1.5f) % 1f;
                        JapanFx.ring(floor, at, 5 * pulse, 0.15, Color.withAlpha(c, 0.5f * (1 - pulse)), 48);
                    }
                }
            }
        } else if (phase == EnderDragonPhase.SITTING_SCANNING) {
            Vec3 at = d.getPosition(pt).add(0, 0.05, 0);
            JapanFx.ring(floor, at, 20, 0.2, Color.withAlpha(0xFFFFD166, 0.5f), 96);
            arc(floor, at, 20.4, 0.1, 0, reading.progress * Math.PI * 2, Color.withAlpha(0xFFFFD166, 0.8f), 96);
        }
    }

    private void drawFireball(World3D.Mesh lines, World3D.Mesh floor, Vec3 camera, DragonFireball fireball, float pt, float time) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 velocity = fireball.getDeltaMovement();
        if (velocity.lengthSqr() < 1.0e-6) return;
        Vec3 from = fireball.getPosition(pt);
        Vec3 to = from.add(velocity.normalize().scale(96));
        HitResult hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, fireball));
        if (hit.getType() == HitResult.Type.MISS) return;
        Vec3 impact = hit.getLocation();
        JapanFx.streak(lines, camera, from, impact, 0.12, Color.withAlpha(DRAGON, 0.85f), Color.withAlpha(DANGER, 0.6f));
        Vec3 landing = ground(impact.x, impact.y + 0.5, impact.z);
        if (landing != null) targetMarker(floor, landing.add(0, 0.06, 0), 3, DANGER, time);
    }

    private void drawWither(World3D.Mesh lines, World3D.Mesh floor, Vec3 camera, WitherBoss w, float pt, float time) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 feet = w.getPosition(pt);
        int invulnerable = w.getInvulnerableTicks();
        if (invulnerable > 0) {
            float left = Math.max(0, invulnerable - pt) / 220f;
            Vec3 at = feet.add(0, 0.05, 0);
            JapanFx.ring(floor, at, 14, 0.3, Color.withAlpha(0xFFFFD166, 0.55f), 96);
            arc(floor, at, 14.6, 0.16, 0, (1 - left) * Math.PI * 2, Color.withAlpha(DANGER, 0.9f), 96);
            float pulse = (time * (1 + (1 - left) * 2)) % 1f;
            JapanFx.ring(floor, at, 14 * (1 - pulse), 0.2, Color.withAlpha(DANGER, 0.45f * pulse), 64);
            return;
        }
        float scale = w.getScale();
        for (int i = 0; i < 3; i++) {
            int id = w.getAlternativeTarget(i);
            if (id <= 0) continue;
            Entity target = mc.level.getEntity(id);
            if (target == null) continue;
            Vec3 head;
            if (i == 0) head = feet.add(0, 3.0 * scale, 0);
            else {
                double angle = Math.toRadians(w.yBodyRot + 180 * (i - 1));
                head = feet.add(Math.cos(angle) * 1.3 * scale, 2.2 * scale, Math.sin(angle) * 1.3 * scale);
            }
            boolean me = target == mc.player;
            int c = me ? DANGER : WITHER;
            Vec3 at = target.getPosition(pt).add(0, target.getBbHeight() * 0.5, 0);
            JapanFx.streak(lines, camera, head, at, me ? 0.12 : 0.07, Color.withAlpha(c, me ? 0.95f : 0.6f), Color.withAlpha(c, me ? 0.7f : 0.3f));
            JapanFx.glow(lines, camera, head, 0.35, Color.withAlpha(c, 0.6f));
            if (me) targetMarker(floor, target.getPosition(pt).add(0, 0.05, 0), 0.9, c, time);
        }
    }

    private void drawGuardian(World3D.Mesh lines, World3D.Mesh floor, Vec3 camera, Guardian g, Reading reading, float pt, float time) {
        if (!g.hasActiveAttackTarget()) return;
        LivingEntity target = g.getActiveAttackTarget();
        if (target == null) return;
        Vec3 eye = g.getEyePosition(pt);
        Vec3 at = target.getEyePosition(pt).subtract(0, target.getEyeHeight() * 0.5, 0);
        int c = reading.danger ? DANGER : reading.color;
        float fill = reading.progress;
        JapanFx.streak(lines, camera, eye, at, 0.08, Color.withAlpha(c, 0.25f), Color.withAlpha(c, 0.25f));
        Vec3 head = eye.add(at.subtract(eye).scale(fill));
        int bright = Color.lerp(c, 0xFFFFFFFF, fill * 0.5f);
        JapanFx.streak(lines, camera, eye, head, 0.12 + 0.1 * fill, Color.withAlpha(bright, 0.9f), Color.withAlpha(bright, 1f));
        JapanFx.glow(lines, camera, head, 0.25 + 0.25 * fill, Color.withAlpha(bright, 0.8f));
        if (fill > 0.85f) JapanFx.glow(lines, camera, at, 0.6 + 0.2 * (float) Math.sin(time * 30), Color.withAlpha(c, 0.7f));
    }

    private void drawWarden(World3D.Mesh lines, Vec3 camera, Warden w, Reading reading, float pt, float time) {
        float boom = sonicBoomAge(w, pt);
        if (boom < 0) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 chest = wardenChest(w, pt);
        Vec3 end;
        if (reading.danger) end = mc.player.getEyePosition(pt);
        else end = chest.add(Vec3.directionFromRotation(w.getXRot(), w.getYHeadRot()).scale(15));
        float fill = Math.min(1, boom / 34f);
        int c = Color.lerp(WARDEN, DANGER, fill);
        dashed(lines, camera, chest, end, 0.1 + 0.15 * fill, Color.withAlpha(c, 0.5f + 0.5f * fill), time * (1 + fill * 3));
        JapanFx.glow(lines, camera, chest, 0.4 + 0.6 * fill, Color.withAlpha(c, 0.7f));
    }

    private static void targetMarker(World3D.Mesh floor, Vec3 at, double radius, int color, float time) {
        float pulse = (time * 1.6f) % 1f;
        JapanFx.disc(floor, at, new Vec3(1, 0, 0), new Vec3(0, 0, 1), radius, Color.withAlpha(color, 0.18f), Color.withAlpha(color, 0.05f), 32);
        JapanFx.ring(floor, at, radius, 0.12, Color.withAlpha(color, 0.9f), 48);
        JapanFx.ring(floor, at, radius * (0.3 + 0.9 * pulse), 0.1, Color.withAlpha(color, 0.6f * (1 - pulse)), 48);
        double spin = time * 0.8;
        for (int i = 0; i < 4; i++) {
            double a = spin + i * Math.PI / 2;
            arc(floor, at, radius + 0.25, 0.07, a - 0.25, a + 0.25, Color.withAlpha(color, 0.85f), 6);
        }
    }

    private static void arc(World3D.Mesh mesh, Vec3 center, double radius, double width, double from, double to, int color, int segments) {
        if (to - from < 1.0e-3) return;
        int clear = Color.withAlpha(color, 0);
        int count = Math.max(2, (int) Math.ceil(segments * (to - from) / (Math.PI * 2)));
        for (int i = 0; i < count; i++) {
            double a0 = from + (to - from) * i / count;
            double a1 = from + (to - from) * (i + 1) / count;
            Vec3 d0 = new Vec3(Math.cos(a0), 0, Math.sin(a0));
            Vec3 d1 = new Vec3(Math.cos(a1), 0, Math.sin(a1));
            mesh.quad(center.add(d0.scale(radius - width)), clear, center.add(d1.scale(radius - width)), clear,
                center.add(d1.scale(radius)), color, center.add(d0.scale(radius)), color);
            mesh.quad(center.add(d0.scale(radius)), color, center.add(d1.scale(radius)), color,
                center.add(d1.scale(radius + width)), clear, center.add(d0.scale(radius + width)), clear);
        }
    }

    private static void dashed(World3D.Mesh mesh, Vec3 camera, Vec3 from, Vec3 to, double width, int color, float time) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 0.1) return;
        Vec3 direction = delta.scale(1 / length);
        double period = 1.1;
        double dash = 0.65;
        double offset = (time * 3) % period;
        for (double s = offset - period; s < length; s += period) {
            double a = Math.max(0, s);
            double b = Math.min(length, s + dash);
            if (b <= a) continue;
            JapanFx.streak(mesh, camera, from.add(direction.scale(a)), from.add(direction.scale(b)), width, color, color);
        }
    }

    private static void chevrons(World3D.Mesh mesh, Vec3 camera, Vec3 from, Vec3 direction, double length, int color, float time) {
        Vec3 side = direction.cross(JapanFx.UP);
        if (side.lengthSqr() < 1.0e-6) side = new Vec3(1, 0, 0);
        side = side.normalize();
        double spacing = 5;
        double offset = (time * 12) % spacing;
        for (double s = offset; s < length; s += spacing) {
            float fade = (float) (1 - s / length);
            Vec3 tip = from.add(direction.scale(s + 1.2));
            Vec3 back = from.add(direction.scale(s));
            int c = Color.withAlpha(color, 0.85f * fade);
            JapanFx.streak(mesh, camera, back.add(side.scale(1.2)), tip, 0.18, c, c);
            JapanFx.streak(mesh, camera, back.subtract(side.scale(1.2)), tip, 0.18, c, c);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onRenderHud(RenderHudEvent event) {
        if (!showCard.isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gui.hud.isHidden()) return;
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        float time = (System.currentTimeMillis() % 1_000_000L) / 1000f;

        Vec3 camera = mc.gameRenderer.mainCamera().position();
        List<Reading> readings = readings(event.tickDelta);
        Map<Integer, Boolean> alive = new HashMap<>();
        for (Reading reading : readings) alive.put(reading.boss.getId(), true);
        appear.keySet().removeIf(id -> !alive.containsKey(id));
        healthShown.keySet().removeIf(id -> !alive.containsKey(id));
        readings.sort((a, b) -> Double.compare(b.boss.position().distanceToSqr(camera), a.boss.position().distanceToSqr(camera)));
        for (Reading reading : readings) {
            LivingEntity boss = reading.boss;
            Vec3 top = boss.getPosition(event.tickDelta).add(0, boss.getBbHeight() + 0.6, 0);
            float[] screen = Projector.toScreen(top);
            if (screen == null) continue;
            double distance = top.distanceTo(camera);
            float scale = (float) Math.clamp(6 / Math.sqrt(Math.max(distance, 1)), 0.6, 1.1);
            drawCard(event.renderer, reading, screen[0], screen[1], scale, delta, time);
        }
    }

    private void drawCard(Renderer2D r, Reading reading, float x, float y, float scale, float delta, float time) {
        LivingEntity boss = reading.boss;
        float in = appear.computeIfAbsent(boss.getId(), k -> new Animation(0)).update(1, delta, 9);
        float healthTarget = Math.clamp(boss.getHealth() / Math.max(1, boss.getMaxHealth()), 0, 1);
        float health = healthShown.computeIfAbsent(boss.getId(), k -> new Animation(healthTarget)).update(healthTarget, delta, 8);

        boolean hasTimer = reading.timer >= 0;
        float height = hasTimer ? 50 : 38;
        float w = CARD_WIDTH;
        float s = scale * (0.85f + 0.15f * Animation.easeOutBack(in));

        r.push();
        r.translate(x, y);
        r.scale(s, s);
        r.translate(-w / 2, -height);
        r.pushAlpha(Math.min(1, in * 1.5f));

        r.shadow(0, 0, w, height, 6, 10, 0x66000000);
        r.rect(0, 0, w, height, 6, 0xC40D0D12);
        r.verticalGradient(0, 0, w, height, 6, Color.withAlpha(reading.color, 0.10f), Color.withAlpha(reading.color, 0));
        r.rect(0, 6, 2.5f, height - 12, 1.25f, reading.color);
        if (reading.danger) {
            float pulse = 0.5f + 0.5f * (float) Math.sin(time * 9);
            r.outline(0, 0, w, height, 6, 1, Color.withAlpha(DANGER, 0.45f + 0.5f * pulse));
        } else {
            r.outline(0, 0, w, height, 6, 0.6f, Theme.CARD_BORDER);
        }

        float row = 10;
        r.text(Theme.BOLD, reading.name, PAD + 2, Theme.textY(Theme.BOLD, 8.5f, row), 8.5f, Theme.TEXT);
        String hp = String.format(Locale.ROOT, "%.0f / %.0f", Math.max(0, boss.getHealth()), boss.getMaxHealth());
        r.text(Theme.MEDIUM, hp, w - PAD - Theme.MEDIUM.width(hp, 7), Theme.textY(Theme.MEDIUM, 7, row), 7, Theme.LABEL);

        float barX = PAD + 2;
        float barW = w - barX - PAD;
        r.rect(barX, 17, barW, 3.5f, 1.75f, Theme.TRACK);
        int hpColor = Color.lerp(DANGER, reading.color, health);
        if (health > 0.002f) r.horizontalGradient(barX, 17, barW * health, 3.5f, 1.75f, Color.lerp(hpColor, 0xFF000000, 0.15f), Color.lerp(hpColor, 0xFFFFFFFF, 0.25f));

        row = 28;
        float labelRight = w - PAD;
        if (reading.chip != null) {
            float chipW = Theme.BOLD.width(reading.chip, 6) + 8;
            int chipColor = reading.danger ? DANGER : reading.color;
            r.rect(w - PAD - chipW, row - 5, chipW, 10, 5, Color.withAlpha(chipColor, 0.22f));
            r.text(Theme.BOLD, reading.chip, w - PAD - chipW + 4, Theme.textY(Theme.BOLD, 6, row), 6, chipColor);
            labelRight -= chipW + 4;
        }
        String phase = fit(reading.phase, labelRight - (PAD + 2), 7.5f);
        r.text(Theme.MEDIUM, phase, PAD + 2, Theme.textY(Theme.MEDIUM, 7.5f, row), 7.5f, reading.phaseColor);

        if (hasTimer) {
            float timerY = 39;
            String seconds = (reading.estimate ? "~" : "") + String.format(Locale.ROOT, "%.1fs", reading.timer);
            float textW = Theme.BOLD.width(seconds, 7) + 5;
            float trackW = w - barX - PAD - textW;
            r.rect(barX, timerY - 1.25f, trackW, 2.5f, 1.25f, Theme.TRACK);
            float p = Math.clamp(reading.progress, 0, 1);
            int tc = reading.phaseColor;
            if (p > 0.002f) r.horizontalGradient(barX, timerY - 1.25f, trackW * p, 2.5f, 1.25f, Color.withAlpha(tc, 0.6f), tc);
            if (p > 0.002f) r.circle(barX + trackW * p, timerY, 2.2f + (reading.timer < 1 ? 0.8f * (float) Math.abs(Math.sin(time * 12)) : 0), tc);
            r.text(Theme.BOLD, seconds, w - PAD - textW + 5, Theme.textY(Theme.BOLD, 7, timerY), 7, reading.timer < 1 ? DANGER : Theme.TEXT_80);
        }

        r.popAlpha();
        r.pop();
    }

    private static String fit(String text, float width, float size) {
        if (Theme.MEDIUM.width(text, size) <= width) return text;
        String cut = text;
        while (cut.length() > 1 && Theme.MEDIUM.width(cut + "...", size) > width) cut = cut.substring(0, cut.length() - 1);
        return cut.trim() + "...";
    }
}
