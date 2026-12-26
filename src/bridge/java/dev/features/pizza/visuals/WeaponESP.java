package dev.features.pizza.visuals;

import dev.core.event.render.RenderHudEvent;
import dev.ui.kit.Theme;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.Projector;
import dev.gfx.canvas.Renderer2D;
import dev.features.pizza.logic.CherryWeapons;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class WeaponESP extends Module {
    private final MultiModeSetting kinds = add(new MultiModeSetting("Weapons", "Which dropped things are shown",
        List.of("Rifles", "Snipers", "SMGs", "Shotguns", "Pistols", "Grenades", "Knives", "C4"),
        "Rifles", "Snipers", "SMGs", "Shotguns", "Pistols", "Grenades", "C4"));
    private final BooleanSetting icon = add(new BooleanSetting("Icon", "The icon of the weapon from the server", true));
    private final BooleanSetting distance = add(new BooleanSetting("Distance", "How far it lies", true));
    private final BooleanSetting box = add(new BooleanSetting("Box", "A box around the weapon", true));
    private final NumberSetting range = add(new NumberSetting("Range", "", 64, 8, 160, 4));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFFFFF));

    private static final Map<String, Identifier> ICONS = new HashMap<>();

    public WeaponESP() {
        super("WeaponESP", "CherryPizza: weapons lying on the ground through walls, with icon, name and distance", Category.RENDER);
    }

    private static String kind(String id) {
        return switch (id.toLowerCase(Locale.ROOT)) {
            case "ak47", "m4a4", "m4a1s", "aug", "famas", "sg553", "galil", "galilar", "m249", "negev" -> "Rifles";
            case "awp", "ssg08", "g3sg1", "scar20", "sniper" -> "Snipers";
            case "mp5sd", "mp7", "mp9", "p90", "ump45", "bizon", "mac10", "smg" -> "SMGs";
            case "nova", "xm1014", "mag7", "sawedoff" -> "Shotguns";
            case "grenade", "flashbang", "smoke", "smokegrenade", "incgrenade", "molotov", "decoy", "hegrenade", "taser" -> "Grenades";
            case "knife" -> "Knives";
            case "c4" -> "C4";
            default -> "Pistols";
        };
    }

    private static @Nullable String droppedWeapon(Entity entity) {
        if (!(entity instanceof Display.ItemDisplay display) || display.getVehicle() != null) return null;
        Display.ItemDisplay.ItemRenderState state = display.itemRenderState();
        if (state == null) return null;
        Identifier model = state.itemStack().get(DataComponents.ITEM_MODEL);
        return model == null ? null : CherryWeapons.weaponId(model.getPath());
    }

    private static @Nullable Identifier iconOf(String id) {
        if (ICONS.containsKey(id)) return ICONS.get(id);
        Identifier texture = Identifier.fromNamespaceAndPath("cstrike", "textures/world/equipment/" + id.toLowerCase(Locale.ROOT) + ".png");
        Identifier found = Minecraft.getInstance().getResourceManager().getResource(texture).isPresent() ? texture : null;
        ICONS.put(id, found);
        return found;
    }

    @EventHandler
    private void onHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gui.hud.isHidden()) return;
        Renderer2D r = event.renderer;
        double max = range.get() * range.get();
        int tint = color.getColor();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity.distanceToSqr(mc.player) > max) continue;
            String id = droppedWeapon(entity);
            if (id == null || !kinds.isEnabled(kind(id))) continue;
            Vec3 at = entity.getPosition(event.tickDelta);
            if (box.isEnabled()) drawBox(r, at, tint);
            float[] screen = Projector.toScreen(at.add(0, 0.55, 0));
            if (screen == null) continue;

            String name = CherryWeapons.prettyName(id);
            String text = distance.isEnabled() ? String.format(Locale.ROOT, "%s  %.0fm", name, at.distanceTo(mc.player.position())) : name;
            float size = 7.5f;
            Identifier picture = icon.isEnabled() ? iconOf(id) : null;
            float iconW = picture != null ? 22 : 0;
            float w = Theme.MEDIUM.width(text, size) + 12 + (picture != null ? iconW + 4 : 0);
            float h = 14;
            float x = screen[0] - w / 2;
            float y = screen[1] - h / 2;
            r.rect(x, y, w, h, 4, 0xB0101014);
            float textX = x + 6;
            if (picture != null) {
                r.texture(picture, textX, y + 2, iconW, h - 4, 0, 0, 1, 1, 0, tint, false);
                textX += iconW + 4;
            }
            r.text(Theme.MEDIUM, text, textX, Theme.textY(Theme.MEDIUM, size, screen[1]), size, tint);
        }
    }

    private static void drawBox(Renderer2D r, Vec3 at, int c) {
        float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            float[] p = Projector.toScreen(at.add((i & 1) == 0 ? -0.35 : 0.35, (i & 2) == 0 ? 0 : 0.3, (i & 4) == 0 ? -0.35 : 0.35));
            if (p == null) return;
            left = Math.min(left, p[0]);
            top = Math.min(top, p[1]);
            right = Math.max(right, p[0]);
            bottom = Math.max(bottom, p[1]);
        }
        float w = right - left;
        float h = bottom - top;
        if (!(w >= 1 && h >= 1) || w > 2000) return;
        edges(r, left - 1, top - 1, w + 2, h + 2, 1, 0xB4000000);
        edges(r, left, top, w, h, 1, Color.withAlpha(c, 0.9f));
    }

    private static void edges(Renderer2D r, float x, float y, float w, float h, float t, int c) {
        r.rect(x, y, t, h, c);
        r.rect(x + t, y, w - t * 2, t, c);
        r.rect(x + w - t, y, t, h, c);
        r.rect(x + t, y + h - t, w - t * 2, t, c);
    }
}
