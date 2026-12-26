package dev.features.visuals.esp;

import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.ColorFx;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

public class ArrowPredict extends Module {
    private final ModeSetting style = add(new ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow", "Russia", ColorFx.STYLES));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFB0CB).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFFFF0F5).visibleWhen(() -> style.is("Gradient")));

    private record Throw(double speed, double gravity, double pitchOffset) {
    }

    private record Flight(List<Vec3> points, @Nullable HitResult hit, @Nullable LivingEntity entity) {
    }

    private final long start = System.currentTimeMillis();
    private @Nullable Flight last;

    private static final int SAMPLES = 72;
    private Vec3[] shown;
    private Vec3 markAt;
    private Direction markFace;
    private long lastFrame;

    private static List<Vec3> curve(List<Vec3> points) {
        if (points.size() < 3) return points;
        List<Vec3> out = new ArrayList<>();
        int steps = 8;
        for (int i = 0; i < points.size() - 1; i++) {
            Vec3 p0 = points.get(Math.max(0, i - 1));
            Vec3 p1 = points.get(i);
            Vec3 p2 = points.get(i + 1);
            Vec3 p3 = points.get(Math.min(points.size() - 1, i + 2));
            for (int k = 0; k < steps; k++) {
                double t = (double) k / steps;
                double t2 = t * t, t3 = t2 * t;
                out.add(new Vec3(
                    0.5 * (2 * p1.x + (-p0.x + p2.x) * t + (2 * p0.x - 5 * p1.x + 4 * p2.x - p3.x) * t2 + (-p0.x + 3 * p1.x - 3 * p2.x + p3.x) * t3),
                    0.5 * (2 * p1.y + (-p0.y + p2.y) * t + (2 * p0.y - 5 * p1.y + 4 * p2.y - p3.y) * t2 + (-p0.y + 3 * p1.y - 3 * p2.y + p3.y) * t3),
                    0.5 * (2 * p1.z + (-p0.z + p2.z) * t + (2 * p0.z - 5 * p1.z + 4 * p2.z - p3.z) * t2 + (-p0.z + 3 * p1.z - 3 * p2.z + p3.z) * t3)));
            }
        }
        out.add(points.getLast());
        return out;
    }

    private static Vec3[] resample(List<Vec3> line) {
        double[] at = new double[line.size()];
        for (int i = 1; i < line.size(); i++) at[i] = at[i - 1] + line.get(i - 1).distanceTo(line.get(i));
        double total = at[at.length - 1];
        Vec3[] out = new Vec3[SAMPLES];
        int seg = 1;
        for (int k = 0; k < SAMPLES; k++) {
            double want = total * k / (SAMPLES - 1);
            while (seg < at.length - 1 && at[seg] < want) seg++;
            double span = at[seg] - at[seg - 1];
            double t = span <= 1.0e-9 ? 0 : (want - at[seg - 1]) / span;
            out[k] = line.get(seg - 1).lerp(line.get(seg), Math.clamp(t, 0, 1));
        }
        return out;
    }

    public ArrowPredict() {
        super("Predictions", "Shows where arrows and thrown items will land", Category.RENDER);
    }

    private static @Nullable Throw throwOf(LocalPlayer player) {
        ItemStack using = player.getUseItem();
        if (player.isUsingItem()) {
            if (using.getItem() instanceof BowItem) {
                float power = BowItem.getPowerForTime(player.getTicksUsingItem());
                return power < 0.1f ? null : new Throw(power * 3, 0.05, 0);
            }
            if (using.getItem() instanceof TridentItem && player.getTicksUsingItem() >= 10) return new Throw(2.5, 0.05, 0);
        }
        for (ItemStack stack : new ItemStack[] { player.getMainHandItem(), player.getOffhandItem() }) {
            if (stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack)) return new Throw(3.15, 0.05, 0);
            if (stack.getItem() instanceof SnowballItem || stack.getItem() instanceof EggItem || stack.getItem() instanceof EnderpearlItem) return new Throw(1.5, 0.03, 0);
            if (stack.getItem() instanceof ThrowablePotionItem) return new Throw(0.5, 0.05, -20);
            if (stack.getItem() instanceof ExperienceBottleItem) return new Throw(0.7, 0.07, -20);
        }
        return null;
    }

