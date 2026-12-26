package dev.features.combat.aura;
import dev.features.combat.FriendsModule;
import dev.core.event.entity.player.StartAttackEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.rotation.MoveFix;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationDriver;
import dev.game.rotation.RotationProcess;
import dev.game.rotation.RotationRequest;
import dev.game.rotation.RotationUtil;
import dev.game.rotation.modes.AimStep;
import dev.game.rotation.modes.AimContext;
import dev.game.rotation.modes.StepDriver;
import dev.game.rotation.modes.ModeRotations;
import dev.features.combat.aura.AttackLogic;
import dev.features.combat.aura.CritHelper;
import dev.game.entity.EntityUtil;
import dev.features.combat.aura.SentRotation;
import dev.features.combat.aura.SprintControl;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Mth;

import java.util.List;

public class AttackAura extends Module {

    private static final int ROTATION_PRIORITY = 100;
    private static final int BEFORE_ROTATION_UPDATE = dev.core.event.bus.EventPriority.HIGHEST + 1;

    private final NumberSetting range = add(new NumberSetting("Range", "Distance at which it hits", 3.0, 2.5, 6.0, 0.1));
    private final NumberSetting aimRange = add(new NumberSetting("Aim Range",
            "Extra distance in front of the hit range where it already turns to the target, so it is aimed by the time the target steps in",
            1.0, 0.0, 4.0, 0.1));
    private final ModeSetting timing = add(new ModeSetting("Timing",
            "Cooldown: waits for the weapon charge and the crit moment. 1.8: for old PvP servers without an attack cooldown, clicks at a random CPS between Min CPS and Max CPS, crits ignored",
            "Cooldown", List.of("Cooldown", LEGACY)));
    private final NumberSetting minCps = add(new NumberSetting("Min CPS", "The lowest clicks per second in 1.8 timing", 9, 1, 20, 1)
            .visibleWhen(() -> this.timing.is(LEGACY))
            .onChange(v -> { if (this.maxCps != null && this.maxCps.get() < v) this.maxCps.set(v); }));
    private final NumberSetting maxCps = add(new NumberSetting("Max CPS", "The highest clicks per second in 1.8 timing", 13, 1, 20, 1)
            .visibleWhen(() -> this.timing.is(LEGACY))
            .onChange(v -> { if (this.minCps.get() > v) this.minCps.set(v); }));
    private static final String LEGACY = "1.8";
    private long nextClickMs;
    private final MultiModeSetting targets = add(new MultiModeSetting("Targets", "What it attacks", List.of("Players", "Naked", "Mobs", "Animals"), "Players", "Naked", "Mobs"));
    private final ModeSetting rotationMode = add(new ModeSetting("Rotation", "Snap: between hits the look is far off the hitbox (pushed out from where your camera looks), right before the crit hit it flicks back onto the hitbox and away again after. Shard: a hand model fitted to recorded hand PvP, it follows the target a little late and corrects in short separate strokes with rests between them, loose on pitch, and hurries onto the hitbox only when a hit is due. SpookyTime: the SpookyTime aim of the deluxe client, a turn speed with inertia that fades out once the look is on the hitbox. FunTime: out of the hitbox to the side your camera looks from (also with Silent), a dynamic exit of about 90 degrees, out of reach and between hits; a few ticks before the hit it strokes into the hitbox and jitters on it right up to the (crit) hit. Matrix, ReallyWorld: the aims for those servers. Custom: the curve from the rotation editor on the settings page",
            "Snap", rotationModes()));

    private static List<String> rotationModes() {
        List<String> modes = new java.util.ArrayList<>(List.of("Snap", SHARD, SPOOKY, FUNTIME, NEURAL));
        modes.addAll(ModeRotations.MODES);
        modes.add(CUSTOM);
        return modes;
    }

    private static final String SHARD = "Shard";
    private static final String SPOOKY = "SpookyTime";
    private static final String CUSTOM = "Custom";
    private static final String FUNTIME = "FunTime";
    private static final String NEURAL = "Neural";
    private final dev.game.rotation.HumanHandDriver handDriver = new dev.game.rotation.HumanHandDriver();
    private final dev.game.rotation.FunTimeDriver funTimeDriver = new dev.game.rotation.FunTimeDriver();
    private int funTimeLead = 3;
    private final dev.game.rotation.CustomRotationDriver customDriver = new dev.game.rotation.CustomRotationDriver();
    private final dev.game.rotation.SpookyTimeDriver spookyDriver = new dev.game.rotation.SpookyTimeDriver();

