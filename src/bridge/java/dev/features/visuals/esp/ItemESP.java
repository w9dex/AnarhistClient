package dev.features.visuals.esp;

import dev.core.event.render.Render3DEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.ColorFx;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.OptionalDouble;

public class ItemESP extends Module {
    private final MultiModeSetting rarities = add(new MultiModeSetting("Rarities", "Which items are marked",
        List.of("Common", "Uncommon", "Rare", "Epic"), "Common", "Uncommon", "Rare", "Epic"));
    private final BooleanSetting crystal = add(new BooleanSetting("Crystal", "A turning crystal over the item", true));
    private final BooleanSetting brackets = add(new BooleanSetting("Brackets", "Glowing corners around the item", true));
    private final BooleanSetting ring = add(new BooleanSetting("Ring", "A ring with marks on the ground", true));
    private final BooleanSetting names = add(new BooleanSetting("Names", "The name and count above", true));
    private final NumberSetting range = add(new NumberSetting("Range", "", 32, 8, 96, 4));

    private final long start = System.currentTimeMillis();

    public ItemESP() {
        super("ItemESP", "Crystals, brackets and names over dropped items", Category.RENDER);
    }

    private static int rarityColor(Rarity rarity) {
        return switch (rarity) {
            case UNCOMMON -> 0xFFFFE066;
            case RARE -> 0xFF5EE8FF;
            case EPIC -> 0xFFE070FF;
            default -> 0xFFFFE4EE;
        };
    }

    private boolean wanted(ItemStack stack) {
        return switch (stack.getRarity()) {
            case UNCOMMON -> rarities.isEnabled("Uncommon");
            case RARE -> rarities.isEnabled("Rare");
            case EPIC -> rarities.isEnabled("Epic");
            default -> rarities.isEnabled("Common");
        };
    }

