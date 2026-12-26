package dev.features.misc;

import com.mojang.math.Transformation;
import dev.boot.Ruhtles;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.core.event.entity.player.StartAttackEvent;
import dev.core.event.game.KeyAction;
import dev.core.event.game.MouseButtonEvent;
import dev.core.event.render.GetFovEvent;
import dev.features.pizza.ragebot.NoRecoil;
import dev.game.rotation.RotationProcess;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.pizza.CombatEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.ChatUtil;
import dev.features.pizza.logic.CherryCombat;
import dev.features.pizza.logic.CherryModel;
import dev.features.pizza.logic.CherryPlayers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

public class CherryDebug extends Module {
    public static final String GUN_NAME = "Debug Gun";
    public static final String SSG_WEAPON = "SSG 08";
    public static final String AK_WEAPON = "AK-47";
    private static final Identifier GUN_MODEL = Identifier.withDefaultNamespace("00ec30831cf27c1d");
    private static final Identifier AK_MODEL = Identifier.withDefaultNamespace("d354e86967c7d4b7");
    private static final long AK_DELAY = 100;
    private static final long BURST_RESET = 350;
    private static final long FIRE_DELAY = 1250;
    private static final long BOLT_START = 300;
    private static final long BOLT_END = 1100;
    private static final int FIRST_ID = -1_000_000;
    private static final int LAST_ID = -1_099_999;

    private final BooleanSetting moving = add(new BooleanSetting("Moving", "The fake walks around", true));
    private final ModeSetting pattern = add(new ModeSetting("Move Pattern", "How the fake walks", "Strafe", List.of("Strafe", "Circle", "Peek")));
    private final NumberSetting speed = add(new NumberSetting("Speed", "How fast the fake walks, blocks per second", 3, 0.5, 8, 0.5));
    private final NumberSetting health = add(new NumberSetting("Health", "The health the fake starts with", 100, 1, 500, 1));
    private final BooleanSetting respawn = add(new BooleanSetting("Respawn on death", "A killed fake comes back after two seconds", true));
    private final NumberSetting mobDamage = add(new NumberSetting("Mob Damage", "Multiplier of the debug guns' damage to vanilla mobs in singleplayer (SSG 08: head 20, body 8, legs 6; AK-47: head 14, body 5, legs 4)", 1, 0, 10, 0.1));

    private static int nextId = FIRST_ID;

    private static final class Fake {
        Display.ItemDisplay root;
        Display.ItemDisplay hitboxRoot;
        Shulker hitbox;
        Display.TextDisplay name;
        Display.TextDisplay healthText;
        final List<Display.ItemDisplay> bones = new ArrayList<>();
        final List<Entity> all = new ArrayList<>();
        Vec3 anchor;
        Vec3 side;
        float yaw;
        float appliedYaw = Float.NaN;
        double hp;
        double maxHp;
        float time;
    }

    private @Nullable Fake fake;
    private @Nullable Vec3 respawnAt;
    private Vec3 respawnSide = new Vec3(1, 0, 0);
    private long respawnTime;
    private float recoil;
    private long firedAt;
    private long drawnAt;
    private boolean held;
    private boolean shotArmed;
    private int zoom;
    private long shotAt;
    private static boolean poseLogged;
    private boolean boltPlayed = true;
    private int heldKind;
    private boolean firing;
    private int burst;

    public CherryDebug() {
        super("CherryDebug", "A fake CherryPizza player and a debug gun for testing offline", Category.MISC);
    }

    private static @Nullable CherryDebug instance() {
        return Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(CherryDebug.class);
    }

    public static boolean owns(Entity entity) {
        int id = entity.getId();
        return id <= FIRST_ID && id >= LAST_ID;
    }

    public static boolean gunHeld() {
        return kind() != 0;
    }

    private static int kind() {
        CherryDebug debug = instance();
        if (debug == null || !debug.isEnabled()) return 0;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return 0;
        ItemStack stack = player.getMainHandItem();
        if (!stack.is(Items.STICK)) return 0;
        return AK_MODEL.equals(stack.get(DataComponents.ITEM_MODEL)) ? 2 : 1;
    }