    private final ModeRotations modeRotations = new ModeRotations();
    private int auraTick;
    private long lastAttackMs;
    private final dev.game.rotation.SemiSnapDriver snapDriver = new dev.game.rotation.SemiSnapDriver();
    private int snapLead = 3;
    private final ModeSetting humanHand = add(new ModeSetting("Hand",
            "Mine: moves like your recorded hand and flicks onto the hitbox only right before a hit. Fast: next to the target the look is pulled back onto the hitbox at once and stays there, AI anticheats flag it",
            "Mine", List.of("Mine", "Fast")).visibleWhen(() -> this.rotationMode.is(SHARD)));
    private final BooleanSetting silent = add(new BooleanSetting("Silent", "Turns only for the server, your camera stays free", true));
    private final ModeSetting moveFix = add(new ModeSetting("Move Fix",
            "Free (свободная): keys walk where the camera looks. Targeted (таргетированная): forward walks at the target, the sides circle it. Focused (сфокусированная): keys walk where the aim looks",
            "Free", List.of("Free", "Targeted", "Focused")).visibleWhen(silent::isEnabled));
    private final BooleanSetting smartCrits = add(new BooleanSetting("Smart Crits",
            "Hits are crits only. On: also a normal hit whenever the jump key is not held, on the ground too. A normal hit always goes where a crit is impossible (water, ladder, cobweb, flying)", false)
            .visibleWhen(() -> !legacy()));
    private final ModeSetting sprintMode = add(new ModeSetting("Sprint Reset",
            "How the sprint stops for a crit. W-Tap: forward is let go on the ticks right before a hit in the air, vanilla stops the sprint. Legit: forward and strafe are let go on those ticks. Silent: nothing is let go, the run goes on through the hit. Packet: the same, and the server is told the sprint stopped just for the hit. With Grim on, Silent and Packet work as W-Tap",
            "Packet", List.of("W-Tap", "Legit", "Silent", "Packet")).visibleWhen(() -> !legacy()));
    private final MultiModeSetting dontHitIf = add(new MultiModeSetting("Don't Hit If",
            "Holds the hits (the aim goes on) while you eat or use an item, or while a screen is open. With Grim on, a used item always holds them",
            List.of("Eating", "Screen Open")));
    private final BooleanSetting breakShield = add(new BooleanSetting("Break Shield", "Swaps to an axe from the hotbar for the hit when the target holds up a shield, back next tick", true)
            .visibleWhen(() -> !legacy()));
    private final BooleanSetting unpressShield = add(new BooleanSetting("Unpress Shield", "Lets go of your own raised shield before the hit and raises it again 50 ms after", true)
            .visibleWhen(() -> !legacy()));
    private final AttackLogic attacker = new AttackLogic();
    private Entity shieldTarget;
    private final BooleanSetting doubleHit = add(new BooleanSetting("Double Hit", "Sends a second attack packet right after each hit, sprint taken off around them (MetaHvH). Grim flags it", false)
            .visibleWhen(() -> !this.grim.isEnabled()));
    private final BooleanSetting throughWalls = add(new BooleanSetting("Through Walls", "Also hits targets behind blocks", false));
    private final BooleanSetting grim = add(new BooleanSetting("Grim", "Keeps every hit inside what Grim allows: the hit range never goes past your real reach (3 blocks in survival, from the eyes to the box). The look, the swing and the packet order already match vanilla", true));

    private Entity target;

    public Entity getTarget() {
        return isEnabled() ? target : null;
    }

    public long msSinceAttack() {
        return lastAttackMs == 0 ? Long.MAX_VALUE : System.currentTimeMillis() - lastAttackMs;
    }