    private Iterable<ItemEntity> items() {
        Minecraft mc = Minecraft.getInstance();
        java.util.List<ItemEntity> list = new java.util.ArrayList<>();
        if (mc.level == null || mc.player == null) return list;
        double max = range.get() * range.get();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof ItemEntity item && item.distanceToSqr(mc.player) <= max && wanted(item.getItem())) list.add(item);
        }
        return list;
    }

    @EventHandler
    private void onHud(dev.core.event.render.RenderHudEvent event) {
        if (!names.isEnabled() || Minecraft.getInstance().gui.hud.isHidden()) return;
        float time = (System.currentTimeMillis() - start) / 1000f;
        dev.gfx.canvas.Renderer2D r = event.renderer;
        for (ItemEntity item : items()) {
            ItemStack stack = item.getItem();
            String text = stack.getHoverName().getString() + (stack.getCount() > 1 ? " x" + stack.getCount() : "");
            double bob = Math.sin(time * 2 + item.getId()) * 0.05;
            Vec3 at = item.getPosition(event.tickDelta).add(0, crystal.isEnabled() ? 1.25 + bob : 0.75, 0);
            float[] screen = dev.gfx.world.Projector.toScreen(at);
            if (screen == null) continue;
            float size = 7.5f;
            float w = dev.ui.kit.Theme.MEDIUM.width(text, size) + 10;
            r.rect(screen[0] - w / 2, screen[1] - 7, w, 14, 3, 0x99000000);
            r.text(dev.ui.kit.Theme.MEDIUM, text, screen[0] - w / 2 + 5, dev.ui.kit.Theme.textY(dev.ui.kit.Theme.MEDIUM, size, screen[1]), size,
                Color.withAlpha(rarityColor(stack.getRarity()), 255));
        }
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        float time = (System.currentTimeMillis() - start) / 1000f;
        World3D.Mesh surface = event.world.mesh(World3D.Layer.SURFACE);
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        for (ItemEntity item : items()) {
            int color = rarityColor(item.getItem().getRarity());
            Vec3 feet = item.getPosition(event.partialTicks);
            float seed = item.getId() * 0.37f;
            float breath = (float) (0.8 + 0.2 * Math.sin(time * 2.4 + seed));
            if (crystal.isEnabled()) {
                double bob = Math.sin(time * 2 + item.getId()) * 0.05;
                drawCrystal(surface, light, camera, feet.add(0, 0.95 + bob, 0), 0.13, time * 1.4 + seed, color, breath);
            }
            if (brackets.isEnabled()) {
                AABB box = item.getBoundingBox().move(feet.subtract(item.position())).inflate(0.08);
                drawBrackets(light, camera, box, color, breath, time + seed);
            }
            if (ring.isEnabled()) {
                Vec3 ground = feet.add(0, 0.02, 0);
                JapanFx.ring(light, ground, 0.42, 0.018, Color.withAlpha(color, 0.6f * breath), 48);
                for (int i = 0; i < 8; i++) {
                    double a = time * 0.8 + seed + i * Math.PI / 4;
                    Vec3 dir = new Vec3(Math.cos(a), 0, Math.sin(a));
                    JapanFx.streak(light, camera, ground.add(dir.scale(0.47)), ground.add(dir.scale(0.56)), 0.025,
                        Color.withAlpha(color, 0.7f * breath), Color.withAlpha(color, 0));
                }
            }
        }
        surface.submit();
        light.submit();
    }

    private static void drawCrystal(World3D.Mesh surface, World3D.Mesh light, Vec3 camera, Vec3 center, double size, double spin, int color, float breath) {
        Vec3 top = center.add(0, size * 1.7, 0);
        Vec3 bottom = center.add(0, -size * 1.7, 0);
        Vec3[] ring = new Vec3[4];
        for (int i = 0; i < 4; i++) {
            double a = spin + i * Math.PI / 2;
            ring[i] = center.add(Math.cos(a) * size, 0, Math.sin(a) * size);
        }
        for (int i = 0; i < 4; i++) {
            Vec3 a = ring[i];
            Vec3 b = ring[(i + 1) % 4];
            float side = (float) (0.5 + 0.5 * Math.cos(spin + i * Math.PI / 2));
            int upper = Color.withAlpha(ColorFx.shade(color, 0.85f + 0.35f * side), 0.62f);
            int lower = Color.withAlpha(ColorFx.shade(color, 0.45f + 0.25f * side), 0.62f);
            surface.triangle(top, upper, a, upper, b, upper);
            surface.triangle(bottom, lower, b, lower, a, lower);
        }
        int edge = Color.withAlpha(Color.lerp(color, 0xFFFFFFFF, 0.5f), 0.85f * breath);
        for (int i = 0; i < 4; i++) {
            Vec3 a = ring[i];
            Vec3 b = ring[(i + 1) % 4];
            JapanFx.streak(light, camera, top, a, 0.012, edge, edge);
            JapanFx.streak(light, camera, bottom, a, 0.012, edge, edge);
            JapanFx.streak(light, camera, a, b, 0.012, edge, edge);
        }
        JapanFx.glow(light, camera, center, size * 4.5, Color.withAlpha(color, 0.3f * breath));
        JapanFx.glow(light, camera, top, size * 1.2, Color.withAlpha(0xFFFFFFFF, 0.5f * breath));
        JapanFx.streak(light, camera, bottom, bottom.add(0, -0.5, 0), 0.02, Color.withAlpha(color, 0.5f * breath), Color.withAlpha(color, 0));
    }

    private static void drawBrackets(World3D.Mesh light, Vec3 camera, AABB box, int color, float breath, float time) {
        double pulse = 0.02 * Math.sin(time * 3);
        box = box.inflate(pulse);
        double length = Math.min(box.getXsize(), box.getYsize()) * 0.35;
        int bright = Color.withAlpha(color, 0.9f * breath);
        int clear = Color.withAlpha(color, 0);
        for (int i = 0; i < 8; i++) {
            double x = (i & 1) == 0 ? box.minX : box.maxX;
            double y = (i & 2) == 0 ? box.minY : box.maxY;
            double z = (i & 4) == 0 ? box.minZ : box.maxZ;
            Vec3 corner = new Vec3(x, y, z);
            double sx = (i & 1) == 0 ? 1 : -1;
            double sy = (i & 2) == 0 ? 1 : -1;
            double sz = (i & 4) == 0 ? 1 : -1;
            JapanFx.streak(light, camera, corner, corner.add(sx * length, 0, 0), 0.02, bright, clear);
            JapanFx.streak(light, camera, corner, corner.add(0, sy * length, 0), 0.02, bright, clear);
            JapanFx.streak(light, camera, corner, corner.add(0, 0, sz * length), 0.02, bright, clear);
        }
    }
}
