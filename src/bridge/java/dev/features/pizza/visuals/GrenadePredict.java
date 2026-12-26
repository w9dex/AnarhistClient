package dev.features.pizza.visuals;

import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.features.pizza.logic.CherryWeapons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class GrenadePredict extends Module {
    private final NumberSetting speed = add(new NumberSetting("Throw Speed", "Speed of a normal throw, blocks per tick", 1.01, 0.2, 3, 0.01));
    private final NumberSetting weakSpeed = add(new NumberSetting("Weak Throw", "Speed of a throw while the use button is held, blocks per tick", 0.21, 0.05, 1.5, 0.01));
    private final NumberSetting gravity = add(new NumberSetting("Gravity", "How much the grenade falls faster every tick", 0.021, 0.005, 0.12, 0.001));
    private final NumberSetting drag = add(new NumberSetting("Drag", "Share of speed kept every tick in the air", 0.99, 0.9, 1, 0.001));
    private final NumberSetting bounce = add(new NumberSetting("Bounce", "Share of speed kept off a wall or the floor", 0.64, 0, 0.95, 0.01));
    private final NumberSetting inherit = add(new NumberSetting("Move Inherit", "Share of your own movement the grenade takes along", 0.34, 0, 1.5, 0.01));
    private final NumberSetting ticks = add(new NumberSetting("Ticks", "How many ticks of flight to simulate", 120, 20, 400, 5));
    private final BooleanSetting throughWalls = add(new BooleanSetting("Through Walls", "The arc shows through walls", true));
    private final BooleanSetting always = add(new BooleanSetting("Always Show", "Show the arc with any item, to tune the constants", false));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFF62F0FF));
    private final ColorSetting landColor = add(new ColorSetting("Land Color", "", 0xFFFF5A7A));

    public GrenadePredict() {
        super("GrenadePredict", "CherryPizza: the flight of the grenade in your hand with its bounces and landing", Category.RENDER);
    }

    public static boolean holdingGrenade() {
        String held = CherryWeapons.held().toLowerCase(Locale.ROOT);
        return held.contains("grenade") || held.contains("smoke") || held.contains("flash") || held.contains("molotov")
            || held.contains("incendiary") || held.contains("decoy");
    }

    @EventHandler
    private void onWorld(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !always.isEnabled() && !holdingGrenade()) return;
        float delta = event.partialTicks;
        Vec3 eye = player.getEyePosition(delta);
        Vec3 look = player.getViewVector(delta);
        double v0 = mc.options.keyUse.isDown() ? weakSpeed.get() : speed.get();
        Vec3 velocity = look.scale(v0).add(player.getDeltaMovement().scale(inherit.get()));
        Vec3 pos = eye.add(look.scale(0.3));

        List<Vec3> path = new ArrayList<>();
        List<Vec3> bounces = new ArrayList<>();
        path.add(pos);
        Vec3 normalAtRest = JapanFx.UP;
        int max = ticks.getInt();
        for (int i = 0; i < max; i++) {
            Vec3 next = pos.add(velocity);
            BlockHitResult hit = mc.level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit.getType() == HitResult.Type.BLOCK) {
                Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i());
                pos = hit.getLocation().add(normal.scale(0.02));
                double into = velocity.dot(normal);
                Vec3 along = velocity.subtract(normal.scale(into));
                velocity = along.scale(0.8).subtract(normal.scale(into * bounce.get()));
                bounces.add(pos);
                path.add(pos);
                normalAtRest = normal;
                if (velocity.length() < 0.04) break;
            } else {
                pos = next;
                path.add(pos);
            }
            velocity = velocity.scale(drag.get()).add(0, -gravity.get(), 0);
        }
        if (path.size() < 2) return;

        World3D.Mesh mesh = event.world.mesh(throughWalls.isEnabled() ? World3D.Layer.GLOW_XRAY : World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        int base = color.getColor();
        int n = path.size();
        for (int i = 1; i < n; i++) {
            float near = Math.min(1, i / 4f);
            int a = Color.multiplyAlpha(base, near * (1 - 0.5f * (i - 1) / n));
            int b = Color.multiplyAlpha(base, near * (1 - 0.5f * i / n));
            JapanFx.streak(mesh, camera, path.get(i - 1), path.get(i), 0.05, Color.multiplyAlpha(a, 0.35f), Color.multiplyAlpha(b, 0.35f));
            JapanFx.streak(mesh, camera, path.get(i - 1), path.get(i), 0.018, a, b);
        }
        for (Vec3 at : bounces) JapanFx.glow(mesh, camera, at, 0.18, Color.multiplyAlpha(base, 0.9f));
        Vec3 end = path.get(n - 1);
        int land = landColor.getColor();
        float pulse = 0.75f + 0.25f * (float) Math.sin(System.currentTimeMillis() / 180.0);
        if (normalAtRest.y > 0.5) {
            JapanFx.ring(mesh, end.add(0, 0.03, 0), 0.6 * pulse, 0.08, land, 32);
            JapanFx.ring(mesh, end.add(0, 0.03, 0), 0.25, 0.05, land, 24);
        }
        JapanFx.glow(mesh, camera, end, 0.3, land);
        mesh.submit();
    }
}