    public String recorderState() {
        return rotationMode.get() + ",,,,";
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @EventHandler
    private void onGameLeft(dev.core.event.game.GameLeftEvent event) {
        reset();
    }

    private void reset() {
        target = null;
        shieldTarget = null;
        neuralTarget = null;
        dev.features.combat.aura.neural.NeuralRotation.activeTarget = null;
        leaveSnap();
        spookyDriver.reset();
        modeRotations.resetAll();
        attacker.disable();
        SprintControl.clear();
        sprintWaitTicks = 0;
        nextClickMs = 0;
        lastAttackMs = 0;
    }

    private void leaveSnap() {
        if (!snappedIn) return;
        snappedIn = false;
        snapDriver.flip(false);
    }

    public AttackAura() {
        super("AttackAura", "Automatically aims at and attacks nearby entities", Category.COMBAT);
        dev.tools.AimRecorder.setStateSource(this::recorderState);
    }

    @Override
    protected void onDisable() {
        if (!ModeRotations.isMode(rotationMode.get())) RotationProcess.get().stopRotation(ROTATION_PRIORITY);
        reset();
    }

    @EventHandler(priority = BEFORE_ROTATION_UPDATE)
    private void onAim(dev.core.event.entity.player.PlayerTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        auraTick++;
        Entity previous = target;
        target = mc.player == null || mc.level == null ? null : selectTarget(mc);
        if (target != previous) leaveSnap();
        dev.features.combat.aura.neural.NeuralRotation.activeTarget =
                rotationMode.is(NEURAL) && target instanceof LivingEntity l ? l : null;
        if (target != neuralTarget) {
            neuralTarget = target;
            dev.features.combat.aura.neural.NeuralFeatures.resetTarget();
        }
        if (target == null) return;

        if (ModeRotations.isMode(rotationMode.get()) && target instanceof LivingEntity living) {
            AimStep step = modeRotations.update(rotationMode.get(), living, modeContext);
            if (step != null) aimMode(mc.player, step);
        } else if (rotationMode.is(SHARD)) {
            aimHumanHand(mc.player);
        } else if (rotationMode.is(SPOOKY)) {
            aimSpooky(mc.player);
        } else if (rotationMode.is(FUNTIME)) {
            aimFunTime(mc.player);
        } else if (rotationMode.is(NEURAL)) {
            aimNeural(mc.player);
        } else if (rotationMode.is(CUSTOM)) {
            aimCustom(mc.player);
        } else if (!ModeRotations.isMode(rotationMode.get())) {
            boolean snapIn = snapWanted(mc.player);
            if (snapIn != snappedIn) {
                snappedIn = snapIn;
                snapDriver.flip(snapIn);
                if (!snapIn) rollAway();
            }
            Rotation onTarget = leadRotation(mc.player);
            aim(mc.player, snapIn ? onTarget : awayRotation(mc.player, onTarget));
        }
    }

    @EventHandler(priority = dev.core.event.bus.EventPriority.LOWEST)
    private void onPlayerTick(dev.core.event.entity.player.PlayerTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        boolean changed = target != shieldTarget;
        shieldTarget = target;
        attacker.tickShield(changed, target != null && target.isAlive());
        if (!holdHits(mc)) attackTick(mc, mc.player);
    }

    private void attackTick(Minecraft mc, LocalPlayer player) {
        if (!(target instanceof LivingEntity living) || !player.isAlive() || player.isSpectator() || player.isSleeping()) return;
        if (legacy()) {
            legacyTick(mc, player, living);
            return;
        }

        Rotation rotation = sentRotation(player);
        float range = (float) hitRange();
        boolean smart = smartCrits.isEnabled();
        boolean snapReady = ModeRotations.isMode(rotationMode.get()) || rotationMode.is(SHARD) && humanChargeReady(mc.player) || rotationMode.is(SPOOKY) || rotationMode.is(FUNTIME) || rotationMode.is(NEURAL) || rotationMode.is(CUSTOM) || snappedIn && snapDriver.settledOnTarget();
        boolean sprintAround = (sprintMode.is("Packet") || sprintMode.is("Silent")) && !grim.isEnabled();
        boolean sprintBlocksCrit = !sprintAround && !player.onGround() && AttackLogic.serverSeesSprint()
                && !AttackLogic.hasMovementRestrictions() && sprintWaitTicks < 3;
        boolean ready = snapReady && !sprintBlocksCrit;
        boolean hit = attacker.attackEntity(living, range, rotation, walls(), smart,
                () -> ready && lookOnHitbox(player, living, rotation, range),
                unpressShield.isEnabled(), breakShield.isEnabled(), sprintAround, () -> {
                    dev.features.movement.AirStuck.beforeHit();
                    attack(mc, player);
                });
        if (dev.tools.DevBridge.debug) {
            CritHelper crits = CritHelper.get();
            dev.mixin.entity.LocalPlayerAccessor sent = (dev.mixin.entity.LocalPlayerAccessor) player;
            org.slf4j.LoggerFactory.getLogger("ruhtles/aura").info(
                    "AURA t={} hit={} cd={} str={} dist={} ray={} ready={} crit={} ground={} fall={} vy={} airNext={} sprint={} sentGround={} sentSprint={} restricted={}",
                    auraTick, hit, attacker.msCooldownReached(0), String.format("%.2f", player.getAttackStrengthScale(0.5f)),
                    String.format("%.2f", dev.game.rotation.modes.AimTrace.getStrictDistance(living)),
                    AttackLogic.anyEntityOnRay(living, range, rotation, walls()), snapReady,
                    AttackLogic.isPlayerInCriticalState(), player.onGround(), String.format("%.3f", player.fallDistance),
                    String.format("%.3f", player.getDeltaMovement().y), crits.airborneNextTick(player), player.isSprinting(),
                    sent.getLastOnGround(), sent.getWasSprinting(), AttackLogic.hasMovementRestrictions());
        }
        if (hit || player.onGround() || !AttackLogic.serverSeesSprint()) sprintWaitTicks = 0;
        else if (sprintBlocksCrit && attacker.msCooldownReached(0) && AttackLogic.isPlayerInCriticalState()) sprintWaitTicks++;
        if (hit) {
            lastAttackMs = System.currentTimeMillis();
            swungAtTick = auraTick;
            snapLead = 3 + java.util.concurrent.ThreadLocalRandom.current().nextInt(0, 2);
            funTimeLead = 3 + java.util.concurrent.ThreadLocalRandom.current().nextInt(0, 2);
            rollHumanHitDelay();
        }

        if (!hit && !sprintAround && !AttackLogic.hasMovementRestrictions()
                && attacker.resetSprintTick(living, range, rotation, smart)) {
            SprintControl.request(sprintMode.is("Legit") ? SprintControl.Mode.MOVE_ZERO : SprintControl.Mode.W_TAP);
        }
    }

    private boolean legacy() {
        return timing.is(LEGACY);
    }

    private void legacyTick(Minecraft mc, LocalPlayer player, LivingEntity living) {
        Rotation rotation = currentRotation(player);
        float range = (float) hitRange();
        long now = System.currentTimeMillis();
        if (now < nextClickMs || !canAct(mc)) return;
        if (dev.game.rotation.modes.AimTrace.getStrictDistance(living) >= range) return;
        if (!AttackLogic.anyEntityOnRay(living, range, rotation, walls())) return;
        dev.features.movement.AirStuck.beforeHit();
        attack(mc, player);
        lastAttackMs = now;
        swungAtTick = auraTick;
        nextClickMs = Math.max(nextClickMs, now - 50) + rollClickInterval();
    }

    private long rollClickInterval() {
        java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
        double lo = Math.min(minCps.get(), maxCps.get()), hi = Math.max(minCps.get(), maxCps.get());
        double cps = lo + r.nextDouble() * (hi - lo) + r.nextGaussian() * 0.6;
        cps = Math.clamp(cps, Math.max(1, lo - 1), Math.min(20, hi + 1));
        long interval = Math.round(1000 / cps);
        if (r.nextFloat() < 0.04f) interval += 80 + r.nextInt(140);
        return interval;
    }

    private int sprintWaitTicks;

    private static final double HITBOX_MARGIN = 0.03;

    private static Rotation sentRotation(LocalPlayer player) {
        RotationProcess process = RotationProcess.get();
        return process.isSilent() ? process.getServerRotation() : Rotation.fromPlayer(player);
    }

    private boolean lookOnHitbox(LocalPlayer player, LivingEntity living, Rotation sent, float range) {
        if (!rayOnHitbox(player, living, sent, range)) return false;
        return silent.isEnabled() || rayOnHitbox(player, living, Rotation.fromPlayer(player), range);
    }

    private boolean rayOnHitbox(LocalPlayer player, LivingEntity living, Rotation rotation, float range) {
        Vec3 eyes = player.getEyePosition();
        AABB full = living.getBoundingBox();
        if (full.contains(eyes)) return true;
        AABB box = full.deflate(HITBOX_MARGIN);
        Vec3 look = dev.game.rotation.modes.AimTrace.getVectorForRotation(rotation.pitch(), rotation.yaw());
        java.util.Optional<Vec3> entry = box.clip(eyes, eyes.add(look.scale(range)));
        if (entry.isEmpty() || eyes.distanceTo(entry.get()) > range) return false;
        if (walls()) return true;
        HitResult block = player.level().clip(new net.minecraft.world.level.ClipContext(eyes, entry.get(),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
        return block.getType() == HitResult.Type.MISS;
    }

    private static Rotation currentRotation(LocalPlayer player) {
        RotationProcess process = RotationProcess.get();
        return process.isSilent() ? process.getServerRotation() : Rotation.fromPlayer(player);
    }

    private boolean snapWanted(LocalPlayer player) {
        if (EntityUtil.distanceToBox(nextEyes(player), nextBox(target)) > hitRange() + aimRange.get()) return false;
        if (legacy()) return true;
        if (!attacker.msCooldownReached(-50L * snapLead)) return false;
        if (AttackLogic.hasMovementRestrictions()) return true;
        if (AttackLogic.lowCeiling(player)) return !player.onGround() || Minecraft.getInstance().options.keyJump.isDown();
        if (!player.onGround()) return player.getDeltaMovement().y < 0.08 * snapLead;
        return smartCrits.isEnabled() && !Minecraft.getInstance().options.keyJump.isDown();
    }

    private boolean snappedIn;
    private float awayDistance = 60;
    private float awaySideYaw = 1;
    private float awaySidePitch = 0.3f;
    private float awayClock;

    private void rollAway() {
        java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
        awayDistance = 38 + r.nextFloat() * 52;
        awaySideYaw = r.nextBoolean() ? 1 : -1;
        awaySidePitch = (r.nextFloat() - 0.4f) * 0.8f;
        awayClock = r.nextFloat() * 100;
    }

    private Rotation awayRotation(LocalPlayer player, Rotation onTarget) {
        Rotation camera = Rotation.fromPlayer(player);
        float dYaw = onTarget.deltaYaw(camera);
        float dPitch = camera.pitch() - onTarget.pitch();
        float length = (float) Math.hypot(dYaw, dPitch);
        awayClock += 0.05f;
        float driftYaw = (float) (Math.sin(awayClock * 1.7) * 5 + Math.sin(awayClock * 4.3 + 1.3) * 2);
        float driftPitch = (float) (Math.cos(awayClock * 2.1) * 3 + Math.sin(awayClock * 5.1 + 0.4) * 1.2);
        if (length >= awayDistance) return new Rotation(camera.yaw() + driftYaw * 0.3f, net.minecraft.util.Mth.clamp(camera.pitch() + driftPitch * 0.3f, -90, 90));
        float dirYaw = length > 2 ? dYaw / length : awaySideYaw;
        float dirPitch = length > 2 ? dPitch / length : awaySidePitch;
        float yaw = onTarget.yaw() + dirYaw * awayDistance + driftYaw;
        float pitch = net.minecraft.util.Mth.clamp(onTarget.pitch() + dirPitch * awayDistance * 0.45f + driftPitch, -70, 70);
        return new Rotation(yaw, pitch);
    }

    private static boolean canAct(Minecraft mc) {
        LocalPlayer player = mc.player;
        return player.isAlive()
                && !player.isSpectator()
                && !player.isSleeping()
                && !player.isHandsBusy();
    }

    @EventHandler
    private void onStartAttack(StartAttackEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (target == null || mc.player == null || holdHits(mc) || !inHitRange(mc.player, target)) return;
        if (event.hitResult == null || event.hitResult.getType() != HitResult.Type.BLOCK) event.setCancelled(true);
    }

    private void attack(Minecraft mc, LocalPlayer player) {
        ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        SwingAnimation animation = held.getAttackAnimation();

        PiercingWeapon piercing = held.get(DataComponents.PIERCING_WEAPON);
        if (piercing != null) {
            mc.gameMode.piercingAttack(animation, piercing);
            return;
        }

        boolean sprint = AttackLogic.serverSeesSprint() && (doubleHits() || packetSprintReset(player));
        if (sprint) player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(player,
            net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
        mc.gameMode.attack(player, target);
        if (doubleHits()) player.connection.send(new net.minecraft.network.protocol.game.ServerboundAttackPacket(target.getId()));
        player.swing(InteractionHand.MAIN_HAND, animation, false);
        player.connection.send(ServerboundPunchPacket.INSTANCE);
        if (sprint) player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(player,
            net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.START_SPRINTING));
    }

    private Vec3 aimPoint(Vec3 eyes, AABB box) {
        Vec3 usual = RotationUtil.aimPoint(eyes, box);
        if (rayEntry(eyes, usual, box) <= hitRange() - 0.08) return usual;
        return RotationUtil.closestPoint(eyes, box.deflate(0.08, 0.07, 0.08));
    }

    private static double rayEntry(Vec3 eyes, Vec3 point, AABB box) {
        AABB inner = box.deflate(0.05, 0.04, 0.05);
        if (inner.contains(eyes)) return 0;
        Vec3 far = eyes.add(point.subtract(eyes).normalize().scale(16));
        return inner.clip(eyes, far).map(eyes::distanceTo).orElse(Double.MAX_VALUE);
    }

    private static Vec3 nextEyes(LocalPlayer player) {
        return player.getEyePosition().add(player.getDeltaMovement());
    }

    private static AABB nextBox(Entity entity) {
        Vec3 motion = entity.position().subtract(entity.xo, entity.yo, entity.zo);
        if (motion.lengthSqr() > 4) motion = Vec3.ZERO;
        return entity.getBoundingBox().move(motion);
    }

    private Rotation leadRotation(LocalPlayer player) {
        Vec3 eyes = player.getEyePosition();
        return RotationUtil.toLocation(eyes, aimPoint(eyes, target.getBoundingBox()));
    }

    private void aimMode(LocalPlayer player, AimStep step) {
        int stamp = auraTick;
        baseRequest(player, step.rotation())
                .gcd(false)
                .speed(step.yawSpeed(), step.pitchSpeed())
                .driver(StepDriver.aim(step, () -> auraTick == stamp))
                .returnDriver(StepDriver.back(step))
                .timeout(1)
                .returnDone(1.0f)
                .submit();
    }

    private final AimContext modeContext = new AimContext() {
        @Override
        public float attackRange() {
            return (float) hitRange();
        }

        @Override
        public float preRange() {
            return aimRange.getFloat();
        }

        @Override
        public boolean canAttack(LivingEntity entity, long cooldownMsOffset) {
            return canAttackNow(entity, cooldownMsOffset);
        }

        @Override
        public long msSinceAttack() {
            return System.currentTimeMillis() - lastAttackMs;
        }

        @Override
        public Rotation serverRotation() {
            RotationProcess process = RotationProcess.get();
            LocalPlayer player = Minecraft.getInstance().player;
            return process.isRotating() || player == null ? process.getServerRotation() : Rotation.fromPlayer(player);
        }

        @Override
        public boolean isRotating() {
            return RotationProcess.get().isRotating();
        }

        @Override
        public Rotation camera() {
            return Rotation.fromPlayer(Minecraft.getInstance().player);
        }

        @Override
        public boolean swingJustStarted() {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) return false;
            net.minecraft.world.entity.LivingEntity.SwingState swing = ((dev.mixin.entity.LivingEntitySwingAccessor) player).ruhtles$getSwingState();
            if (!swing.isSwinging()) return false;
            int ticks = ((dev.mixin.entity.SwingStateAccessor) swing).ruhtles$getTicks();
            return ticks == 1;
        }
    };

    private int swungAtTick = -1;

    private boolean canAttackNow(LivingEntity entity, long cooldownMsOffset) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || entity == null) return false;
        if (legacy()) return dev.game.rotation.modes.AimTrace.getStrictDistance(entity) < hitRange()
                && System.currentTimeMillis() + cooldownMsOffset >= nextClickMs;
        return attacker.shouldAttack(entity, false, true, true, cooldownMsOffset, (float) hitRange(),
                currentRotation(player), walls(), smartCrits.isEnabled());
    }