    public static boolean sniperHeld() {
        return kind() == 1;
    }

    public static boolean akHeld() {
        return kind() == 2;
    }

    public static String heldWeapon() {
        return switch (kind()) {
            case 1 -> SSG_WEAPON;
            case 2 -> AK_WEAPON;
            default -> "";
        };
    }

    @Override
    protected void onDisable() {
        remove();
        respawnAt = null;
        recoil = 0;
        zoom = 0;
        held = false;
        heldKind = 0;
        firing = false;
        burst = 0;
    }

    public static boolean scoped() {
        CherryDebug debug = instance();
        return zoom() > 0;
    }

    public static int zoom() {
        CherryDebug debug = instance();
        return debug != null && sniperHeld() ? debug.zoom : 0;
    }

    public static void scopeStep() {
        CherryDebug debug = instance();
        if (debug == null || !sniperHeld()) return;
        debug.zoom = (debug.zoom + 1) % 3;
        playSound(debug.zoom == 0 ? SoundEvents.SPYGLASS_STOP_USING : SoundEvents.SPYGLASS_USE, 0.7f, debug.zoom == 2 ? 1.4f : 1.2f);
    }

    public static double spread(boolean scoped, boolean moving, boolean inAir, boolean crouched) {
        if (akHeld()) {
            double ak = 0.6 + (moving ? 3.0 : 0) + (inAir ? 6.0 : 0);
            if (crouched && !moving && !inAir) ak *= 0.65;
            return ak + sprayExtra();
        }
        double spread = (scoped ? (zoom() == 2 ? 0.1 : 0.15) : 1.5) + (moving ? 2.0 : 0) + (inAir ? 4.0 : 0);
        if (crouched && !moving && !inAir) spread *= 0.65;
        return spread;
    }

    private static double sprayExtra() {
        CherryDebug debug = instance();
        if (debug == null || System.currentTimeMillis() - debug.shotAt > BURST_RESET) return 0;
        return Math.min(debug.burst, 12) * 0.12;
    }

    public static void scopeOut() {
        CherryDebug debug = instance();
        if (debug == null || debug.zoom == 0) return;
        debug.zoom = 0;
        playSound(SoundEvents.SPYGLASS_STOP_USING, 0.7f, 1.2f);
    }

    public static void scopeIn() {
        CherryDebug debug = instance();
        if (debug == null || debug.zoom > 0 || !sniperHeld()) return;
        debug.zoom = 1;
        playSound(SoundEvents.SPYGLASS_USE, 0.7f, 1.2f);
    }

    public static void commandSpawn() {
        CherryDebug debug = enabledInstance();
        if (debug == null) return;
        LocalPlayer player = Minecraft.getInstance().player;
        Vec3 look = Vec3.directionFromRotation(0, player.getYRot());
        Vec3 at = player.position().add(look.scale(6));
        debug.remove();
        debug.spawn(at, new Vec3(-look.z, 0, look.x));
        ChatUtil.success("CherryDebug: fake spawned 6 blocks in front of you");
        if (!CherryPlayers.active()) ChatUtil.warn("CherryDebug: switch the ClickGUI mode to CherryPizza, or the pizza modules do not see it");
    }

    public static void commandRemove() {
        CherryDebug debug = instance();
        if (debug == null) return;
        debug.respawnAt = null;
        boolean had = debug.fake != null;
        debug.remove();
        ChatUtil.info(had ? "CherryDebug: fake removed" : "CherryDebug: no fake to remove");
    }

