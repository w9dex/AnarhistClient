package dev.features.visuals.world;

import dev.core.event.game.TickEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.ColorFx;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class Footprints extends Module {
    private static final Set<String> SOFT = Set.of("snow", "snow_block", "powder_snow", "sand", "red_sand", "gravel", "mud",
        "dirt", "coarse_dirt", "rooted_dirt", "podzol", "soul_sand", "soul_soil", "clay", "mycelium", "farmland", "suspicious_sand",
        "suspicious_gravel", "muddy_mangrove_roots", "dirt_path");

    private final NumberSetting lifetime = add(new NumberSetting("Lifetime", "How long the prints stay, in seconds", 25, 5, 120, 1));
    private final NumberSetting depth = add(new NumberSetting("Depth", "How dark the prints are pressed in", 0.55, 0.1, 1, 0.05));
    private final BooleanSetting others = add(new BooleanSetting("Other Players", "Prints of the other players too", true));
    private final BooleanSetting ripples = add(new BooleanSetting("Water Ripples", "Rings on the water when walking or swimming in it", true));

    private record Print(Vec3 position, float yaw, int color, long start) {
    }

    private record Ripple(Vec3 center, long start, float size) {
    }

    private static final class Walker {
        Vec3 last;
        boolean left;
        int rippleTicks;
    }

    private final Deque<Print> prints = new ArrayDeque<>();
    private final Deque<Ripple> rings = new ArrayDeque<>();
    private final Map<Integer, Walker> walkers = new HashMap<>();

    public Footprints() {
        super("Footprints", "Footprints in snow, sand and mud and rings on the water", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        prints.clear();
        rings.clear();
        walkers.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = System.currentTimeMillis();
        for (Player player : mc.level.players()) {
            if (player != mc.player && !others.isEnabled()) continue;
            if (player.distanceToSqr(mc.player) > 64 * 64) continue;
            Walker walker = walkers.computeIfAbsent(player.getId(), id -> new Walker());
            step(mc.level, player, walker, now);
        }
        walkers.keySet().removeIf(id -> mc.level.getEntity(id) == null);
    }

    private void step(ClientLevel level, Player player, Walker walker, long now) {
        Vec3 feet = player.position();
        if (ripples.isEnabled() && player.isInWater() && !player.isUnderWater()) {
            double moved = player.getDeltaMovement().horizontalDistance();
            if (moved > 0.03 && ++walker.rippleTicks >= 5) {
                walker.rippleTicks = 0;
                BlockPos at = BlockPos.containing(feet.x, feet.y + 0.5, feet.z);
                for (int i = 0; i < 3; i++) {
                    FluidState fluid = level.getFluidState(at);
                    if (fluid.is(FluidTags.WATER) && !level.getFluidState(at.above()).is(FluidTags.WATER)) {
                        double surface = at.getY() + fluid.getHeight(level, at) + 0.01;
                        if (rings.size() > 80) rings.removeFirst();
                        rings.add(new Ripple(new Vec3(feet.x, surface, feet.z), now, (float) Math.min(1.6, 0.6 + moved * 4)));
                        break;
                    }
                    at = at.below();
                }
            }
        }
        if (!player.onGround()) return;
        if (walker.last != null && walker.last.distanceToSqr(feet) < 0.62 * 0.62) return;
        if (walker.last != null && walker.last.distanceToSqr(feet) > 4) {
            walker.last = feet;
            return;
        }
        walker.last = feet;
        BlockPos pos = BlockPos.containing(feet.x, feet.y - 0.01, feet.z);
        BlockState state = level.getBlockState(pos);
        String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if (!SOFT.contains(name)) {
            BlockPos inside = BlockPos.containing(feet.x, feet.y + 0.05, feet.z);
            BlockState layer = level.getBlockState(inside);
            if (!BuiltInRegistries.BLOCK.getKey(layer.getBlock()).getPath().equals("snow")) return;
            pos = inside;
            state = layer;
        }
        VoxelShape shape = state.getShape(level, pos);
        double top = pos.getY() + (shape.isEmpty() ? 1 : shape.max(Direction.Axis.Y));
        if (Math.abs(top - feet.y) > 0.3) return;
        float yaw = player.getYRot();
        double rad = Math.toRadians(yaw);
        Vec3 right = new Vec3(-Math.cos(rad), 0, -Math.sin(rad));
        walker.left = !walker.left;
        Vec3 at = new Vec3(feet.x, top + 0.012, feet.z).add(right.scale(walker.left ? -0.13 : 0.13));
        int ground = state.getMapColor(level, pos).col | 0xFF000000;
        int color = ColorFx.shade(ground, 1 - depth.getFloat() * 0.6f);
        if (prints.size() > 500) prints.removeFirst();
        prints.add(new Print(at, yaw, color, System.currentTimeMillis()));
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        long now = System.currentTimeMillis();
        double life = lifetime.get() * 1000;
        while (!prints.isEmpty() && now - prints.peekFirst().start > life) prints.removeFirst();
        while (!rings.isEmpty() && now - rings.peekFirst().start > 1600) rings.removeFirst();
        Vec3 camera = event.world.camera();
        if (!prints.isEmpty()) {
            World3D.Mesh mesh = event.world.mesh(World3D.Layer.SURFACE);
            for (Print print : prints) {
                if (print.position.distanceToSqr(camera) > 48 * 48) continue;
                float t = (float) ((now - print.start) / life);
                float alpha = (t < 0.66f ? 1 : 1 - (t - 0.66f) / 0.34f) * 0.75f;
                double rad = Math.toRadians(print.yaw);
                Vec3 forward = new Vec3(-Math.sin(rad), 0, Math.cos(rad));
                Vec3 side = new Vec3(-forward.z, 0, forward.x);
                int c = Color.withAlpha(print.color, (int) (255 * alpha));
                int edge = Color.withAlpha(print.color, (int) (90 * alpha));
                JapanFx.disc(mesh, print.position.add(forward.scale(0.06)), forward.scale(1.15), side.scale(0.62), 0.1, c, edge, 12);
                JapanFx.disc(mesh, print.position.add(forward.scale(-0.1)), forward.scale(0.85), side.scale(0.55), 0.075, c, edge, 10);
            }
            mesh.submit();
        }
        if (!rings.isEmpty()) {
            World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
            for (Ripple ring : rings) {
                float t = (now - ring.start) / 1600f;
                double radius = 0.15 + ring.size * (1 - (1 - t) * (1 - t));
                int c = Color.withAlpha(0xFFDDF4FF, (int) (110 * (1 - t) * (1 - t)));
                JapanFx.ring(light, ring.center, radius, 0.035 + 0.03 * (1 - t), c, 40);
                if (t < 0.6f) JapanFx.ring(light, ring.center, radius * 0.6, 0.025, Color.withAlpha(0xFFDDF4FF, (int) (70 * (1 - t / 0.6f))), 32);
            }
            light.submit();
        }
    }

}