    private RotationRequest baseRequest(LocalPlayer player, Rotation rotation) {
        return new RotationRequest(rotation)
                .priority(ROTATION_PRIORITY)
                .silent(silent.isEnabled())
                .moveFix(!silent.isEnabled() ? MoveFix.OFF : switch (moveFix.get()) {
                    case "Targeted" -> MoveFix.TARGETED;
                    case "Focused" -> MoveFix.FOCUSED;
                    default -> MoveFix.FREE;
                })
                .moveYaw(RotationUtil.toLocation(player.getEyePosition(), target.getBoundingBox().getCenter()).yaw());
    }

    private void aim(LocalPlayer player, Rotation rotation) {
        RotationRequest request = new RotationRequest(rotation)
                .priority(ROTATION_PRIORITY)
                .silent(silent.isEnabled())
                .moveFix(!silent.isEnabled() ? MoveFix.OFF : switch (moveFix.get()) {
                    case "Targeted" -> MoveFix.TARGETED;
                    case "Focused" -> MoveFix.FOCUSED;
                    default -> MoveFix.FREE;
                })
                .moveYaw(RotationUtil.toLocation(player.getEyePosition(), target.getBoundingBox().getCenter()).yaw())
                .speed(180, 180).driver(snapDriver).returnDriver(snapDriver).timeout(1);

        request.submit();
    }