    public static void commandGun(String which) {
        String key = which == null ? "" : which.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        boolean ak;
        if (key.isEmpty() || key.equals("ssg08") || key.equals("ssg")) ak = false;
        else if (key.equals("ak47") || key.equals("ak")) ak = true;
        else {
            ChatUtil.error("CherryDebug: unknown gun " + which + ", ssg08 or ak47");
            return;
        }
        CherryDebug debug = enabledInstance();
        if (debug == null) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        String name = ak ? AK_WEAPON : SSG_WEAPON;
        ItemStack stick = new ItemStack(Items.STICK);
        stick.set(DataComponents.CUSTOM_NAME, Component.literal(name)
            .withStyle(net.minecraft.network.chat.Style.EMPTY.withBold(true).withColor(net.minecraft.ChatFormatting.WHITE).withItalic(false)));
        stick.set(DataComponents.ITEM_MODEL, ak ? AK_MODEL : GUN_MODEL);
        var inventory = player.getInventory();
        int slot = inventory.getSelectedSlot();
        if (!inventory.getItem(slot).isEmpty()) {
            slot = -1;
            for (int i = 0; i < 9; i++) {
                if (inventory.getItem(i).isEmpty()) {
                    slot = i;
                    break;
                }
            }
        }
        if (slot < 0) {
            ChatUtil.error("CherryDebug: free a hotbar slot first");
            return;
        }
        inventory.setItem(slot, stick);
        inventory.setSelectedSlot(slot);
        if (player.getAbilities().instabuild && mc.gameMode != null) mc.gameMode.handleCreativeModeItemAdd(stick, 36 + slot);
        ChatUtil.success("CherryDebug: " + name + " in your hand, any other stick works as the SSG 08 while the module is on");
    }

    private static @Nullable CherryDebug enabledInstance() {
        CherryDebug debug = instance();
        if (debug == null || Minecraft.getInstance().player == null) return null;
        if (!debug.isEnabled()) debug.setEnabled(true);
        if (!debug.isEnabled()) {
            ChatUtil.error("CherryDebug: the module could not be turned on in this client mode");
            return null;
        }
        return debug;
    }

    private static int id() {
        int id = nextId--;
        if (nextId < LAST_ID) nextId = FIRST_ID;
        return id;
    }

    private void spawn(Vec3 at, Vec3 side) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Fake f = new Fake();
        f.anchor = at;
        f.side = side.normalize();
        f.maxHp = f.hp = health.get();