    private static Flight simulate(LocalPlayer player, Throw kind, float partialTicks) {
        float yaw = (float) Math.toRadians(player.getViewYRot(partialTicks));
        float pitch = (float) Math.toRadians(player.getViewXRot(partialTicks));
        float pitchOffset = (float) Math.toRadians(kind.pitchOffset);
        Vec3 velocity = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch + pitchOffset), Math.cos(yaw) * Math.cos(pitch))
            .normalize().scale(kind.speed);
        Vec3 position = player.getEyePosition(partialTicks).add(0, -0.1, 0);
        List<Vec3> points = new ArrayList<>();
        points.add(position);
        Minecraft mc = Minecraft.getInstance();
        for (int tick = 0; tick < 300; tick++) {
            Vec3 next = position.add(velocity);
            BlockHitResult block = mc.level.clip(new ClipContext(position, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            Vec3 end = block.getType() == HitResult.Type.MISS ? next : block.getLocation();
            LivingEntity hitEntity = null;
            double best = Double.MAX_VALUE;
            AABB sweep = new AABB(position, end).inflate(1);
            for (Entity entity : mc.level.getEntities(player, sweep, e -> e instanceof LivingEntity living && living.isAlive() && !e.isSpectator())) {
                Optional<Vec3> clip = entity.getBoundingBox().inflate(0.3).clip(position, end);
                if (clip.isPresent()) {
                    double d = clip.get().distanceToSqr(position);
                    if (d < best) {
                        best = d;
                        hitEntity = (LivingEntity) entity;
                        end = clip.get();
                    }
                }
            }
            points.add(end);
            if (hitEntity != null) return new Flight(points, null, hitEntity);
            if (block.getType() != HitResult.Type.MISS) return new Flight(points, block, null);
            position = next;
            boolean water = mc.level.getFluidState(net.minecraft.core.BlockPos.containing(position)).isSource();
            velocity = velocity.scale(water ? 0.6 : 0.99).add(0, -kind.gravity, 0);
            if (position.y < mc.level.getMinY() - 16) break;
        }
        return new Flight(points, null, null);
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        last = null;
        if (mc.player == null || mc.level == null) return;
        Throw kind = throwOf(mc.player);
        if (kind == null) {
            shown = null;
            return;
        }
        Flight flight = simulate(mc.player, kind, event.partialTicks);
        last = flight;
        float time = (System.currentTimeMillis() - start) / 1000f;
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        List<Vec3> points = flight.points;
        long nanos = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((nanos - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = nanos;
        Vec3[] goal = resample(curve(points));
        if (shown == null || shown[0].distanceTo(goal[0]) > 8) shown = goal;
        else {
            for (int k = 0; k < SAMPLES; k++) {
                float along = (float) k / (SAMPLES - 1);
                float follow = 1 - (float) Math.exp(-delta * (14 - 8 * along));
                shown[k] = shown[k].lerp(goal[k], follow);
            }
        }
        for (int k = 1; k < SAMPLES; k++) {
            float along = (float) k / (SAMPLES - 1);
            float fadeIn = Math.min(1, along * 6);
            int c = ColorFx.color(style, color, color2, along, time);
            JapanFx.streak(light, camera, shown[k - 1], shown[k], 0.1, Color.withAlpha(c, 0.18f * fadeIn), Color.withAlpha(c, 0.18f * fadeIn));
            JapanFx.streak(light, camera, shown[k - 1], shown[k], 0.03, Color.withAlpha(c, 0.9f * fadeIn), Color.withAlpha(c, 0.9f * fadeIn));
        }

        Vec3 end = shown[SAMPLES - 1];
        int target = ColorFx.color(style, color, color2, 1, time);
        if (flight.entity != null) {
            Entity hit = flight.entity;
            float partial = event.partialTicks;
            Vec3 smooth = new Vec3(net.minecraft.util.Mth.lerp(partial, hit.xo, hit.getX()), net.minecraft.util.Mth.lerp(partial, hit.yo, hit.getY()),
                net.minecraft.util.Mth.lerp(partial, hit.zo, hit.getZ()));
            AABB box = hit.getBoundingBox().move(smooth.subtract(hit.position())).inflate(0.1);
            int red = Color.withAlpha(target, (float) (0.6 + 0.3 * Math.sin(time * 8)));
            Vec3[] c = {
                new Vec3(box.minX, box.minY, box.minZ), new Vec3(box.maxX, box.minY, box.minZ), new Vec3(box.maxX, box.minY, box.maxZ), new Vec3(box.minX, box.minY, box.maxZ),
                new Vec3(box.minX, box.maxY, box.minZ), new Vec3(box.maxX, box.maxY, box.minZ), new Vec3(box.maxX, box.maxY, box.maxZ), new Vec3(box.minX, box.maxY, box.maxZ),
            };
            int[][] edges = { {0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7} };
            for (int[] e : edges) JapanFx.streak(light, camera, c[e[0]], c[e[1]], 0.03, red, red);
            JapanFx.glow(light, camera, end, 0.5, Color.withAlpha(target, 0.6f));
        } else if (flight.hit instanceof BlockHitResult block) {
            Direction face = block.getDirection();
            Vec3 hitAt = block.getLocation();
            if (markAt == null || markFace != face || markAt.distanceTo(hitAt) > 4) markAt = hitAt;
            else markAt = markAt.lerp(hitAt, 1 - Math.exp(-delta * 18));
            markFace = face;
            Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
            Vec3 axisA = Math.abs(normal.y) > 0.5 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            Vec3 axisB = normal.cross(axisA).normalize();
            axisA = axisB.cross(normal).normalize();
            Vec3 center = markAt.add(normal.scale(0.02));
            int segments = 48;
            double outer = 0.36, inner = 0.3;
            float pulse = 0.85f + 0.15f * (float) Math.sin(time * 4);
            int col = Color.withAlpha(target, 0.9f * pulse);
            for (int i = 0; i < segments; i++) {
                double a0 = Math.PI * 2 * i / segments;
                double a1 = Math.PI * 2 * (i + 1) / segments;
                Vec3 d0 = axisA.scale(Math.cos(a0)).add(axisB.scale(Math.sin(a0)));
                Vec3 d1 = axisA.scale(Math.cos(a1)).add(axisB.scale(Math.sin(a1)));
                light.quad(center.add(d0.scale(inner)), col, center.add(d0.scale(outer)), col, center.add(d1.scale(outer)), col, center.add(d1.scale(inner)), col);
            }
            JapanFx.disc(light, center, axisA, axisB, 0.12, Color.withAlpha(target, 0.7f), Color.withAlpha(target, 0), 20);
        }
        light.submit();
    }
}