    private static final double CLOSEST_AIM_DISTANCE = 0.35;
    private static final double HAND_REACH_MARGIN = 0.5;
    private static final double SEEN_BOX_DEPTH = 0.6;
    private static final double SEEN_BOX_WIDTH = 0.83;

    private void aimHumanHand(LocalPlayer player) {
        if (!(target instanceof LivingEntity living)) return;
        Vec3 eyes = player.getEyePosition();
        AABB box = living.getBoundingBox();
        if (EntityUtil.distanceToBox(eyes, box) > hitRange() + HAND_REACH_MARGIN) return;
        Vec3 centre = box.getCenter();
        boolean fast = humanHand.is("Fast");
        double away = fast ? Math.max(CLOSEST_AIM_DISTANCE, Math.hypot(centre.x - eyes.x, centre.z - eyes.z))
                : EntityUtil.distanceToBox(eyes, box) + SEEN_BOX_DEPTH;
        double seenWidth = fast ? box.getXsize() * 0.5 : box.getXsize() * SEEN_BOX_WIDTH;
        float halfYaw = (float) Math.toDegrees(Math.atan2(seenWidth, away));
        float halfPitch = (float) Math.toDegrees(Math.atan2(box.getYsize() * 0.5, away));
        boolean engaged = fast || snapWanted(player) || hitNow(player, living);
        boolean lookOnBox = rayOnHitbox(player, living, currentRotation(player), (float) hitRange());
        Rotation onCentre = RotationUtil.toLocation(eyes, centre);
        Rotation fromLastTick = RotationUtil.toLocation(new Vec3(player.xo, player.yo + player.getEyeHeight(), player.zo), centre);
        handDriver.aimAt(halfYaw, halfPitch, engaged, lookOnBox, fromLastTick.deltaYaw(onCentre), fromLastTick.deltaPitch(onCentre));
        baseRequest(player, onCentre)
                .speed(180, 180)
                .gcd(false)
                .driver(handDriver)
                .returnDriver(handDriver)
                .timeout(3)
                .returnDone(1.0f)
                .submit();
    }