        f.root = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.LOAD);
        f.hitboxRoot = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.LOAD);
        f.hitbox = EntityTypes.SHULKER.create(level, EntitySpawnReason.LOAD);
        f.name = EntityTypes.TEXT_DISPLAY.create(level, EntitySpawnReason.LOAD);
        f.healthText = EntityTypes.TEXT_DISPLAY.create(level, EntitySpawnReason.LOAD);
        if (f.root == null || f.hitboxRoot == null || f.hitbox == null || f.name == null || f.healthText == null) return;
        place(f.root, at);
        add(level, f, f.root);
        for (CherryModel.Bone bone : CherryModel.pose()) {
            Display.ItemDisplay display = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.LOAD);
            if (display == null) continue;
            ItemStack stack = new ItemStack(Items.DIAMOND);
            stack.set(DataComponents.ITEM_MODEL, Identifier.withDefaultNamespace(bone.model()));
            display.setItemStack(stack);
            display.setItemTransform(bone.scale() >= 4 ? ItemDisplayContext.FIXED : ItemDisplayContext.NONE);
            place(display, at);
            add(level, f, display);
            display.startRiding(f.root, true, false);
            f.bones.add(display);
        }
        place(f.hitboxRoot, at);
        add(level, f, f.hitboxRoot);
        f.hitbox.setInvisible(true);
        f.hitbox.setSilent(true);
        f.hitbox.setNoAi(true);
        f.hitbox.setPos(at.x, at.y, at.z);
        add(level, f, f.hitbox);
        f.hitbox.startRiding(f.hitboxRoot, true, false);
        f.name.setText(Component.empty());
        f.name.setBillboardConstraints(Display.BillboardConstraints.CENTER);
        place(f.name, at.add(0, 2.08, 0));
        add(level, f, f.name);
        f.healthText.setBillboardConstraints(Display.BillboardConstraints.CENTER);
        f.healthText.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.65f), new Quaternionf()));
        place(f.healthText, at.add(0, 1.9, 0));
        add(level, f, f.healthText);
        fake = f;
        updateHealthText(f);
        face(f);
    }

    private static void place(Entity entity, Vec3 at) {
        entity.setPos(at.x, at.y, at.z);
        entity.xo = at.x;
        entity.yo = at.y;
        entity.zo = at.z;
    }

    private static void add(ClientLevel level, Fake f, Entity entity) {
        entity.setId(id());
        level.addEntity(entity);
        f.all.add(entity);
    }

    private void remove() {
        Fake f = fake;
        fake = null;
        if (f == null) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        for (Entity entity : f.all) level.removeEntity(entity.getId(), Entity.RemovalReason.DISCARDED);
    }

    private static void updateHealthText(Fake f) {
        int percent = (int) Math.ceil(Math.max(0, f.hp) / f.maxHp * 100);
        f.healthText.setText(Component.literal(percent + "%").withColor(0xEFEFE6));
    }

    private static void face(Fake f) {
        if (Math.abs(f.yaw - f.appliedYaw) < 2) return;
        f.appliedYaw = f.yaw;
        Quaternionf turn = new Quaternionf().rotateY((float) Math.toRadians(-f.yaw));
        List<CherryModel.Bone> pose = CherryModel.pose();
        for (int i = 0; i < f.bones.size() && i < pose.size(); i++) {
            CherryModel.Bone bone = pose.get(i);
            Vector3f translation = turn.transform(new Vector3f(bone.tx(), bone.ty(), bone.tz()));
            Quaternionf left = new Quaternionf(turn).mul(new Quaternionf(bone.qx(), bone.qy(), bone.qz(), bone.qw()));
            f.bones.get(i).setTransformation(new Transformation(translation, left, new Vector3f(bone.scale()), new Quaternionf()));
        }
    }

    @EventHandler
    private void onWorld(WorldChangeEvent event) {
        fake = null;
        respawnAt = null;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        gunTick(player);
        autoFire(mc);
        if (recoil > 0.01f && (!akHeld() || System.currentTimeMillis() - shotAt > 120)) {
            float back = recoil * 0.25f;
            recoil -= back;
            player.setXRot(player.getXRot() + back);
        }
        if (fake == null && respawnAt != null && System.currentTimeMillis() >= respawnTime) {
            Vec3 at = respawnAt;
            respawnAt = null;
            spawn(at, respawnSide);
        }
        Fake f = fake;
        if (f == null) return;
        if (f.root.isRemoved()) {
            fake = null;
            return;
        }
        Vec3 at = f.anchor;
        if (moving.isEnabled()) {
            f.time += 0.05f;
            double v = speed.get();
            switch (pattern.get()) {
                case "Circle" -> {
                    double r = 2.5;
                    double a = f.time * v / r;
                    at = f.anchor.add(Math.cos(a) * r, 0, Math.sin(a) * r);
                }
                case "Peek" -> {
                    double width = 2.5;
                    double out = width / v;
                    double cycle = out * 2 + 1.6;
                    double t = f.time % cycle;
                    double s;
                    if (t < out) s = t / out;
                    else if (t < out + 0.6) s = 1;
                    else if (t < out * 2 + 0.6) s = 1 - (t - out - 0.6) / out;
                    else s = 0;
                    at = f.anchor.add(f.side.scale(s * width));
                }
                default -> {
                    double width = 2.5;
                    at = f.anchor.add(f.side.scale(Math.sin(f.time * v / width) * width));
                }
            }
        }
        move(f, at);
        Vec3 to = player.position().subtract(at);
        f.yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        face(f);
    }

    private static void move(Fake f, Vec3 at) {
        for (Entity entity : new Entity[] { f.root, f.hitboxRoot }) {
            entity.xo = entity.getX();
            entity.yo = entity.getY();
            entity.zo = entity.getZ();
            entity.setPos(at.x, at.y, at.z);
        }
        for (Entity text : new Entity[] { f.name, f.healthText }) {
            double dy = text == f.name ? 2.08 : 1.9;
            text.xo = text.getX();
            text.yo = text.getY();
            text.zo = text.getZ();
            text.setPos(at.x, at.y + dy, at.z);
        }
    }

    private void gunTick(LocalPlayer player) {
        ItemStack stack = player.getMainHandItem();
        if (gunHeld()) {
            Identifier model = stack.get(DataComponents.ITEM_MODEL);
            if (!GUN_MODEL.equals(model) && !AK_MODEL.equals(model)) stack.set(DataComponents.ITEM_MODEL, GUN_MODEL);
        }
        int kind = kind();
        boolean now = kind != 0;
        if (now && (!held || kind != heldKind)) {
            drawnAt = System.currentTimeMillis();
            firedAt = kind == 2 ? drawnAt - AK_DELAY + 500 : Math.max(firedAt, drawnAt - FIRE_DELAY + 500);
            if (kind == 2) boltPlayed = true;
            firing = false;
            burst = 0;
            playSound(SoundEvents.ARMOR_EQUIP_IRON.value(), 0.6f, 1.4f);
        }
        held = now;
        heldKind = kind;
        if (kind != 1) zoom = 0;
        if (!now) {
            firing = false;
            return;
        }
        long since = System.currentTimeMillis() - firedAt;
        if (!boltPlayed && since >= BOLT_START + 100) {
            boltPlayed = true;
            playSound(SoundEvents.IRON_TRAPDOOR_OPEN, 0.5f, 1.6f);
        }
    }

    private static void playSound(net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        mc.level.playLocalSound(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ(), sound, SoundSource.PLAYERS, volume, pitch, false);
    }

    @EventHandler
    private void onAttack(StartAttackEvent event) {
        if (!gunHeld()) return;
        event.setCancelled(true);
        if (akHeld()) {
            firing = true;
            if (System.currentTimeMillis() - firedAt >= AK_DELAY) fire();
            return;
        }
        if (System.currentTimeMillis() - firedAt < FIRE_DELAY) return;
        fire();
    }

    private void autoFire(Minecraft mc) {
        if (!firing) return;
        if (!akHeld() || !mc.options.keyAttack.isDown() || mc.gui.screen() != null) {
            firing = false;
            return;
        }
        long now = System.currentTimeMillis();
        long prev = firedAt;
        if (now - prev < AK_DELAY - 15) return;
        fire();
        if (now - prev < AK_DELAY + 50) firedAt = prev + AK_DELAY;
    }

    private void fire() {
        long now = System.currentTimeMillis();
        boolean ak = akHeld();
        if (ak) {
            if (now - shotAt > BURST_RESET) burst = 0;
        } else {
            boltPlayed = false;
        }
        firedAt = now;
        shotAt = now;
        if (ak) {
            playSound(SoundEvents.FIREWORK_ROCKET_BLAST, 0.45f, 1.5f);
        } else {
            playSound(SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1.0f, 0.55f);
            playSound(SoundEvents.CROSSBOW_SHOOT, 0.8f, 0.6f);
        }
        shotArmed = true;
        CherryCombat.extraShot();
        shotArmed = false;
        if (ak) burst++;
    }

    @EventHandler
    private void onMouse(MouseButtonEvent event) {
        if (event.button != InputConstants.MOUSE_BUTTON_RIGHT || event.action != KeyAction.Press) return;
        if (!gunHeld() || Minecraft.getInstance().gui.screen() != null) return;
        event.setCancelled(true);
        if (sniperHeld()) scopeStep();
    }

    @EventHandler
    private void onFov(GetFovEvent event) {
        int z = zoom();
        if (z == 1) event.fov *= 0.45f;
        else if (z == 2) event.fov *= 0.2f;
    }

    public static void applyGunPose(PoseStack pose, HumanoidArm arm, float partial) {
        if (!gunHeld()) return;
        CherryDebug debug = instance();
        if (debug == null) return;
        if (!poseLogged) {
            poseLogged = true;
            org.slf4j.LoggerFactory.getLogger("ruhtles").info("CherryDebug: gun pose hook reached");
        }
        if (debug.zoom > 0) {
            pose.scale(0, 0, 0);
            return;
        }
        long now = System.currentTimeMillis();
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float draw = Math.min(1, Math.max(0, (now - debug.drawnAt) / 600f));
        float down = (1 - draw) * (1 - draw);
        pose.translate(0.15f * down * side, -0.9f * down, 0);
        pose.rotateDegrees(Axis.XP, -60 * down);
        pose.rotateDegrees(Axis.ZP, 20 * down * side);
        float t = (now % 1_000_000L) / 1000f;
        pose.translate(Math.sin(t * 1.3) * 0.015 * side, Math.sin(t * 2.6) * 0.01, 0);
        pose.rotateDegrees(Axis.ZP, (float) Math.sin(t * 1.3) * 1.2f * side);
        long since = now - debug.shotAt;
        if (akHeld()) {
            if (debug.shotAt > 0 && since >= 0 && since < 120) {
                float kick = (float) Math.pow(1 - since / 120f, 2);
                pose.translate(0, 0.015f * kick, 0.08f * kick);
                pose.rotateDegrees(Axis.XP, 4 * kick);
            }
            return;
        }
        if (debug.shotAt > 0 && since >= 0 && since < FIRE_DELAY) {
            float kick = since < 300 ? (float) Math.pow(1 - since / 300f, 2) : 0;
            pose.translate(0, 0.05f * kick, 0.25f * kick);
            pose.rotateDegrees(Axis.XP, 15 * kick);
            if (since >= BOLT_START && since < BOLT_END) {
                float b = (since - BOLT_START) / (float) (BOLT_END - BOLT_START);
                float s = (float) Math.sin(b * Math.PI);
                float pull = (float) Math.sin(b * Math.PI * 2) * 0.08f * s;
                pose.translate(0.06f * s * side, -0.15f * s, pull);
                pose.rotateDegrees(Axis.ZP, 35 * s * side);
                pose.rotateDegrees(Axis.XP, 10 * s);
            }
        }
    }

    @EventHandler
    private void onShot(CombatEvent.Shot shot) {
        if (!gunHeld()) return;
        if (!shotArmed) return;
        shotArmed = false;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        RotationProcess rotation = RotationProcess.get();
        float lookYaw = player.getYRot();
        float lookPitch = player.getXRot();
        if (rotation.isSilent()) {
            lookYaw = rotation.getServerRotation().yaw();
            lookPitch = rotation.getServerRotation().pitch();
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double spread = spread(zoom > 0, shot.moving, shot.inAir, player.isShiftKeyDown());
        float yaw = lookYaw + (float) (random.nextGaussian() * spread * 0.5);
        float pitch = lookPitch + (float) (random.nextGaussian() * spread * 0.5);
        Vec3 direction = Vec3.directionFromRotation(pitch, yaw);
        Vec3 from = shot.from;
        Vec3 end = from.add(direction.scale(256));
        HitResult block = mc.level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.MISS) end = block.getLocation();
        boolean ak = akHeld();
        if (!NoRecoil.active()) {
            if (ak) {
                float kick = 0.6f + random.nextFloat() * 0.6f;
                player.setXRot(player.getXRot() - kick);
                player.setYRot(player.getYRot() + (random.nextFloat() - 0.5f) * 0.6f);
                recoil += kick * 0.9f;
            } else {
                float kick = 2.0f + random.nextFloat() * 0.8f;
                player.setXRot(player.getXRot() - kick);
                recoil += kick * 0.8f;
            }
        }

        Fake f = fake;
        CherryPlayers.Rig rig = f == null ? null : CherryPlayers.get().rigOf(f.root);
        if (f != null && rig != null && f.hp > 0) {
            AABB box = rig.box();
            Optional<Vec3> hit = box.clip(from, end);
            if (hit.isPresent()) {
                Vec3 point = hit.get();
                CombatEvent.Zone zone = CherryCombat.zoneOf(rig, point);
                double damage = ak ? switch (zone) {
                    case HEAD -> 111;
                    case BODY -> 27;
                    case LEGS -> 20;
                } : switch (zone) {
                    case HEAD -> 111;
                    case BODY -> 36;
                    case LEGS -> 27;
                };
                CherryCombat.debugHit(shot, rig, point);
                f.hp -= damage;
                updateHealthText(f);
                String where = zone.name().toLowerCase(Locale.ROOT);
                if (f.hp <= 0) {
                    ChatUtil.success(String.format(Locale.ROOT, "CherryDebug: %s, %.0f damage, killed", where, damage));
                    CherryCombat.debugKill(shot.weapon);
                    kill(f);
                } else {
                    ChatUtil.info(String.format(Locale.ROOT, "CherryDebug: %s, %.0f damage, %.0f hp left", where, damage, f.hp));
                }
                return;
            }
        }
        Vec3 mobPoint = hitMob(player, from, end, ak);
        CherryCombat.debugMiss(shot, mobPoint != null ? mobPoint : end);
        if (mobPoint == null) ChatUtil.warn("CherryDebug: miss");
    }

    private @Nullable Vec3 hitMob(LocalPlayer player, Vec3 from, Vec3 end, boolean ak) {
        Minecraft mc = Minecraft.getInstance();
        var server = mc.getSingleplayerServer();
        if (server == null || mc.level == null) return null;
        LivingEntity best = null;
        Vec3 bestPoint = null;
        double bestDist = Double.MAX_VALUE;
        AABB area = new AABB(from, end).inflate(1);
        for (Entity entity : mc.level.getEntities(player, area, e -> e instanceof LivingEntity l && l.isAlive() && !owns(e))) {
            Optional<Vec3> clip = entity.getBoundingBox().inflate(entity.getPickRadius()).clip(from, end);
            if (clip.isEmpty()) continue;
            double d = from.distanceToSqr(clip.get());
            if (d < bestDist) {
                bestDist = d;
                best = (LivingEntity) entity;
                bestPoint = clip.get();
            }
        }
        if (best == null) return null;
        AABB box = best.getBoundingBox();
        double rel = (bestPoint.y - box.minY) / Math.max(1e-3, box.getYsize());
        String zone = rel >= 0.8 ? "head" : rel >= 0.45 ? "body" : "legs";
        float base = ak ? (zone.equals("head") ? 14 : zone.equals("body") ? 5 : 4) : (zone.equals("head") ? 20 : zone.equals("body") ? 8 : 6);
        float damage = (float) (base * mobDamage.get());
        java.util.UUID target = best.getUUID();
        java.util.UUID shooter = player.getUUID();
        var dimension = mc.level.dimension();
        String name = best.getName().getString();
        server.execute(() -> {
            var level = server.getLevel(dimension);
            var serverPlayer = server.getPlayerList().getPlayer(shooter);
            if (level == null || serverPlayer == null) return;
            if (!(level.getEntity(target) instanceof LivingEntity living) || !living.isAlive()) return;
            living.setInvulnerableTime(0);
            boolean hurt = living.hurtServer(level, level.damageSources().playerAttack(serverPlayer), damage);
            float left = living.getHealth();
            boolean dead = !living.isAlive() || left <= 0;
            mc.execute(() -> {
                if (!hurt) ChatUtil.warn(String.format(Locale.ROOT, "CherryDebug: %s %s, no damage taken", name, zone));
                else if (dead) ChatUtil.success(String.format(Locale.ROOT, "CherryDebug: %s %s, %.1f damage, killed", name, zone, damage));
                else ChatUtil.info(String.format(Locale.ROOT, "CherryDebug: %s %s, %.1f damage, %.1f hp left", name, zone, damage, left));
            });
        });
        return bestPoint;
    }

    private void kill(Fake f) {
        Vec3 anchor = f.anchor;
        Vec3 side = f.side;
        remove();
        if (respawn.isEnabled()) {
            respawnAt = anchor;
            respawnSide = side;
            respawnTime = System.currentTimeMillis() + 2000;
        }
    }
}
