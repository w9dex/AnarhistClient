package dev.ui.clickgui;

import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Icons;
import dev.ui.kit.Lang;
import dev.ui.kit.Particles;
import dev.ui.kit.Spring;
import dev.ui.kit.Theme;

import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.boot.Ruhtles;
import dev.features.pizza.visuals.SkinChanger;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.world.WeaponPreview;
import dev.features.pizza.logic.CherryWeapons;
import dev.features.pizza.logic.WeaponSkins;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class SkinsPage {
    private static final float PREVIEW_WIDTH = 214;
    private static final float GAP = 12;
    private static final float CHIP_HEIGHT = 22;
    private static final float WEAPON_HEIGHT = 92;
    private static final float SKIN_HEIGHT = 112;
    private static final int WEAPON_COLUMNS = 4;
    private static final int SKIN_COLUMNS = 3;
    private static final String DEFAULT = "default";

    private @Nullable String weapon;
    private WeaponSkins.@Nullable Team team;
    private @Nullable String hoveredWeapon;
    private @Nullable String hoveredSkin;
    private String query = "";
    private final Map<String, Animation> hovers = new HashMap<>();
    private final Map<String, Animation> picked = new HashMap<>();
    private final Map<String, Spring> pops = new HashMap<>();
    private final Animation scroll = new Animation(0);
    private float scrollTarget, contentHeight, viewHeight;
    private float change = 10;
    private boolean scanned;

    private float yaw = 30, yawSpeed;
    private boolean dragging;
    private float dragLastX;

    private float gridX, gridY, gridWidth;
    private float previewX, previewY, previewHeight;
    private final float[] back = new float[4], reset = new float[4], folder = new float[4], ct = new float[4], t = new float[4];

    private final Map<String, Identifier> icons = new HashMap<>();
    private final Map<String, String> models = new HashMap<>();

    private WeaponSkins.Team team() {
        if (team == null) {
            SkinChanger module = Ruhtles.MODULES.get(SkinChanger.class);
            team = module != null ? module.myTeam() : WeaponSkins.detectTeam();
        }
        return team;
    }

    private List<String> weapons() {
        String[] words = query.isBlank() ? new String[0] : query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<String> list = new ArrayList<>();
        for (String id : CherryWeapons.knownWeapons()) {
            String text = (id + " " + CherryWeapons.prettyName(id)).toLowerCase(Locale.ROOT);
            boolean match = true;
            for (String word : words) {
                if (!text.contains(word)) {
                    match = false;
                    break;
                }
            }
            if (match) list.add(id);
        }
        return list;
    }

    private List<String> skins() {
        List<String> list = new ArrayList<>();
        if (weapon == null) return list;
        list.add(DEFAULT);
        for (WeaponSkins.Skin skin : WeaponSkins.skins(weapon)) list.add(skin.id());
        return list;
    }

    String subtitle(String search) {
        setQuery(search);
        int skinned = WeaponSkins.selectedCount(team());
        if (weapon != null) return Lang.format("%d skins · %s", WeaponSkins.skins(weapon).size(), team().name());
        if (!CherryWeapons.packScanned()) return Lang.tr("Reading the skins of the pack");
        return Lang.format("%d weapons · %d with a skin", weapons().size(), skinned);
    }

    private void setQuery(String search) {
        if (search.equals(query)) return;
        query = search;
        if (!search.isBlank()) weapon = null;
        scrollTarget = 0;
        change = 0;
    }

    void render(GuiContext context, float x, float top, float width, float bottom, float appear, String search) {
        if (!scanned) {
            scanned = true;
            WeaponSkins.rescan();
        }
        WeaponSkins.flush();
        setQuery(search);
        Renderer2D r = context.renderer;
        float eased = Animation.easeOutBack(appear);
        r.push();
        r.translate(0, (1 - eased) * 18);
        r.pushAlpha(Animation.clamp01(appear * 1.6f));

        previewX = x;
        previewY = top;
        previewHeight = bottom - top - 18;
        renderPreview(context, x, top, PREVIEW_WIDTH, previewHeight);

        float rightX = x + PREVIEW_WIDTH + GAP;
        float rightWidth = width - PREVIEW_WIDTH - GAP;
        renderHeader(context, rightX, top, rightWidth);

        gridX = rightX;
        gridY = top + CHIP_HEIGHT + 12;
        gridWidth = rightWidth;
        viewHeight = bottom - gridY;
        hoveredWeapon = null;
        hoveredSkin = null;
        renderGrid(context, appear);

        r.popAlpha();
        r.pop();
    }

    private @Nullable String shownWeapon() {
        if (weapon != null) return weapon;
        return hoveredWeapon;
    }

    private @Nullable String model(String weapon) {
        return models.computeIfAbsent(weapon, w -> {
            for (String texture : CherryWeapons.texturesOf(w)) {
                String best = WeaponPreview.pick(CherryWeapons.modelsOf(texture));
                if (best != null) return best;
            }
            return "";
        });
    }

    private void renderPreview(GuiContext context, float x, float y, float width, float height) {
        Renderer2D r = context.renderer;
        r.rect(x, y, width, height, 10, Theme.CARD);

        if (dragging) {
            float dx = context.mouseX - dragLastX;
            dragLastX = context.mouseX;
            yaw += dx * 1.4f;
            yawSpeed = context.delta > 0 ? dx * 1.4f / context.delta : 0;
        } else {
            yawSpeed += (24 - yawSpeed) * Math.min(1, context.delta * 1.5f);
            yaw += yawSpeed * context.delta;
        }

        String shown = shownWeapon();
        int texWidth = Math.round(width);
        int texHeight = Math.round(height - 96);
        String model = shown == null ? null : model(shown);
        String previewed = null;
        if (shown != null) {
            previewed = hoveredSkin != null ? (DEFAULT.equals(hoveredSkin) ? null : hoveredSkin) : WeaponSkins.selected(shown, team());
            WeaponSkins.setPreviewSkin(previewed);
        }
        if (model != null && !model.isEmpty()) {
            WeaponPreview.request(model, texWidth, texHeight, Math.min(texWidth, texHeight) * 0.9f, yaw, 18);
            GpuTextureView view = WeaponPreview.view();
            if (view != null) {
                var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
                r.texture(view, sampler, x, y + 6, texWidth, texHeight, 0, 1, 1, 0, 0, 0xFFFFFFFF);
            } else if (Minecraft.getInstance().level == null) {
                hint(r, Lang.tr("Join a world to see the weapon"), x + width / 2, y + texHeight / 2f);
            }
        } else {
            hint(r, Lang.tr(shown == null ? "Hover a weapon to see it" : "The model is not in the loaded pack"), x + width / 2, y + texHeight / 2f);
        }

        float rowY = y + height - 88;
        String title = shown == null ? Lang.tr("Weapon skins") : CherryWeapons.prettyName(shown);
        r.centeredText(Theme.MEDIUM, Theme.MEDIUM.trim(title, Theme.LABEL_SIZE, width - 16), x + width / 2, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, rowY), Theme.LABEL_SIZE, Theme.TEXT);
        String sub = Lang.tr(shown == null ? "Only you see them" : WeaponSkins.name(previewed));
        r.centeredText(Theme.REGULAR, Theme.REGULAR.trim(sub, Theme.HINT_SIZE, width - 16), x + width / 2, Theme.textY(Theme.REGULAR, Theme.HINT_SIZE, rowY + 15), Theme.HINT_SIZE, Theme.MUTED);

        float switchY = rowY + 30;
        float half = (width - 24) / 2;
        place(ct, x + 12, switchY, half, CHIP_HEIGHT);
        place(t, x + 12 + half, switchY, half, CHIP_HEIGHT);
        r.rect(x + 12, switchY, width - 24, CHIP_HEIGHT, CHIP_HEIGHT / 2, 0x10FFFFFF);
        float side = context.animate(picked.computeIfAbsent("team", k -> new Animation(team() == WeaponSkins.Team.T ? 1 : 0)), team() == WeaponSkins.Team.T ? 1 : 0, 1.3f);
        r.rect(x + 12 + half * side, switchY, half, CHIP_HEIGHT, CHIP_HEIGHT / 2, Color.multiplyAlpha(context.theme.accent, 0.3f));
        chipText(context, ct, "CT", side < 0.5f);
        chipText(context, t, "T", side >= 0.5f);
        if (context.isHovered(x + 12, switchY, width - 24, CHIP_HEIGHT)) {
            context.tooltip(Lang.tr("Team"), Lang.tr("The skins of each side are chosen apart, this switch only picks which ones you edit"));
        }

        place(folder, x + 12, switchY + CHIP_HEIGHT + 6, width - 24, CHIP_HEIGHT);
        button(context, folder, Lang.tr("Open skins folder"));
        if (context.isHovered(folder[0], folder[1], folder[2], folder[3])) {
            context.tooltip(Lang.tr("Open skins folder"), Lang.tr("Put PNGs in the layout of the weapon's own texture into its folder, they show up here"));
        }
    }

    private static void hint(Renderer2D r, String text, float cx, float cy) {
        r.centeredText(Theme.REGULAR, text, cx, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, cy), Theme.DESCRIPTION_SIZE, Theme.MUTED);
    }

    private static void place(float[] bounds, float x, float y, float w, float h) {
        bounds[0] = x;
        bounds[1] = y;
        bounds[2] = w;
        bounds[3] = h;
    }

    private static boolean inside(float[] b, float mx, float my) {
        return b[2] > 0 && mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3];
    }

    private void chipText(GuiContext context, float[] b, String text, boolean on) {
        boolean hovered = context.isHovered(b[0], b[1], b[2], b[3]);
        int color = on ? Theme.TEXT : hovered ? Theme.LABEL : Theme.MUTED;
        context.renderer.centeredText(Theme.MEDIUM, text, b[0] + b[2] / 2, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, b[1] + b[3] / 2), Theme.LABEL_SIZE, color);
    }

    private void button(GuiContext context, float[] b, String text) {
        boolean hovered = context.isHovered(b[0], b[1], b[2], b[3]);
        float hover = context.animate(hovers.computeIfAbsent("button:" + text, k -> new Animation(0)), hovered ? 1 : 0, 1.3f);
        context.renderer.rect(b[0], b[1], b[2], b[3], b[3] / 2, Color.lerp(0x14FFFFFF, Color.multiplyAlpha(context.theme.accent, 0.4f), hover));
        context.renderer.centeredText(Theme.MEDIUM, text, b[0] + b[2] / 2, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, b[1] + b[3] / 2), Theme.LABEL_SIZE,
            Color.lerp(Theme.LABEL, Theme.TEXT, hover));
    }

    private void renderHeader(GuiContext context, float x, float y, float width) {
        Renderer2D r = context.renderer;
        place(back, 0, 0, 0, 0);
        place(reset, 0, 0, 0, 0);
        if (weapon == null) {
            r.text(Theme.REGULAR, Lang.tr(CherryWeapons.packScanned() ? "Pick a weapon to see its skins" : "Reading the skins of the pack"), x + 2, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, y + CHIP_HEIGHT / 2), Theme.DESCRIPTION_SIZE, Theme.MUTED);
            return;
        }
        String backText = "‹  " + Lang.tr("Weapons");
        place(back, x, y, Theme.MEDIUM.width(backText, Theme.LABEL_SIZE) + 22, CHIP_HEIGHT);
        button(context, back, backText);
        float nameX = back[0] + back[2] + 10;
        r.text(Theme.MEDIUM, CherryWeapons.prettyName(weapon), nameX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, y + CHIP_HEIGHT / 2), Theme.LABEL_SIZE, Theme.TEXT);
        if (WeaponSkins.selected(weapon, team()) != null) {
            String resetText = Lang.tr("Reset");
            float w = Theme.MEDIUM.width(resetText, Theme.LABEL_SIZE) + 22;
            place(reset, x + width - w, y, w, CHIP_HEIGHT);
            button(context, reset, resetText);
            if (context.isHovered(reset[0], reset[1], reset[2], reset[3])) {
                context.tooltip(Lang.tr("Reset"), Lang.format("Back to the default look of the weapon for %s", team().name()));
            }
        }
    }

    private int columns() {
        return weapon == null ? WEAPON_COLUMNS : SKIN_COLUMNS;
    }

    private float cardHeight() {
        return weapon == null ? WEAPON_HEIGHT : SKIN_HEIGHT;
    }

    private void renderGrid(GuiContext context, float appear) {
        Renderer2D r = context.renderer;
        List<String> items = weapon == null ? weapons() : skins();
        int count = items.size();
        int columns = columns();
        float height = cardHeight();
        float cardWidth = (gridWidth - (columns - 1) * 8) / columns;
        int rows = (count + columns - 1) / columns;
        contentHeight = rows * height + Math.max(0, rows - 1) * 8 + 16;
        scrollTarget = Math.clamp(scrollTarget, 0, Math.max(0, contentHeight - viewHeight));
        float scrolled = context.animate(scroll, scrollTarget, 1.1f);
        change += context.delta;

        boolean hoverAllowed = context.hoverAllowed;
        context.hoverAllowed = hoverAllowed && context.mouseY >= gridY && context.mouseY < gridY + viewHeight;
        r.pushClip(gridX - 4, gridY - 4, gridWidth + 8, viewHeight + 4);
        for (int i = 0; i < count; i++) {
            float cardX = gridX + (i % columns) * (cardWidth + 8);
            float cardY = gridY + (i / columns) * (height + 8) - scrolled;
            if (cardY > gridY + viewHeight || cardY + height < gridY) continue;
            float cardAppear = Animation.stagger(Math.min(appear, change * 1.4f), Math.min(i, 12) * 0.03f, 0.45f);
            if (weapon == null) renderWeapon(context, items.get(i), cardX, cardY, cardWidth, cardAppear);
            else renderSkin(context, items.get(i), cardX, cardY, cardWidth, cardAppear);
        }
        r.popClip();
        context.hoverAllowed = hoverAllowed;

        if (count == 0) {
            float cx = gridX + gridWidth / 2;
            float cy = gridY + viewHeight * 0.36f;
            r.centeredText(Theme.MEDIUM, Lang.tr("Nothing found"), cx, Theme.textY(Theme.MEDIUM, Theme.NAME_SIZE, cy), Theme.NAME_SIZE, Theme.LABEL);
            r.centeredText(Theme.REGULAR, Lang.format("No weapon matches \"%s\"", query.trim()), cx, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, cy + 16), Theme.DESCRIPTION_SIZE, Theme.MUTED);
        }

        float overflow = contentHeight - viewHeight;
        if (overflow > 1) {
            float trackHeight = viewHeight - 10;
            float thumbHeight = Math.max(24, trackHeight * viewHeight / contentHeight);
            float thumbY = gridY + (trackHeight - thumbHeight) * (scrolled / overflow);
            r.rect(gridX + gridWidth + 5, thumbY, 2.5f, thumbHeight, 1.25f, 0x33FFFFFF);
        }
    }

    private float beginCard(GuiContext context, String key, float x, float y, float width, float height, float appear, boolean hovered) {
        Renderer2D r = context.renderer;
        float hover = context.animate(hovers.computeIfAbsent(key, k -> new Animation(0)), hovered ? 1 : 0, 1.3f);
        float pop = context.spring(pops.computeIfAbsent(key, k -> new Spring(0)), 0, 420, 14);
        float eased = Animation.easeOutBack(appear);
        r.push();
        float scale = (0.94f + 0.06f * eased) * (1 + pop * 0.04f) * (1 + hover * 0.015f);
        r.translate(x + width / 2, y + height / 2 + (1 - eased) * 10);
        r.scale(scale, scale);
        r.translate(-(x + width / 2), -(y + height / 2));
        r.pushAlpha(Animation.clamp01(appear * 1.8f));
        r.rect(x, y, width, height, 10, Color.lerp(Theme.CARD, 0x12FFFFFF, hover));
        return hover;
    }

    private void endCard(Renderer2D r) {
        r.popAlpha();
        r.pop();
    }

    private void renderWeapon(GuiContext context, String id, float x, float y, float width, float appear) {
        Renderer2D r = context.renderer;
        boolean hovered = context.isHovered(x, y, width, WEAPON_HEIGHT);
        if (hovered) hoveredWeapon = id;
        String skin = WeaponSkins.selected(id, team());
        if (hovered) context.tooltip(CherryWeapons.prettyName(id), Lang.tr("Click to see its skins"));
        float hover = beginCard(context, "weapon:" + id, x, y, width, WEAPON_HEIGHT, appear, hovered);

        float picX = x + 8, picY = y + 8, picWidth = width - 16, picHeight = 46;
        r.rect(picX, picY, picWidth, picHeight, 7, 0x0DFFFFFF);
        Identifier icon = icon(id);
        if (icon != null) {
            AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(icon);
            float aspect = 1;
            try {
                aspect = (float) texture.getTexture().getWidth(0) / Math.max(1, texture.getTexture().getHeight(0));
            } catch (Exception ignored) {
            }
            float h = picHeight - 12, w = h * aspect;
            if (w > picWidth - 12) {
                w = picWidth - 12;
                h = w / aspect;
            }
            r.texture(icon, picX + (picWidth - w) / 2, picY + (picHeight - h) / 2, w, h, 0, Color.lerp(0xD0FFFFFF, 0xFFFFFFFF, hover));
        } else {
            String big = CherryWeapons.prettyName(id).toUpperCase(Locale.ROOT);
            r.centeredText(Theme.MEDIUM, Theme.MEDIUM.trim(big, Theme.NAME_SIZE, picWidth - 8), picX + picWidth / 2, Theme.textY(Theme.MEDIUM, Theme.NAME_SIZE, picY + picHeight / 2), Theme.NAME_SIZE, Theme.LABEL);
        }

        r.text(Theme.MEDIUM, Theme.MEDIUM.trim(CherryWeapons.prettyName(id), Theme.LABEL_SIZE, width - 16), x + 8, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, y + 66), Theme.LABEL_SIZE, Theme.TEXT);
        String status = Lang.tr(WeaponSkins.name(skin));
        r.text(Theme.REGULAR, Theme.REGULAR.trim(status, Theme.HINT_SIZE, width - 16), x + 8, Theme.textY(Theme.REGULAR, Theme.HINT_SIZE, y + 80), Theme.HINT_SIZE,
            skin != null ? Color.lerp(Theme.MUTED, context.theme.accent, 0.8f) : Theme.MUTED);
        endCard(r);
    }

    private @Nullable Identifier icon(String id) {
        if (icons.containsKey(id)) return icons.get(id);
        Identifier icon = Identifier.fromNamespaceAndPath("cstrike", "textures/world/equipment/" + id + ".png");
        if (Minecraft.getInstance().getResourceManager().getResource(icon).isEmpty()) icon = null;
        icons.put(id, icon);
        return icon;
    }

    private void renderSkin(GuiContext context, String skin, float x, float y, float width, float appear) {
        Renderer2D r = context.renderer;
        boolean hovered = context.isHovered(x, y, width, SKIN_HEIGHT);
        if (hovered) hoveredSkin = skin;
        String chosen = WeaponSkins.selected(weapon, team());
        boolean on = DEFAULT.equals(skin) ? chosen == null : skin.equals(chosen);
        String name = DEFAULT.equals(skin) ? Lang.tr("Default") : Lang.tr(WeaponSkins.name(skin));
        if (hovered) context.tooltip(name, Lang.tr(on ? "Worn on this team" : "Click to use it on this team"));
        float hover = beginCard(context, "skin:" + weapon + ":" + skin, x, y, width, SKIN_HEIGHT, appear, hovered);
        float shown = context.animate(picked.computeIfAbsent(weapon + ":" + skin + ":" + team(), k -> new Animation(on ? 1 : 0)), on ? 1 : 0, 1.2f);

        float picX = x + 8, picY = y + 8, picWidth = width - 16, picHeight = 64;
        r.rect(picX, picY, picWidth, picHeight, 7, 0x0DFFFFFF);
        List<String> textures = CherryWeapons.texturesOf(weapon);
        if (!textures.isEmpty()) {
            String texture = textures.getFirst();
            Identifier picture = DEFAULT.equals(skin) ? packTexture(texture)
                : skin.startsWith(WeaponSkins.PACK) ? packTexture(skin.substring(WeaponSkins.PACK.length())) : WeaponSkins.texture(texture, skin);
            if (picture != null) {
                float side = picHeight - 6;
                r.texture(picture, picX + (picWidth - side) / 2, picY + 3, side, side, 0, 0, 1, 1, 0, 0xFFFFFFFF, false);
            } else {
                float spin = (System.nanoTime() % 1_000_000_000L) / 1e9f;
                Icons.arc(r, picX + picWidth / 2, picY + picHeight / 2, 7, spin * 360, spin * 360 + 260, 2, 0x55FFFFFF);
            }
        }

        r.text(Theme.MEDIUM, Theme.MEDIUM.trim(name, Theme.LABEL_SIZE, width - 34), x + 8, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, y + 84), Theme.LABEL_SIZE, Theme.TEXT);
        String kind = DEFAULT.equals(skin) ? Lang.tr("Original") : skin.startsWith(WeaponSkins.PACK)
            ? Lang.tr("Server pack") + " · " + skin.substring(skin.lastIndexOf('/') + 1, Math.min(skin.length(), skin.lastIndexOf('/') + 7))
            : Lang.tr(skin.startsWith(WeaponSkins.BUILTIN) ? "Built in" : "File");
        r.text(Theme.REGULAR, kind, x + 8, Theme.textY(Theme.REGULAR, Theme.HINT_SIZE, y + 99), Theme.HINT_SIZE, Theme.MUTED);

        float badgeX = x + width - 15, badgeY = y + 98;
        r.circle(badgeX, badgeY, 6.5f, Color.lerp(Color.multiplyAlpha(0x1AFFFFFF, 0.6f + hover * 0.4f), context.theme.accent, shown));
        if (shown > 0.01f) Icons.check(r, badgeX, badgeY, 10, shown, context.theme.onAccent());
        endCard(r);
    }

    private static Identifier packTexture(String texture) {
        Identifier id = Identifier.parse(texture);
        return Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/" + id.getPath() + ".png");
    }

    float contentHeight() {
        return contentHeight;
    }

    boolean mouseClicked(GuiContext context, float mx, float my, int button) {
        if (inside(ct, mx, my) || inside(t, mx, my)) {
            team = inside(ct, mx, my) ? WeaponSkins.Team.CT : WeaponSkins.Team.T;
            return true;
        }
        if (inside(folder, mx, my)) {
            WeaponSkins.rescan();
            Path dir = weapon != null ? WeaponSkins.DIR.resolve(weapon) : WeaponSkins.DIR;
            try {
                Files.createDirectories(dir);
                Blaze3D.openPath(dir);
            } catch (Exception ignored) {
            }
            return true;
        }
        if (inside(back, mx, my)) {
            weapon = null;
            scrollTarget = 0;
            change = 0;
            return true;
        }
        if (inside(reset, mx, my) && weapon != null) {
            WeaponSkins.select(weapon, team(), null);
            return true;
        }
        if (mx >= previewX && mx < previewX + PREVIEW_WIDTH && my >= previewY && my < previewY + previewHeight - 96) {
            dragging = true;
            dragLastX = mx;
            yawSpeed = 0;
            return true;
        }

        if (my < gridY || my >= gridY + viewHeight) return false;
        List<String> items = weapon == null ? weapons() : skins();
        int columns = columns();
        float height = cardHeight();
        float cardWidth = (gridWidth - (columns - 1) * 8) / columns;
        float scrolled = scroll.get();
        for (int i = 0; i < items.size(); i++) {
            float cardX = gridX + (i % columns) * (cardWidth + 8);
            float cardY = gridY + (i / columns) * (height + 8) - scrolled;
            if (mx < cardX || mx >= cardX + cardWidth || my < cardY || my >= cardY + height) continue;
            String item = items.get(i);
            if (weapon == null) {
                weapon = item;
                WeaponSkins.rescan();
                scrollTarget = 0;
                change = 0;
                pops.computeIfAbsent("weapon:" + item, k -> new Spring(0)).kick(8);
            } else {
                WeaponSkins.select(weapon, team(), DEFAULT.equals(item) ? null : item);
                pops.computeIfAbsent("skin:" + weapon + ":" + item, k -> new Spring(0)).kick(10);
                if (context.theme.particles) context.particles.burst(cardX + cardWidth - 15, cardY + 98, 6, Particles.Kind.SPARKLE, context.theme.accent, 50);
            }
            return true;
        }
        return false;
    }

    void mouseReleased() {
        dragging = false;
    }

    boolean mouseScrolled(float mx, float my, double amount) {
        if (mx < gridX) return false;
        scrollTarget -= (float) amount * 36;
        return true;
    }
}