    private void aimFunTime(LocalPlayer player) {
        if (!(target instanceof LivingEntity living)) return;
        int savedLead = snapLead;
        snapLead = funTimeLead;
        boolean hitNear = snapWanted(player);
        snapLead = savedLead;
        boolean inRange = dev.game.rotation.modes.AimTrace.getStrictDistance(living) < hitRange();
        boolean hitNow = hitNow(player, living);
        funTimeDriver.setup(living, inRange, hitNear || hitNow, (float) hitRange());

        Vec3 eyes = player.getEyePosition();
        baseRequest(player, RotationUtil.toLocation(eyes, living.getBoundingBox().getCenter()))
                .speed(180, 180)
                .gcd(false)
                .driver(funTimeDriver)
                .returnDriver(funTimeDriver)
                .timeout(3)
                .returnDone(1.0f)
                .submit();
    }

    private Entity neuralTarget;
    private final RotationDriver neuralReturn = ctx -> {
        Rotation step = dev.features.combat.aura.neural.NeuralRotation.wantsReturn()
                ? dev.features.combat.aura.neural.NeuralRotation.returnStep() : null;
        if (step == null) return RotationDriver.dynamicReturn(0.35f).next(ctx);
        if (ctx.current().distanceTo(ctx.target()) < dev.features.combat.aura.neural.NeuralRotation.returnDoneDelta()) {
            dev.features.combat.aura.neural.NeuralRotation.finishReturn();
        }
        return step;
    };

    private void aimNeural(LocalPlayer player) {
        if (!(target instanceof LivingEntity living)) return;
        dev.features.combat.aura.neural.NeuralRotation.rawMode = false;
        dev.features.combat.aura.neural.HumanPolicy.accuracy = 1.0F;
        boolean ok = dev.features.combat.aura.neural.NeuralRotation.update(living, 1.0F);
        Rotation goal = ok ? dev.features.combat.aura.neural.NeuralRotation.output() : null;
        Vec3 eyes = player.getEyePosition();
        double reach = hitRange() + aimRange.get();
        if (goal == null) {
            java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
            Rotation mid = RotationUtil.toLocation(eyes, living.getBoundingBox().getCenter());
            baseRequest(player, new Rotation(mid.yaw() + (float) r.nextGaussian() * 0.5f, mid.pitch() + (float) r.nextGaussian() * 0.5f))
                    .speed(60, 60)
                    .driver(ctx -> pitchAssist(player, ctx.current(), RotationDriver.STEP.next(ctx).applyGcd(ctx.current()), living, reach, 1))
                    .gcd(false)
                    .returnDriver(neuralReturn)
                    .timeout(3)
                    .returnDone(1.5f)
                    .submit();
            return;
        }
        final Rotation step = goal;
        baseRequest(player, step)
                .speed(180, 180)
                .gcd(false)
                .driver(ctx -> {
                    Rotation next = pitchAssist(player, ctx.current(), step, living, reach, 1);
                    if (next.pitch() != step.pitch()) dev.features.combat.aura.neural.NeuralRotation.syncPitch(next.pitch());
                    return next;
                })
                .returnDriver(neuralReturn)
                .timeout(3)
                .returnDone(1.5f)
                .submit();
    }

