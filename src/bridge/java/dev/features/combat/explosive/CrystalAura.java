package dev.features.combat.explosive;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import dev.game.combat.CombatMemory;
import dev.game.entity.TargetFilter;
import dev.game.inventory.PlayerInv;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationProcess;
import dev.game.rotation.RotationUtil;
import dev.game.world.BlockAim;
import dev.game.world.BlockPlace;
import dev.game.world.RayTraceUtil;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

public class CrystalAura extends Module {
    private static final int ROTATION_PRIORITY = 72;
    private static final float SUICIDE_MARGIN = 2;
    private static final long REHIT_MS = 600;
    private static final int SYNC_PRIORITY = 110;

    private final NumberSetting targetRadius = add(new NumberSetting("Target Radius", "Players this close become targets", 8, 4, 12, 0.5));
    private final NumberSetting placeRange = add(new NumberSetting("Place Range", "Reach for obsidian and crystals", 4.5, 3, 6, 0.1));
    private final NumberSetting breakRange = add(new NumberSetting("Break Range", "Reach for hitting crystals", 4.5, 1, 6, 0.1));
    private final NumberSetting minDamage = add(new NumberSetting("Min Damage", "Least blast damage to the enemy, health points", 6, 1, 20, 0.5));
    private final NumberSetting maxSelfDamage = add(new NumberSetting("Max Self Damage", "Most blast damage to you, health points", 8, 0, 20, 0.5));
    private final NumberSetting delay = add(new NumberSetting("Delay", "Milliseconds between actions", 0, 0, 500, 10));
    private final NumberSetting predictTicks = add(new NumberSetting("Predict Ticks", "Ticks the enemy's movement is extrapolated", 2, 0, 4, 1));
    private final BooleanSetting placeObsidian = add(new BooleanSetting("Place Obsidian", "Put down obsidian when there is no base nearby", true));
    private final BooleanSetting matrixBypass = add(new BooleanSetting("Matrix Bypass", "One action per tick, visible slot swaps and smooth turning", false));
    private final BooleanSetting legit = add(new BooleanSetting("Legit", "Turn to every target and never act through walls", false));
    private final BooleanSetting auraSync = add(new BooleanSetting("Aura Sync", "While AttackAura fights, place and break only in the gap between its hits: turn away to the crystal, then give the look back for the next hit", true));
    private final BooleanSetting swapBack = add(new BooleanSetting("Swap Back", "Put the slot you held back after placing and breaking", true));
    private final BooleanSetting fast = add(new BooleanSetting("Fast", "Break and place in the same tick and skip the wait when the look is already on the spot, to spam crystals", true));
    private final BooleanSetting breakOwn = add(new BooleanSetting("Break Own", "Always break the crystals you placed, even when the enemy moved away, as long as the blast cannot kill you", true));
    private final BooleanSetting antiSuicide = add(new BooleanSetting("Anti Suicide", "Never set off a blast that could kill you", true));
    private final BooleanSetting render = add(new BooleanSetting("Render Position", "Highlight the spot being used", true));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0x50E0407A));

    private record Spot(BlockPos base, boolean needsObsidian, float enemy, float self) {
    }

    private final Map<Integer, Long> struck = new HashMap<>();
    private final Map<Long, Long> placed = new HashMap<>();
    private @Nullable LivingEntity target;
    private @Nullable BlockPos shown;
    private long shownAt;
    private long lastAction;
    private int lastActionTick = -100;
    private int swappedTick = -100;
    private int tick;

    public CrystalAura() {
        super("CrystalAura", "Places obsidian and end crystals at enemies and blows them up", Category.COMBAT);
    }

    @Override
    protected void onEnable() {
        struck.clear();
        target = null;
        shown = null;
        lastAction = 0;
        lastActionTick = -100;
        swappedTick = -100;
    }

    @Override
    protected void onDisable() {
        target = null;
    }

    private boolean synced;

    private boolean rotating() {
        return true;
    }

    private int priority() {
        return synced ? SYNC_PRIORITY : ROTATION_PRIORITY;
    }

    /** With AttackAura on a target: act only right after its hit and while its cooldown is still far from ready. */
    private boolean auraGap(LocalPlayer player) {
        dev.features.combat.aura.AttackAura aura = dev.boot.Ruhtles.MODULES.get(dev.features.combat.aura.AttackAura.class);
        synced = false;
        if (!auraSync.isEnabled() || aura == null || aura.getTarget() == null) return true;
        synced = true;
        long since = aura.msSinceAttack();
        return since > 0 && player.getAttackStrengthScale(0.5f) < 0.9f;
    }

    private float turnSpeed() {
        return synced ? 180 : legit.isEnabled() ? 35 : matrixBypass.isEnabled() ? 55 : 180;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        tick++;
        if (player == null || mc.level == null || mc.gameMode == null || mc.gui.screen() != null) return;
        long now = System.currentTimeMillis();
        struck.values().removeIf(t -> now - t > REHIT_MS * 5);
        placed.values().removeIf(t -> now - t > 15000);

        RotationProcess process = RotationProcess.get();
        sent = process.isRotating() ? process.getServerRotation() : Rotation.fromPlayer(player);
        if (homeSlot >= 0 && (tick - lastActionTick > 3 || !swapBack.isEnabled())) {
            if (swapBack.isEnabled() && PlayerInv.inventory().getSelectedSlot() != homeSlot) PlayerInv.select(homeSlot);
            homeSlot = -1;
        }

        target = findTarget(player, mc.level);
        if (target == null) return;
        if (player.isUsingItem() && !player.getUseItem().is(Items.END_CRYSTAL)) return;
        if (now - lastAction < delay.get()) return;
        if (matrixBypass.isEnabled() && tick - lastActionTick < 2) return;
        boolean gap = auraGap(player);

        EndCrystal crystal = gap ? pickCrystal(player, mc.level) : null;
        if (crystal != null) {
            boolean done = hit(player, crystal);
            if (done) markAction(now);
            if (!done || !fast.isEnabled() || matrixBypass.isEnabled()) return;
        }

        Spot spot = pickSpot(player, mc.level);
        if (spot == null) return;
        shown = spot.base();
        shownAt = now;
        if (spot.needsObsidian()) {
            if (putObsidian(player, spot.base())) markAction(now);
        } else if (gap && putCrystal(player, spot.base())) {
            markAction(now);
        }
    }

    private void markAction(long now) {
        lastAction = now;
        lastActionTick = tick;
    }

    private @Nullable LivingEntity findTarget(LocalPlayer player, Level level) {
        double radius = targetRadius.get();
        LivingEntity remembered = CombatMemory.get().target();
        if (remembered instanceof Player p && valid(player, p, radius)) return p;
        Player best = null;
        double bestDist = Double.MAX_VALUE;
        for (Player p : level.players()) {
            if (!valid(player, p, radius)) continue;
            double d = player.distanceToSqr(p);
            if (d < bestDist) {
                bestDist = d;
                best = p;
            }
        }
        return best;
    }

    private static boolean valid(LocalPlayer self, Player p, double radius) {
        return p != self && p.isAlive() && !p.isDeadOrDying() && p.getHealth() > 0 && !p.isSpectator() && !p.isCreative() && self.distanceTo(p) <= radius && TargetFilter.allowed(p);
    }

    private float @Nullable [] evaluate(LocalPlayer player, Vec3 blast) {
        LivingEntity enemy = target;
        if (enemy == null) return null;
        float self = BlastMath.hurt(blast, BlastMath.CRYSTAL_POWER, player, null);
        float health = player.getHealth() + player.getAbsorptionAmount();
        if (antiSuicide.isEnabled() && self >= health - SUICIDE_MARGIN) return null;
        float dealt = BlastMath.hurt(blast, BlastMath.CRYSTAL_POWER, enemy, BlastMath.predictedBox(enemy, predictTicks.getInt()), null);
        boolean kills = dealt >= enemy.getHealth() + enemy.getAbsorptionAmount();
        if (self > maxSelfDamage.get() && !(kills && !antiSuicide.isEnabled())) return null;
        if (dealt < minDamage.get() && !kills) return null;
        return new float[]{dealt, self};
    }

    private boolean own(EndCrystal crystal, long now) {
        Long at = placed.get(crystal.blockPosition().below().asLong());
        return at != null && now - at < 15000;
    }

    private boolean safe(LocalPlayer player, Vec3 blast) {
        float self = BlastMath.hurt(blast, BlastMath.CRYSTAL_POWER, player, null);
        return self < player.getHealth() + player.getAbsorptionAmount() - SUICIDE_MARGIN;
    }

    private boolean reachable(LocalPlayer player, Vec3 point, double range) {
        if (player.getEyePosition().distanceTo(point) > range) return false;
        return !legit.isEnabled() || RayTraceUtil.canSee(player, point);
    }

    private @Nullable EndCrystal pickCrystal(LocalPlayer player, Level level) {
        long now = System.currentTimeMillis();
        EndCrystal best = null;
        float bestDamage = -1;
        double range = breakRange.get();
        for (EndCrystal crystal : level.getEntitiesOfClass(EndCrystal.class, player.getBoundingBox().inflate(range + 1), e -> e.isAlive() && !e.isRemoved())) {
            Long last = struck.get(crystal.getId());
            if (last != null && now - last < REHIT_MS) continue;
            if (!player.isWithinEntityInteractionRange(crystal.getBoundingBox(), -0.05) || !reachable(player, crystal.getBoundingBox().getCenter(), range)) continue;
            float[] score = evaluate(player, crystal.position());
            if (score == null && breakOwn.isEnabled() && own(crystal, now) && safe(player, crystal.position())) score = new float[]{0, 0};
            if (score != null && score[0] > bestDamage) {
                bestDamage = score[0];
                best = crystal;
            }
        }
        return best;
    }

    private final Map<Character, String> aimKey = new HashMap<>();
    private final Map<Character, Integer> aimTick = new HashMap<>();
    private Rotation sent;
    private int homeSlot = -1;

    /** The look reaches the server with the movement packet after this tick, so act one tick after the aim first lands. */
    private boolean settled(String key) {
        char kind = key.charAt(0);
        if (!key.equals(aimKey.get(kind))) {
            aimKey.put(kind, key);
            aimTick.put(kind, tick);
            return false;
        }
        return tick > aimTick.get(kind);
    }

    private void rememberHome() {
        if (homeSlot < 0) homeSlot = PlayerInv.inventory().getSelectedSlot();
    }

    /** A point on the crystal whose look ray meets the crystal before any other entity (Grim EntityPierce). */
    private static @Nullable Vec3 openPoint(LocalPlayer player, EndCrystal crystal, double reach, java.util.function.Predicate<Entity> solid) {
        var box = crystal.getBoundingBox();
        Vec3 c = box.getCenter();
        double hx = box.getXsize() * 0.35, hy = box.getYsize() * 0.35, hz = box.getZsize() * 0.35;
        Vec3[] points = { c, c.add(0, hy, 0), c.add(hx, hy, hz), c.add(-hx, hy, hz), c.add(hx, hy, -hz), c.add(-hx, hy, -hz),
            c.add(hx, 0, 0), c.add(-hx, 0, 0), c.add(0, 0, hz), c.add(0, 0, -hz), c.add(0, -hy, 0) };
        for (Vec3 point : points) {
            Rotation look = RotationUtil.toLocation(player.getEyePosition(), point);
            if (RayTraceUtil.raytrace(player, look, reach, solid) == crystal) return point;
        }
        return null;
    }

    private boolean hit(LocalPlayer player, EndCrystal crystal) {
        Minecraft mc = Minecraft.getInstance();
        double reach = Math.min(breakRange.get(), player.entityInteractionRange());
        java.util.function.Predicate<Entity> solid = e -> e.isPickable() && !e.isSpectator();
        if (rotating()) {
            Vec3 open = openPoint(player, crystal, reach, solid);
            Vec3 aim = open != null ? open : crystal.getBoundingBox().getCenter();
            BlockAim.aimRotation(RotationUtil.toLocation(player.getEyePosition(), aim), priority(), turnSpeed(), turnSpeed() * 0.6f);
            RotationProcess rp = RotationProcess.get();
            Rotation facing = rp.isRotating() ? rp.getServerRotation() : Rotation.fromPlayer(player);
            if (RayTraceUtil.raytrace(player, facing, reach, open != null ? solid : e -> e == crystal) != crystal) return false;
            boolean ready = fast.isEnabled() && sent != null && RayTraceUtil.raytrace(player, sent, reach, open != null ? solid : e -> e == crystal) == crystal;
            if (!ready && !settled("c" + crystal.getId())) return false;
        }
        mc.gameMode.attack(player, crystal);
        player.swing(InteractionHand.MAIN_HAND, player.getItemInHand(InteractionHand.MAIN_HAND).getAttackAnimation(), false);
        struck.put(crystal.getId(), System.currentTimeMillis());
        return true;
    }

    private @Nullable Spot pickSpot(LocalPlayer player, Level level) {
        LivingEntity enemy = target;
        if (enemy == null) return null;
        BlockPos feet = enemy.blockPosition();
        double range = placeRange.get();
        Spot ready = null;
        Spot needsBase = null;
        boolean haveObsidian = placeObsidian.isEnabled() && PlayerInv.findHotbar(s -> s.is(Items.OBSIDIAN)) >= 0;
        for (BlockPos mutable : BlockPos.betweenClosed(feet.offset(-4, -3, -4), feet.offset(4, 1, 4))) {
            BlockPos pos = mutable.immutable();
            if (player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > (range + 1) * (range + 1)) continue;
            if (!level.getBlockState(pos.above()).isAir() || occupied(level, pos.above())) continue;
            BlockState state = level.getBlockState(pos);
            boolean base = state.is(Blocks.OBSIDIAN) || state.is(Blocks.BEDROCK);
            if (!base && !(haveObsidian && state.canBeReplaced())) continue;
            Vec3 blast = new Vec3(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
            float[] score = evaluate(player, blast);
            if (score == null) continue;
            if (base) {
                Vec3 face = Vec3.atCenterOf(pos).add(0, 0.5, 0);
                if (!reachable(player, face, range)) continue;
                if (legit.isEnabled() && BlockAim.visibleTop(pos, range) == null) continue;
                if (ready == null || score[0] > ready.enemy() || score[0] == ready.enemy() && score[1] < ready.self()) {
                    ready = new Spot(pos, false, score[0], score[1]);
                }
            } else {
                if (blocksBody(level, pos, player, enemy)) continue;
                BlockHitResult against = BlockPlace.against(pos, range);
                if (against == null || !reachable(player, against.getLocation(), range)) continue;
                if (needsBase == null || score[0] > needsBase.enemy()) {
                    needsBase = new Spot(pos, true, score[0], score[1]);
                }
            }
        }
        return ready != null ? ready : needsBase;
    }

    private static boolean occupied(Level level, BlockPos crystalPos) {
        AABB space = new AABB(crystalPos).expandTowards(0, 1, 0);
        for (Entity e : level.getEntities(null, space)) {
            if (e instanceof ItemEntity || e instanceof ExperienceOrb || e instanceof EndCrystal) continue;
            return true;
        }
        return false;
    }

    private static boolean blocksBody(Level level, BlockPos pos, LivingEntity a, LivingEntity b) {
        AABB cell = new AABB(pos);
        if (cell.intersects(a.getBoundingBox()) || cell.intersects(b.getBoundingBox())) return true;
        return !level.getEntities(null, cell).isEmpty();
    }

    private int handSlot(int slot) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!matrixBypass.isEnabled()) return slot;
        if (PlayerInv.inventory().getSelectedSlot() != slot) {
            rememberHome();
            PlayerInv.select(slot);
            swappedTick = tick;
            return -1;
        }
        return tick - swappedTick >= 1 && player != null ? slot : -1;
    }

    private boolean putObsidian(LocalPlayer player, BlockPos pos) {
        int slot = PlayerInv.findHotbar(s -> s.is(Items.OBSIDIAN));
        if (slot < 0) return false;
        BlockHitResult against = BlockPlace.against(pos, placeRange.get());
        if (against == null) return false;
        if (!BlockPlace.aimed(against, rotating(), priority(), turnSpeed(), placeRange.get())) return false;
        if (!settled("o" + pos.asLong())) return false;
        if (handSlot(slot) < 0) return false;
        boolean silent = swapBack.isEnabled() && !matrixBypass.isEnabled() && !legit.isEnabled();
        if (!silent) rememberHome();
        BlockPlace.use(against, slot, silent);
        return true;
    }

    private boolean putCrystal(LocalPlayer player, BlockPos base) {
        Minecraft mc = Minecraft.getInstance();
        BlockHitResult top = BlockPlace.top(base);
        boolean offhand = player.getOffhandItem().is(Items.END_CRYSTAL);
        int slot = offhand ? -1 : PlayerInv.findHotbar(s -> s.is(Items.END_CRYSTAL));
        if (!offhand && slot < 0) return false;
        if (!BlockPlace.aimed(top, rotating(), priority(), turnSpeed(), placeRange.get())) return false;
        if (!settled("p" + base.asLong())) return false;
        placed.put(base.asLong(), System.currentTimeMillis());
        if (offhand) {
            mc.gameMode.useItemOn(player, InteractionHand.OFF_HAND, top);
            player.swing(InteractionHand.OFF_HAND, player.getItemInHand(InteractionHand.OFF_HAND).getAttackAnimation(), false);
            return true;
        }
        if (handSlot(slot) < 0) return false;
        boolean silent = swapBack.isEnabled() && !matrixBypass.isEnabled() && !legit.isEnabled();
        if (!silent) rememberHome();
        BlockPlace.use(top, slot, silent);
        return true;
    }

    private @Nullable Vec3 glide;
    private float alpha;
    private long lastFrame;

    @EventHandler
    private void onWorld(WorldRenderEvent event) {
        long nowNs = System.nanoTime();
        float dt = lastFrame == 0 ? 0 : Math.min((nowNs - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = nowNs;
        boolean live = render.isEnabled() && shown != null && target != null && System.currentTimeMillis() - shownAt < 1500;
        alpha += ((live ? 1 : 0) - alpha) * (1 - (float) Math.exp(-10 * dt));
        if (shown != null && live) {
            Vec3 want = Vec3.atCenterOf(shown);
            if (glide == null || alpha < 0.05f || glide.distanceTo(want) > 6) glide = want;
            else glide = glide.lerp(want, 1 - Math.exp(-18 * dt));
        }
        if (glide == null || alpha < 0.01f) return;
        int c = color.getColor() | 0xFF000000;
        double time = System.currentTimeMillis() / 1000.0;
        Vec3 top = glide.add(0, 0.52, 0);
        double breath = 1 + 0.06 * Math.sin(time * 3);
        World3D.Mesh glow = event.world.mesh(World3D.Layer.GLOW);
        Vec3 ax = new Vec3(1, 0, 0), az = new Vec3(0, 0, 1);
        JapanFx.disc(glow, top, ax, az, 0.42 * breath, Color.multiplyAlpha(c, 0.45f * alpha), Color.withAlpha(c, 0), 40);
        JapanFx.ring(glow, top, 0.4 * breath, 0.035, Color.multiplyAlpha(c, 0.95f * alpha), 48);
        double spin = time * 2.2;
        for (int i = 0; i < 3; i++) {
            double a = spin + i * Math.PI * 2 / 3;
            Vec3 dot = top.add(Math.cos(a) * 0.4 * breath, 0.005, Math.sin(a) * 0.4 * breath);
            JapanFx.disc(glow, dot, ax, az, 0.07, Color.multiplyAlpha(0xFFFFFFFF, 0.9f * alpha), Color.withAlpha(c, 0), 12);
        }
        double pulse = (time * 0.9) % 1.0;
        JapanFx.ring(glow, top, 0.15 + pulse * 0.35, 0.02, Color.multiplyAlpha(c, (float) (1 - pulse) * 0.7f * alpha), 40);

        Vec3 camera = event.world.camera();
        int white = 0xFFFFFFFF;
        for (int strand = 0; strand < 2; strand++) {
            for (int k = 0; k < 14; k++) {
                double u = ((time * 0.55 + k / 14.0) % 1.0);
                double height = u * 0.9;
                double radius = 0.38 * (1 - u * 0.85);
                double a = time * 3.2 + u * Math.PI * 4 + strand * Math.PI;
                Vec3 spark = top.add(Math.cos(a) * radius, height, Math.sin(a) * radius);
                float fade = (float) Math.sin(u * Math.PI);
                int col = Color.lerp(c, white, (float) u * 0.6f);
                JapanFx.glow(glow, camera, spark, 0.05 + 0.03 * fade, Color.multiplyAlpha(col, 0.9f * fade * alpha));
            }
        }
        Vec3 orb = top.add(0, 0.95 + 0.05 * Math.sin(time * 2.4), 0);
        double beat = 1 + 0.25 * Math.pow(Math.max(0, Math.sin(time * 4)), 4);
        JapanFx.glow(glow, camera, orb, 0.32 * beat, Color.multiplyAlpha(c, 0.35f * alpha));
        JapanFx.glow(glow, camera, orb, 0.12 * beat, Color.multiplyAlpha(Color.lerp(c, white, 0.7f), alpha));
        for (int i = 0; i < 3; i++) {
            double a = -time * 2.6 + i * Math.PI * 2 / 3;
            Vec3 moon = orb.add(Math.cos(a) * 0.2, Math.sin(a * 2) * 0.05, Math.sin(a) * 0.2);
            JapanFx.glow(glow, camera, moon, 0.045, Color.multiplyAlpha(white, 0.85f * alpha));
        }
        glow.submit();
    }
}
