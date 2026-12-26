package dev.features.combat;

import dev.features.combat.aura.AttackAura;
import com.mojang.blaze3d.platform.InputConstants;
import dev.boot.Ruhtles;
import dev.core.event.entity.EntityAddedEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.KeybindSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationProcess;
import dev.game.rotation.RotationUtil;
import dev.game.world.BlockAim;
import dev.game.world.BlockPlace;
import dev.game.combat.ExplosionDamage;
import dev.game.entity.Friends;
import dev.game.inventory.PlayerInv;
import dev.game.world.RayTraceUtil;
import dev.game.entity.TargetFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AutoCrystal extends Module {
    private static final int PRIORITY = 70;
    private static final double MAX_REACH_SQ = 12 * 12;
    private static final float FACE_PLACE_FLOOR = 1.5f;
    private static final long INHIBIT_MS = 250;

    private final ModeSetting targetLogic = add(new ModeSetting("Target", "Which player it fights", "Distance", List.of("Distance", "Health", "FOV")));
    private final NumberSetting targetRange = add(new NumberSetting("Target Range", "Targets this close", 10, 1, 15, 1));
    private final NumberSetting placeRange = add(new NumberSetting("Place Range", "Reach for placing", 5, 1, 6, 0.1));
    private final NumberSetting breakRange = add(new NumberSetting("Break Range", "Reach for breaking", 5, 1, 6, 0.1));
    private final NumberSetting wallRange = add(new NumberSetting("Wall Range", "Reach for spots and crystals you can not see", 3.5, 0, 6, 0.1));
    private final NumberSetting placeDelay = add(new NumberSetting("Place Delay", "Ticks between placements", 0, 0, 20, 1));
    private final NumberSetting breakDelay = add(new NumberSetting("Break Delay", "Ticks between breaks", 0, 0, 20, 1));
    private final NumberSetting crystalAge = add(new NumberSetting("Crystal Age", "Ticks a crystal must exist before it is broken", 0, 0, 20, 1));
    private final BooleanSetting sequential = add(new BooleanSetting("Sequential", "Break a crystal as soon as it spawns", true));
    private final BooleanSetting inhibit = add(new BooleanSetting("Inhibit", "Do not hit a crystal again before the server removes it", true));
    private final BooleanSetting oldVer = add(new BooleanSetting("1.12", "Needs two free blocks above the base, like old servers", false));
    private final NumberSetting predict = add(new NumberSetting("Predict", "Ticks the target's movement is extrapolated", 0, 0, 20, 1));

    private final NumberSetting minDamage = add(new NumberSetting("Min Damage", "Least damage to the target, health points", 6, 2, 20, 0.5));
    private final NumberSetting maxSelfDamage = add(new NumberSetting("Max Self Damage", "Most damage to you, health points", 10, 2, 20, 0.5));
    private final BooleanSetting lethalOverride = add(new BooleanSetting("Lethal Override", "Ignore the self limit when the blast kills the target and not you", true));
    private final BooleanSetting protectFriends = add(new BooleanSetting("Protect Friends", "Friends nearby count like you", true));
    private final NumberSetting facePlaceHp = add(new NumberSetting("Face Place HP", "Face place when the target has this much health or less", 5, 0, 20, 0.5));
    private final KeybindSetting facePlaceKey = add(new KeybindSetting("Face Place Key", "Face place while held", InputConstants.KEY_LSHIFT));
    private final BooleanSetting armorBreaker = add(new BooleanSetting("Armor Breaker", "Face place when a piece of the target's armor is nearly broken", true));
    private final NumberSetting armorScale = add(new NumberSetting("Armor %", "Durability left that counts as nearly broken", 5, 0, 40, 1));
    private final BooleanSetting ignoreTerrain = add(new BooleanSetting("Ignore Terrain", "Blocks the blast breaks do not shield", true));
    private final BooleanSetting bestArmor = add(new BooleanSetting("Assume Best Armor", "Count every target as wearing protection IV", false));

    private final ModeSetting autoSwitch = add(new ModeSetting("Switch", "How crystals get into the hand", "Normal", List.of("None", "Normal", "Silent")));
    private final ModeSetting antiWeakness = add(new ModeSetting("Anti Weakness", "Take a weapon to break crystals while weak", "Silent", List.of("None", "Normal", "Silent")));
    private final BooleanSetting rotate = add(new BooleanSetting("Rotate", "Look at the crystal or the spot before acting", true));
    private final NumberSetting speed = add(new NumberSetting("Speed", "Turn speed, degrees per tick", 90, 10, 180, 5));

    private final BooleanSetting pauseEating = add(new BooleanSetting("Pause Eating", "Wait while you eat or drink", true));
    private final BooleanSetting pauseMining = add(new BooleanSetting("Pause Mining", "Wait while you break a block", true));
    private final BooleanSetting pauseAura = add(new BooleanSetting("Pause Aura", "Wait while AttackAura has a target", false));
    private final NumberSetting pauseHp = add(new NumberSetting("Pause HP", "Wait below this much health, 0 never", 0, 0, 20, 0.5));

    private final BooleanSetting render = add(new BooleanSetting("Render", "Show the spot it places on", true));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0x40FF55AA));

    private record Candidate(BlockPos base, float damage, float self) {
    }

    private final Map<Integer, Long> hit = new HashMap<>();
    private @Nullable Player target;
    private @Nullable BlockPos placed;
    private long placedAt;
    private int placeTimer;
    private int breakTimer;
    private boolean facePlacing;

    public AutoCrystal() {
        super("AutoCrystal", "Places and breaks end crystals at enemies", Category.COMBAT);
    }

    @Override
    protected void onEnable() {
        hit.clear();
        target = null;
        placed = null;
        placeTimer = 0;
        breakTimer = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        if (placeTimer > 0) placeTimer--;
        if (breakTimer > 0) breakTimer--;
        long now = System.currentTimeMillis();
        hit.values().removeIf(time -> now - time > INHIBIT_MS * 4);

        target = pickTarget(player);
        if (target == null || paused(mc, player)) return;
        facePlacing = forceFacePlace(target);

        EndCrystal crystal = bestCrystal(player);
        if (crystal != null && breakTimer == 0) {
            if (attack(player, crystal)) breakTimer = breakDelay.getInt();
            if (rotate.isEnabled()) return;
        }
        if (placeTimer == 0) place(player);
    }

    @EventHandler
    private void onEntityAdded(EntityAddedEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!sequential.isEnabled() || player == null || target == null || !(event.entity instanceof EndCrystal crystal)) return;
        if (placed == null || !crystal.blockPosition().below().equals(placed) || crystalAge.getInt() > 0) return;
        if (worth(crystal.position(), player) != null && attack(player, crystal)) breakTimer = breakDelay.getInt();
    }

    @EventHandler
    private void onWorld(WorldRenderEvent event) {
        if (!render.isEnabled() || placed == null) return;
        long age = System.currentTimeMillis() - placedAt;
        if (age > 1000) return;
        World3D.Mesh mesh = event.world.mesh(World3D.Layer.FILL);
        JapanFx.box(mesh, Vec3.atCenterOf(placed), new Vec3(0.5, 0, 0), new Vec3(0, 0.5, 0), new Vec3(0, 0, 0.5), Color.multiplyAlpha(color.getColor(), 1 - age / 1000f));
        mesh.submit();
    }

    private boolean paused(Minecraft mc, LocalPlayer player) {
        if (mc.gui.screen() != null) return true;
        if (pauseEating.isEnabled() && player.isUsingItem() && !player.getUseItem().is(Items.END_CRYSTAL)) return true;
        if (pauseMining.isEnabled() && mc.gameMode.isDestroying()) return true;
        if (pauseAura.isEnabled() && Ruhtles.MODULES.get(AttackAura.class).getTarget() != null) return true;
        return pauseHp.get() > 0 && player.getHealth() + player.getAbsorptionAmount() < pauseHp.get();
    }

    private @Nullable Player pickTarget(LocalPlayer player) {
        Comparator<Player> order = switch (targetLogic.get()) {
            case "Health" -> Comparator.comparingDouble(p -> p.getHealth() + p.getAbsorptionAmount());
            case "FOV" -> Comparator.comparingDouble(p -> {
                Rotation to = RotationUtil.toLocation(player.getEyePosition(), p.getBoundingBox().getCenter());
                return Math.abs(Mth.wrapDegrees(to.yaw() - player.getYRot()));
            });
            default -> Comparator.comparingDouble(player::distanceTo);
        };
        return Minecraft.getInstance().level.players().stream()
            .filter(p -> p != player && p.isAlive() && !p.isSpectator() && !p.isCreative() && player.distanceTo(p) <= targetRange.get() && TargetFilter.allowed(p))
            .min(order)
            .orElse(null);
    }

    private boolean forceFacePlace(Player target) {
        if (facePlaceKey.isBound() && !KeybindSetting.isMouse(facePlaceKey.get()) && InputConstants.isKeyDown(facePlaceKey.get())) return true;
        if (target.getHealth() + target.getAbsorptionAmount() <= facePlaceHp.get()) return true;
        if (!armorBreaker.isEnabled()) return false;
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack armor = target.getItemBySlot(slot);
            if (armor.isDamageableItem() && (armor.getMaxDamage() - armor.getDamageValue()) * 100f / armor.getMaxDamage() < armorScale.get()) return true;
        }
        return false;
    }

    private float @Nullable [] worth(Vec3 blast, LocalPlayer player) {
        Player target = this.target;
        if (target == null || target.position().distanceToSqr(blast) > MAX_REACH_SQ) return null;
        Vec3 motion = target.position().subtract(target.xo, target.yo, target.zo).scale(predict.get());
        AABB box = target.getBoundingBox().move(motion.x, 0, motion.z);
        float damage = ExplosionDamage.damage(blast, ExplosionDamage.CRYSTAL, target, box, ignoreTerrain.isEnabled(), bestArmor.isEnabled());
        float self = ExplosionDamage.damage(blast, ExplosionDamage.CRYSTAL, player, ignoreTerrain.isEnabled(), false);
        if (protectFriends.isEnabled()) {
            for (Player other : Minecraft.getInstance().level.players()) {
                if (other != player && other != target && other.distanceToSqr(blast) < MAX_REACH_SQ && Friends.isFriend(other.getGameProfile().name())) {
                    self = Math.max(self, ExplosionDamage.damage(blast, ExplosionDamage.CRYSTAL, other, ignoreTerrain.isEnabled(), false));
                }
            }
        }
        boolean lethal = damage > target.getHealth() + target.getAbsorptionAmount();
        if (self + 0.5f >= player.getHealth() + player.getAbsorptionAmount()) return null;
        if (self > maxSelfDamage.get() && !(lethalOverride.isEnabled() && lethal)) return null;
        if (damage < minDamage.get() && !lethal && !(facePlacing && damage >= FACE_PLACE_FLOOR)) return null;
        return new float[]{damage, self};
    }

    private boolean inReach(LocalPlayer player, Vec3 point, double range) {
        double dist = player.getEyePosition().distanceTo(point);
        return dist <= (RayTraceUtil.canSee(player, point) ? range : Math.min(range, wallRange.get()));
    }

    private @Nullable EndCrystal bestCrystal(LocalPlayer player) {
        long now = System.currentTimeMillis();
        EndCrystal best = null;
        float bestDamage = 0;
        double reach = Math.max(breakRange.get(), wallRange.get());
        for (EndCrystal crystal : Minecraft.getInstance().level.getEntitiesOfClass(EndCrystal.class, player.getBoundingBox().inflate(reach + 2), Entity::isAlive)) {
            if (crystal.tickCount < crystalAge.getInt()) continue;
            Long last = hit.get(crystal.getId());
            if (inhibit.isEnabled() && last != null && now - last < INHIBIT_MS) continue;
            if (!inReach(player, crystal.getBoundingBox().getCenter(), breakRange.get())) continue;
            float[] worth = worth(crystal.position(), player);
            if (worth != null && worth[0] > bestDamage) {
                bestDamage = worth[0];
                best = crystal;
            }
        }
        return best;
    }

    private boolean attack(LocalPlayer player, EndCrystal crystal) {
        Minecraft mc = Minecraft.getInstance();
        if (rotate.isEnabled()) {
            BlockAim.aimRotation(RotationUtil.toLocation(player.getEyePosition(), crystal.getBoundingBox().getCenter()), PRIORITY, speed.getFloat(), speed.getFloat() * 0.6f);
            RotationProcess process = RotationProcess.get();
            Rotation look = process.isRotating() ? process.getServerRotation() : Rotation.fromPlayer(player);
            if (RayTraceUtil.raytrace(player, look, breakRange.get(), entity -> entity == crystal) != crystal) return false;
        }
        int previous = PlayerInv.inventory().getSelectedSlot();
        boolean swapped = false;
        if (!antiWeakness.is("None") && weak(player)) {
            int weapon = PlayerInv.findHotbar(stack -> stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES));
            if (weapon < 0) return false;
            PlayerInv.select(weapon);
            swapped = antiWeakness.is("Silent");
        }
        mc.gameMode.attack(player, crystal);
        player.swing(InteractionHand.MAIN_HAND, player.getItemInHand(InteractionHand.MAIN_HAND).getAttackAnimation(), false);
        hit.put(crystal.getId(), System.currentTimeMillis());
        if (swapped) PlayerInv.select(previous);
        return true;
    }

    private static boolean weak(LocalPlayer player) {
        MobEffectInstance weakness = player.getEffect(MobEffects.WEAKNESS);
        if (weakness == null) return false;
        MobEffectInstance strength = player.getEffect(MobEffects.STRENGTH);
        return strength == null || strength.getAmplifier() < weakness.getAmplifier();
    }

    private void place(LocalPlayer player) {
        Minecraft mc = Minecraft.getInstance();
        boolean offhand = player.getOffhandItem().is(Items.END_CRYSTAL);
        int slot = offhand ? -1 : PlayerInv.findHotbar(stack -> stack.is(Items.END_CRYSTAL));
        if (!offhand && (slot < 0 || autoSwitch.is("None") && !player.getMainHandItem().is(Items.END_CRYSTAL))) return;
        Candidate best = bestPlace(player);
        if (best == null) return;
        BlockHitResult click = BlockPlace.top(best.base());
        if (!BlockPlace.aimed(click, rotate.isEnabled(), PRIORITY, speed.getFloat(), placeRange.get())) return;
        if (offhand) {
            mc.gameMode.useItemOn(player, InteractionHand.OFF_HAND, click);
            player.swing(InteractionHand.OFF_HAND, player.getItemInHand(InteractionHand.OFF_HAND).getAttackAnimation(), false);
        } else {
            BlockPlace.use(click, slot, autoSwitch.is("Silent"));
        }
        placed = best.base();
        placedAt = System.currentTimeMillis();
        placeTimer = placeDelay.getInt();
    }

    private @Nullable Candidate bestPlace(LocalPlayer player) {
        Minecraft mc = Minecraft.getInstance();
        Player target = this.target;
        BlockPos center = target.blockPosition();
        int r = (int) Math.ceil(placeRange.get());
        Candidate best = null;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-6, -4, -6), center.offset(6, 4, 6))) {
            if (player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > (r + 1) * (r + 1)) continue;
            if (!ExplosionDamage.crystalBase(pos) || oldVer.isEnabled() && !mc.level.getBlockState(pos.above(2)).isAir()) continue;
            BlockHitResult click = BlockPlace.top(pos);
            if (!inReach(player, click.getLocation(), placeRange.get())) continue;
            if (rotate.isEnabled() && BlockAim.visibleTop(pos, placeRange.get()) == null) continue;
            if (blocked(pos)) continue;
            float[] worth = worth(new Vec3(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5), player);
            if (worth == null) continue;
            if (best == null || worth[0] > best.damage() + 1 || Math.abs(worth[0] - best.damage()) <= 1 && worth[1] < best.self()) {
                best = new Candidate(pos.immutable(), worth[0], worth[1]);
            }
        }
        return best;
    }

    private boolean blocked(BlockPos base) {
        AABB space = new AABB(base.above()).expandTowards(0, 1, 0);
        for (Entity entity : Minecraft.getInstance().level.getEntities(null, space)) {
            if (entity instanceof ItemEntity || entity instanceof ExperienceOrb) continue;
            return true;
        }
        return false;
    }
}