    private Rotation pitchAssist(LocalPlayer player, Rotation current, Rotation next, LivingEntity entity, double reach, int steps) {
        Vec3 eyes = player.getEyePosition();
        AABB full = entity.getBoundingBox();
        if (full.contains(eyes)) return next;
        AABB box = full.deflate(HITBOX_MARGIN);
        if (rayHits(eyes, box, next, reach)) return next;

        double yawRad = Math.toRadians(-next.yaw());
        double dx = Math.sin(yawRad), dz = Math.cos(yawRad);
        double tMinX, tMaxX, tMinZ, tMaxZ;
        if (Math.abs(dx) > 1e-7) {
            double t1 = (box.minX - eyes.x) / dx, t2 = (box.maxX - eyes.x) / dx;
            tMinX = Math.min(t1, t2);
            tMaxX = Math.max(t1, t2);
        } else {
            if (eyes.x < box.minX || eyes.x > box.maxX) return next;
            tMinX = Double.NEGATIVE_INFINITY;
            tMaxX = Double.POSITIVE_INFINITY;
        }
        if (Math.abs(dz) > 1e-7) {
            double t1 = (box.minZ - eyes.z) / dz, t2 = (box.maxZ - eyes.z) / dz;
            tMinZ = Math.min(t1, t2);
            tMaxZ = Math.max(t1, t2);
        } else {
            if (eyes.z < box.minZ || eyes.z > box.maxZ) return next;
            tMinZ = Double.NEGATIVE_INFINITY;
            tMaxZ = Double.POSITIVE_INFINITY;
        }
        double tEnter = Math.max(0.0, Math.max(tMinX, tMinZ));
        double tExit = Math.min(tMaxX, tMaxZ);
        if (tEnter > tExit || tEnter > reach) return next;
        double tA = Math.max(0.01, Math.min((tEnter + tExit) * 0.5, tEnter + 0.15));

        float top = (float) -Math.toDegrees(Math.atan2(box.maxY - 0.002 - eyes.y, tA));
        float bottom = (float) -Math.toDegrees(Math.atan2(box.minY + 0.002 - eyes.y, tA));
        double gcd = Rotation.gcdFactor();
        float want;
        if (next.pitch() < top) want = (float) Math.min(top + steps * gcd, (top + bottom) * 0.5f);
        else if (next.pitch() > bottom) want = (float) Math.max(bottom - steps * gcd, (top + bottom) * 0.5f);
        else return next;

        float pitch = gcd < 1e-6 ? want : (float) (current.pitch() + Math.round((want - current.pitch()) / gcd) * gcd);
        pitch = Mth.clamp(pitch, -90, 90);
        Rotation moved = new Rotation(next.yaw(), pitch);
        if (!rayHits(eyes, box, moved, reach) && gcd > 1e-6) {
            float nudged = Mth.clamp((float) (pitch + (next.pitch() < top ? gcd : -gcd)), -90, 90);
            Rotation again = new Rotation(next.yaw(), nudged);
            if (rayHits(eyes, box, again, reach)) moved = again;
        }
        return moved;
    }

    private static boolean rayHits(Vec3 eyes, AABB box, Rotation rotation, double reach) {
        Vec3 look = dev.game.rotation.modes.AimTrace.getVectorForRotation(rotation.pitch(), rotation.yaw());
        java.util.Optional<Vec3> entry = box.clip(eyes, eyes.add(look.scale(reach)));
        return entry.isPresent() && eyes.distanceTo(entry.get()) <= reach;
    }

    private long humanDelayMs = 60;

    private boolean humanChargeReady(LocalPlayer player) {
        return attacker.msCooldownReached(humanDelayMs);
    }

    private void rollHumanHitDelay() {
        java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
        humanDelayMs = Math.max(0L, Math.round(60 + r.nextGaussian() * 45)) + (r.nextFloat() < 0.12f ? 100 + r.nextInt(150) : 0);
    }

    private void aimSpooky(LocalPlayer player) {
        if (!(target instanceof LivingEntity living)) {
            aim(player, leadRotation(player));
            return;
        }
        Rotation goal = spookyDriver.update(living, currentRotation(player), canAttackNow(living, 0), (float) hitRange());
        baseRequest(player, goal)
                .speed(180, 180)
                .driver(spookyDriver)
                .returnDriver(spookyDriver)
                .timeout(2)
                .returnDone(1.0f)
                .submit();
    }

    private void aimCustom(LocalPlayer player) {
        baseRequest(player, leadRotation(player))
                .speed(180, 180)
                .driver(customDriver)
                .returnDriver(customDriver)
                .timeout(2)
                .returnDone(1.0f)
                .submit();
    }

