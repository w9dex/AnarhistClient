package dev.features.visuals.world;

import dev.features.visuals.esp.Glow;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.phys.Vec3;

public class ItemPhysics extends Module {
    private final BooleanSetting flat = add(new BooleanSetting("Lie Flat", "Items lie on the ground instead of floating", true));
    private final BooleanSetting glow = add(new BooleanSetting("Rarity Glow", "Items glow in the color of their rarity", true));
    private final BooleanSetting pillars = add(new BooleanSetting("Pillars", "A pillar of light over rare and epic items", true).visibleWhen(glow::isEnabled));

    private static volatile boolean flatActive;
    private final long start = System.currentTimeMillis();

    public ItemPhysics() {
        super("ItemPhysics", "Items lie flat and glow by rarity", Category.RENDER);
    }

    public static boolean flat() {
        return flatActive;
    }

    @Override
    protected void onEnable() {
        flatActive = flat.isEnabled();
    }

    @Override
    protected void onDisable() {
        flatActive = false;
    }

    private static int rarityColor(Rarity rarity) {
        return switch (rarity) {
            case UNCOMMON -> 0xFFFFE066;
            case RARE -> 0xFF5EE8FF;
            case EPIC -> 0xFFE070FF;
            default -> 0xFFFFF4E8;
        };
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        flatActive = flat.isEnabled();
        Minecraft mc = Minecraft.getInstance();
        if (!glow.isEnabled() || mc.level == null || mc.player == null) return;
        float time = (System.currentTimeMillis() - start) / 1000f;
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof ItemEntity item) || item.distanceToSqr(mc.player) > 40 * 40) continue;
            Rarity rarity = item.getItem().getRarity();
            int color = rarityColor(rarity);
            Vec3 at = item.getPosition(event.partialTicks).add(0, 0.02, 0);
            float breath = (float) (0.75 + 0.25 * Math.sin(time * 2.5 + item.getId()));
            float strength = rarity == Rarity.COMMON ? 0.25f : 0.5f;
            JapanFx.disc(light, at, new Vec3(1, 0, 0), new Vec3(0, 0, 1), 0.55, Color.withAlpha(color, strength * breath), Color.withAlpha(color, 0), 24);
            if (pillars.isEnabled() && (rarity == Rarity.RARE || rarity == Rarity.EPIC)) {
                JapanFx.beam(light, at, 3.5, 0.08, Color.withAlpha(color, 0.45f * breath), 10);
            }
        }
        light.submit();
    }
}