    private boolean holdHits(Minecraft mc) {
        LocalPlayer player = mc.player;
        boolean shieldUp = player.getUseItem().getItem() instanceof net.minecraft.world.item.ShieldItem;
        boolean grimHold = grim.isEnabled() && (actedThisTick || shieldUp && (legacy() || !unpressShield.isEnabled()));
        boolean eating = (dontHitIf.isEnabled("Eating") || grim.isEnabled()) && player.isUsingItem() && !shieldUp;
        Screen screen = mc.gui.screen();
        boolean screenOpen = dontHitIf.isEnabled("Screen Open") && screen != null && !(screen instanceof dev.ui.clickgui.ClickGuiScreen);
        return eating || screenOpen || grimHold;
    }

    private boolean actedThisTick;

    @EventHandler
    private void onPacketSend(dev.core.event.packet.PacketEvent.Send event) {
        if (event.packet instanceof net.minecraft.network.protocol.game.ServerboundUseItemPacket
                || event.packet instanceof net.minecraft.network.protocol.game.ServerboundUseItemOnPacket
                || event.packet instanceof net.minecraft.network.protocol.game.ServerboundInteractPacket
                || event.packet instanceof net.minecraft.network.protocol.game.ServerboundPlayerActionPacket
                || event.packet instanceof net.minecraft.network.protocol.game.ServerboundPickItemFromBlockPacket
                || event.packet instanceof net.minecraft.network.protocol.game.ServerboundPickItemFromEntityPacket) actedThisTick = true;
    }

    @EventHandler
    private void onTickEnd(dev.core.event.game.TickEvent.Post event) {
        actedThisTick = false;
    }

    private Entity selectTarget(Minecraft mc) {
        LocalPlayer player = mc.player;
        boolean keep = target != null && target.level() == mc.level && isValidTarget(player, target);
        if (keep && inHitRange(player, target)) return target;

        Entity best = null;
        boolean bestHittable = false;
        double bestAngle = Double.MAX_VALUE;
        Vec3 eyes = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F).normalize();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !isValidTarget(player, living)) continue;
            boolean hittable = inHitRange(player, living);
            if (bestHittable && !hittable) continue;
            Vec3 body = living.position().add(0, living.getBbHeight() * 0.5, 0);
            Vec3 toTarget = body.subtract(eyes).normalize();
            double angle = Math.acos(net.minecraft.util.Mth.clamp(look.dot(toTarget), -1.0, 1.0));
            if (hittable && !bestHittable || angle < bestAngle) {
                bestHittable = hittable;
                bestAngle = angle;
                best = living;
            }
        }
        return keep && !bestHittable ? target : best;
    }

    private boolean isValidTarget(LocalPlayer player, Entity entity) {
        if (!(entity instanceof LivingEntity living) || entity == player) return false;
        if (EntityUtil.distanceToBox(player.getEyePosition(), entity.getBoundingBox()) > hitRange() + aimRange.get()) return false;
        if (!walls() && !player.hasLineOfSight(entity)) return false;
        if (!isValid(entity)) return false;
        if (entity instanceof net.minecraft.world.entity.player.Player p && p.getArmorValue() <= 0 && !targets.isEnabled("Naked")) return false;
        return !living.isInvulnerable() && living.isAlive();
    }

    private boolean isValid(Entity entity) {
        if (FriendsModule.isFriend(entity)) return false;
        if (entity instanceof net.minecraft.world.entity.player.Player && isTeammate(entity)) return false;
        return EntityUtil.isTargetable(entity, targets.isEnabled("Players"), targets.isEnabled("Mobs"), targets.isEnabled("Animals"));
    }

    private static boolean isTeammate(Entity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isAlliedTo(entity)) return false;
        net.minecraft.world.scores.PlayerTeam team = mc.player.getTeam();
        int online = mc.getConnection() == null ? 0 : mc.getConnection().getOnlinePlayers().size();
        return team != null && (online <= 2 || team.getPlayers().size() < online);
    }

    private static final double RANGE_MARGIN = 0;

    private double hitRange() {
        LocalPlayer player = Minecraft.getInstance().player;
        double real = range.get() - RANGE_MARGIN;
        if (!grim.isEnabled() || player == null) return real;
        return Math.min(real, player.entityInteractionRange());
    }

    private boolean walls() {
        return throughWalls.isEnabled();
    }

    private boolean packetSprintReset(LocalPlayer player) {
        return sprintMode.is("Packet") && !legacy() && !grim.isEnabled()
                && !player.onGround() && !AttackLogic.hasMovementRestrictions();
    }

    public boolean isGrimOn() {
        return grim.isEnabled();
    }

    private boolean doubleHits() {
        return doubleHit.isEnabled() && !grim.isEnabled();
    }

    private boolean inHitRange(LocalPlayer player, Entity entity) {
        return EntityUtil.distanceToBox(player.getEyePosition(), entity.getBoundingBox()) < hitRange();
    }

    private boolean hitNow(LocalPlayer player, LivingEntity living) {
        if (dev.game.rotation.modes.AimTrace.getStrictDistance(living) >= hitRange()) return false;
        if (legacy()) return System.currentTimeMillis() >= nextClickMs;
        return attacker.msCooldownReached(0) && AttackLogic.isBestMomentToHit(true, smartCrits.isEnabled());
    }

}
