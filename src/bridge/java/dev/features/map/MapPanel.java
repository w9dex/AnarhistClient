package dev.features.map;

import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Icons;
import dev.ui.kit.Keys;
import dev.ui.kit.Lang;
import dev.ui.kit.Particles;
import dev.ui.kit.Spring;
import dev.ui.kit.TextField;
import dev.ui.kit.TextSwap;
import dev.ui.kit.Theme;
import com.mojang.blaze3d.platform.InputConstants;
import dev.features.map.Gps;
import dev.core.config.Profile;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import dev.features.map.Waypoints;
import dev.features.map.Waypoints.Kind;
import dev.features.map.Waypoints.Point;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class MapPanel {
    static final float SIDEBAR = 63;
    static final float MAIN = 665;
    static final float WIDTH = SIDEBAR + MAIN;
    static final float HEIGHT = 491;
    private static final float RADIUS = 15;
    private static final float[] ICON_TABS = { 190, 236 };
    private static final float ICON_MODULES = 300;
    private static final float AVATAR_Y = 459;
    private static final String[][] TAB_TIPS = {
        { "Map", "Every point of this world" },
        { "Deaths", "Where you died lately" },
    };

    private static final float MAP_X = 24;
    private static final float MAP_Y = 84;
    private static final float MAP = 300;
    private static final float MAP_RADIUS = 14;
    private static final float VISIBLE = 150;
    private static final float INFO_Y = MAP_Y + MAP + 14;
    private static final float INFO_HEIGHT = 32;
    private static final int[] ZOOMS = { 1, 2, 4 };

    private static final float LIST_X = MAP_X + MAP + 20;
    private static final float LIST_WIDTH = MAIN - LIST_X - 24;
    private static final float LIST_TOP = 84;
    private static final float LIST_BOTTOM = HEIGHT - 24;
    private static final float ROW = 48;
    private static final float ROW_BOX = 42;

    private static final float PILL_Y = 25;
    private static final float PILL_HEIGHT = 32;
    private static final float ADD_WIDTH = 150;
    private static final float ADD_X = MAIN - 24 - ADD_WIDTH;
    private static final float CLEAR_X = ADD_X - 8 - PILL_HEIGHT;

    private static final int RED = 0xFFFF4D5E;
    private static final long CONFIRM_MS = 3000;

    static final int NONE = 0;
    static final int HANDLED = 1;
    static final int BACK = 2;
    static final int DRAG = 3;

    static final int ALL = 0;
    static final int DEATHS = 1;

    private static final int BUTTONS = 7;
    private static final int B_BACK = 0;
    private static final int B_TAB = 1;
    private static final int B_ADD = 3;
    private static final int B_CLEAR = 4;
    private static final int B_ZOOM_OUT = 5;
    private static final int B_ZOOM_IN = 6;

    private static final int PART_ROW = 0;
    private static final int PART_GO = 1;
    private static final int PART_RENAME = 2;
    private static final int PART_DELETE = 3;

    private static final class Row {
        final Animation hover = new Animation(0);
        final Animation born = new Animation(0);
        final Animation selected = new Animation(0);
        final Animation active = new Animation(0);
        final Animation asking = new Animation(0);
        final Animation dot = new Animation(0);
        final Animation[] parts = { new Animation(0), new Animation(0), new Animation(0) };
        final Spring pop = new Spring(0);
        final TextSwap sub = new TextSwap();
    }

    private final Animation[] hovers = new Animation[BUTTONS];
    private final Spring[] presses = new Spring[BUTTONS];
    private final Animation[] pages = { new Animation(1), new Animation(0) };
    private final Animation clearShown = new Animation(0);
    private final Animation scrollShown = new Animation(0);
    private final Animation loading = new Animation(1);
    private final Spring blob = new Spring(ICON_TABS[0]);
    private final Spring iconBounce = new Spring(0);
    private final Spring zoomFx = new Spring(1);
    private final Spring nudge = new Spring(0);
    private final TextSwap subtitle = new TextSwap();
    private final TextSwap zoomText = new TextSwap();
    private final MapImage image = new MapImage();
    private final Map<Point, Row> rows = new IdentityHashMap<>();
    private final List<Point> visible = new ArrayList<>();
    private int tab = ALL;
    private int lastTab = ALL;
    private int zoom;
    private float scroll;
    private Point selected;
    private Point hoveredDot;
    private Point pendingDelete;
    private long pendingAt;
    private Point renaming;
    private TextField field;
    private float x;
    private float y;

    public MapPanel() {
        for (int i = 0; i < BUTTONS; i++) {
            hovers[i] = new Animation(0);
            presses[i] = new Spring(0);
        }
    }

    float x() {
        return x;
    }

    float y() {
        return y;
    }

    boolean isOver(float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + WIDTH && mouseY >= y && mouseY < y + HEIGHT;
    }

    public void popIcon() {
        iconBounce.set(0);
        iconBounce.kick(10);
    }

    private Row row(Point point) {
        return rows.computeIfAbsent(point, p -> new Row());
    }

    private static String dimension() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? "" : mc.level.dimension().identifier().toString();
    }

    private static String dimensionName(String id) {
        if (id.equals(Level.OVERWORLD.identifier().toString())) return Lang.tr("Overworld");
        if (id.equals(Level.NETHER.identifier().toString())) return Lang.tr("Nether");
        if (id.equals(Level.END.identifier().toString())) return Lang.tr("End");
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1) : id;
    }

    private void refreshVisible() {
        visible.clear();
        List<Point> all = Waypoints.list();
        if (tab == ALL) {
            for (Point p : all) if (p.kind == Kind.USER) visible.add(p);
        }
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).kind == Kind.DEATH) visible.add(all.get(i));
        }
        if (selected != null && !all.contains(selected)) selected = null;
        if (renaming != null && !all.contains(renaming)) stopRenaming(false);
        rows.keySet().retainAll(all);
    }

    private static int deaths() {
        int count = 0;
        for (Point p : Waypoints.list()) if (p.kind == Kind.DEATH) count++;
        return count;
    }

    private static boolean isTarget(Point point) {
        Gps gps = Gps.get();
        Vec3 target = gps == null ? null : gps.target();
        if (target == null || !point.dimension.equals(dimension())) return false;
        return Math.abs(target.x - (point.x + 0.5)) < 0.6 && Math.abs(target.z - (point.z + 0.5)) < 0.6 && point.name.equals(gps.label());
    }

    private static int distance(LocalPlayer player, Point point) {
        double dx = point.x + 0.5 - player.getX();
        double dy = point.y - player.getY();
        double dz = point.z + 0.5 - player.getZ();
        return (int) Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz));
    }

    private static float partial() {
        return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
    }

    public void render(GuiContext context, float x, float y, float appear, float fade) {
        this.x = x;
        this.y = y;
        Renderer2D r = context.renderer;
        Theme theme = context.theme;
        if (pendingDelete != null && System.currentTimeMillis() - pendingAt > CONFIRM_MS) pendingDelete = null;
        refreshVisible();
        int hovered = context.hoverAllowed ? buttonAt(context.mouseX, context.mouseY) : -1;

        r.outerShadow(x, y, WIDTH, HEIGHT, RADIUS, Theme.GLASS_SHADOW_SIZE, Theme.GLASS_SHADOW);
        if (theme.glass && fade > 0.02f) r.blur(x, y, SIDEBAR + RADIUS, HEIGHT, RADIUS, Theme.GLASS_BLUR * fade);

        renderMain(context, r, theme, appear, hovered);

        int sidebar = theme.glass ? Theme.GLASS : 0xFF0B0B0D;
        r.rect(x, y, SIDEBAR, HEIGHT, RADIUS, 0, 0, RADIUS, sidebar);
        renderSidebar(context, r, appear, hovered);
    }

    private void renderSidebar(GuiContext context, Renderer2D r, float appear, int hovered) {
        float logoIn = Animation.easeOutBack(Animation.stagger(appear, 0.05f, 0.6f));
        r.push();
        float logoX = x + 32;
        float logoY = y + 33;
        r.translate(logoX, logoY);
        r.scale(logoIn, logoIn);
        r.translate(-logoX, -logoY);
        Icons.logo(r, logoX, logoY, 20, Color.WHITE);
        r.pop();

        float centerX = x + SIDEBAR / 2;
        float bounce = context.spring(iconBounce, 0, 420, 14);
        float blobY = context.spring(blob, ICON_TABS[tab], 260, 22);
        float stretch = Math.min(Math.abs(blob.velocity()) * 0.02f, 10);
        float blobIn = Animation.easeOutBack(Animation.stagger(appear, 0.1f, 0.5f));
        if (blobIn > 0.01f) r.rect(centerX - 18 * blobIn, y + blobY - 18 * blobIn - stretch / 2, 36 * blobIn, 36 * blobIn + stretch, 11, 0x14FFFFFF);
        for (int i = 0; i < ICON_TABS.length; i++) {
            int index = B_TAB + i;
            float iconY = y + ICON_TABS[i];
            float in = Animation.easeOutBack(Animation.stagger(appear, 0.12f + i * 0.05f, 0.5f));
            float hover = context.animate(hovers[index], hovered == index ? 1 : 0, 1.3f);
            float press = context.spring(presses[index], 0, 600, 14);
            float selectedTab = Animation.clamp01(1 - Math.abs(blobY - ICON_TABS[i]) / 46);
            float tilt = i == tab ? bounce : 0;
            float size = 13 * in * (1 + hover * 0.1f - press * 0.08f + tilt * 0.05f);
            if (size < 0.01f) continue;
            int color = Theme.icon(Color.withAlpha(Color.WHITE, 0.42f + 0.58f * Math.max(selectedTab, hover * 0.8f)));
            r.push();
            r.rotate(tilt * 2.5f, centerX, iconY);
            r.icon(i == ALL ? IconFont.FILL_COMPASS : IconFont.HEART_FILLED, centerX, iconY, size, color);
            r.pop();
            if (hovered == index) context.tooltip(Lang.tr(TAB_TIPS[i][0]), Lang.tr(TAB_TIPS[i][1]));
        }
        float lineIn = Animation.easeOutCubic(Animation.stagger(appear, 0.25f, 0.5f));
        r.rect(centerX - 10 * lineIn, y + (ICON_TABS[1] + ICON_MODULES) / 2, 20 * lineIn, 1, 0.5f, 0x14FFFFFF);

        float hover = context.animate(hovers[B_BACK], hovered == B_BACK ? 1 : 0, 1.3f);
        float press = context.spring(presses[B_BACK], 0, 600, 14);
        float modulesIn = Animation.easeOutBack(Animation.stagger(appear, 0.18f, 0.5f));
        float size = 13 * modulesIn * (1 + hover * 0.1f - press * 0.08f);
        if (size > 0.01f) Icons.grid(r, centerX, y + ICON_MODULES, size * 0.85f, Theme.icon(Color.withAlpha(Color.WHITE, 0.42f + 0.45f * hover)));
        if (hovered == B_BACK) context.tooltip(Lang.tr("Modules"), Lang.tr("Back to the menu, or swipe up outside the window"));

        float avatarIn = Animation.easeOutBack(Animation.stagger(appear, 0.3f, 0.6f));
        float radius = 16 * avatarIn;
        if (radius > 0.1f) {
            r.texture(Profile.get().avatar(), centerX - radius, y + AVATAR_Y - radius, radius * 2, radius * 2, radius, Color.WHITE);
            r.circleOutline(centerX, y + AVATAR_Y, radius, 1, 0x1FFFFFFF);
        }
    }

    private void renderMain(GuiContext context, Renderer2D r, Theme theme, float appear, int hovered) {
        float mainX = x + SIDEBAR;
        r.rect(mainX - 1, y, MAIN + 1, HEIGHT, 0, RADIUS, RADIUS, 0, Color.BLACK);
        r.pushClip(mainX, y, MAIN, HEIGHT, 0, RADIUS, RADIUS, 0);

        renderHeader(context, r, theme, appear, hovered);
        renderMap(context, r, theme, appear);
        renderInfo(context, r, appear, hovered);

        int direction = Integer.compare(tab, lastTab);
        for (int i = 0; i < pages.length; i++) context.animate(pages[i], i == tab ? 1 : 0, 0.9f);
        float ease = Animation.easeOutCubic(pages[tab].get());
        float pageAppear = Math.min(appear, 0.3f + 0.7f * pages[tab].get());
        r.pushAlpha(ease);
        r.push();
        r.translate(0, (1 - ease) * 26 * direction);
        renderList(context, r, theme, pageAppear);
        r.pop();
        r.popAlpha();
        r.popClip();
    }

    private void renderHeader(GuiContext context, Renderer2D r, Theme theme, float appear, int hovered) {
        float headerIn = Animation.easeOutCubic(Animation.stagger(appear, 0.15f, 0.5f));
        r.pushAlpha(headerIn);
        r.push();
        r.translate(0, (1 - headerIn) * -8);
        float textX = x + SIDEBAR + 24;
        r.text(Theme.BOLD, Lang.tr(tab == ALL ? "Map" : "Deaths"), textX, Theme.baseline(Theme.BOLD, Theme.TITLE_SIZE, y + 39.4f), Theme.TITLE_SIZE, Theme.TEXT);
        String sub = Minecraft.getInstance().level == null ? Lang.tr("Join a world to see the map")
            : Lang.format(tab == ALL ? "%s · points: %d" : "%s · deaths: %d", dimensionName(dimension()), visible.size());
        subtitle.draw(r, Theme.REGULAR, sub, textX, Theme.baseline(Theme.REGULAR, Theme.SUBTITLE_SIZE, y + 55.5f), Theme.SUBTITLE_SIZE, Theme.MUTED, 0, context.delta);

        float pillX = x + SIDEBAR + ADD_X;
        float pillY = y + PILL_Y;
        float hover = context.animate(hovers[B_ADD], hovered == B_ADD ? 1 : 0, 1.3f);
        float press = context.spring(presses[B_ADD], 0, 600, 14);
        float pcx = pillX + ADD_WIDTH / 2;
        float pcy = pillY + PILL_HEIGHT / 2;
        r.push();
        float ps = 1 - press * 0.04f;
        r.translate(pcx, pcy);
        r.scale(ps, ps);
        r.translate(-pcx, -pcy);
        r.rect(pillX, pillY, ADD_WIDTH, PILL_HEIGHT, PILL_HEIGHT / 2, Color.lerp(Theme.FIELD, 0x12FFFFFF, hover * 0.6f));
        if (hover > 0.01f) r.outline(pillX, pillY, ADD_WIDTH, PILL_HEIGHT, PILL_HEIGHT / 2, 1, Color.multiplyAlpha(theme.accent, 0.3f * hover));
        r.push();
        r.rotate(press * 90, pillX + 18, pcy);
        Icons.plus(r, pillX + 18, pcy, 8, Color.lerp(Theme.MUTED, theme.accent, hover));
        r.pop();
        r.text(Theme.REGULAR, Lang.tr("Add point here"), pillX + 32, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, pcy), Theme.LABEL_SIZE, Color.lerp(Theme.MUTED, Theme.TEXT, hover));
        r.pop();
        if (hovered == B_ADD) context.tooltip(Lang.tr("Add point here"), Lang.tr("Saves where you stand, the name can be changed later"));

        int deaths = deaths();
        float shown = context.animate(clearShown, deaths > 0 ? 1 : 0, 1.1f);
        if (shown > 0.01f) {
            float size = PILL_HEIGHT * Animation.easeOutBack(shown);
            float ch = context.animate(hovers[B_CLEAR], hovered == B_CLEAR ? 1 : 0, 1.3f);
            float cp = context.spring(presses[B_CLEAR], 0, 420, 13);
            float cx = x + SIDEBAR + CLEAR_X + PILL_HEIGHT / 2;
            r.pushAlpha(shown);
            r.circle(cx, pcy, size / 2 * (1 - cp * 0.06f), Color.lerp(Theme.FIELD, 0x12FFFFFF, ch * 0.6f));
            if (ch > 0.01f) r.circle(cx, pcy, 9 + 2 * ch, Color.multiplyAlpha(RED, 0.12f * ch));
            r.push();
            r.rotate(cp * 90, cx, pcy);
            Icons.cross(r, cx, pcy, 7 * size / PILL_HEIGHT, Color.lerp(Theme.MUTED, RED, ch));
            r.pop();
            r.popAlpha();
            if (hovered == B_CLEAR) context.tooltip(Lang.tr("Clear deaths"), Lang.format("Removes the %d death points of this world", deaths));
        }
        r.pop();
        r.popAlpha();
    }

    private void renderMap(GuiContext context, Renderer2D r, Theme theme, float appear) {
        float in = Animation.easeOutBack(Animation.stagger(appear, 0.1f, 0.6f));
        float alpha = Animation.clamp01(Animation.stagger(appear, 0.1f, 0.4f) * 1.5f);
        float mapX = x + SIDEBAR + MAP_X;
        float mapY = y + MAP_Y;
        float cx = mapX + MAP / 2;
        float cy = mapY + MAP / 2;
        hoveredDot = null;

        r.push();
        float s = 0.94f + 0.06f * in;
        r.translate(cx, cy);
        r.scale(s, s);
        r.translate(-cx, -cy);
        r.pushAlpha(alpha);
        r.shadow(mapX + 8, mapY + 16, MAP - 16, MAP - 8, MAP_RADIUS, 34, Color.withAlpha(Color.BLACK, 0.6f));

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Identifier texture = image.update(mc);
        if (player != null && texture != null && image.scale() != ZOOMS[zoom]) image.setScale(ZOOMS[zoom], player.getBlockX(), player.getBlockZ());
        if (player == null || texture == null) {
            r.rect(mapX, mapY, MAP, MAP, MAP_RADIUS, 0xFF0C0C0E);
            r.outline(mapX, mapY, MAP, MAP, MAP_RADIUS, 1, Theme.CARD_BORDER);
            r.icon(IconFont.FILL_COMPASS, cx, cy - 10, 26, Theme.MUTED);
            r.centeredText(Theme.REGULAR, Lang.tr("No world"), cx, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, cy + 22), Theme.LABEL_SIZE, Theme.MUTED);
            r.popAlpha();
            r.pop();
            return;
        }

        float f = Math.clamp(context.spring(zoomFx, 1, 260, 20), 0.6f, 1.1f);
        int scale = image.scale();
        Vec3 position = player.getPosition(partial());
        float pu = MapImage.SIZE / 2f + (float) (position.x - image.originX()) / scale;
        float pv = MapImage.SIZE / 2f + (float) (position.z - image.originZ()) / scale;
        float half = VISIBLE / 2 * f;
        r.texture(texture, mapX, mapY, MAP, MAP, (pu - half) / MapImage.SIZE, (pv - half) / MapImage.SIZE,
            (pu + half) / MapImage.SIZE, (pv + half) / MapImage.SIZE, MAP_RADIUS, Color.WHITE, false);
        r.verticalGradient(mapX, mapY, MAP, 40, MAP_RADIUS, 0x66000000, 0x00000000);
        r.verticalGradient(mapX, mapY + MAP - 40, MAP, 40, MAP_RADIUS, 0x00000000, 0x66000000);
        r.outline(mapX, mapY, MAP, MAP, MAP_RADIUS, 1, Theme.CARD_BORDER);

        float fill = context.animate(loading, image.progress() < 0.98f ? 1 : 0, 1.2f);
        if (fill > 0.01f) {
            r.pushAlpha(fill);
            float barW = 80;
            r.rect(cx - barW / 2, mapY + MAP - 16, barW, 3, 1.5f, 0x26FFFFFF);
            r.rect(cx - barW / 2, mapY + MAP - 16, Math.max(3, barW * image.progress()), 3, 1.5f, theme.accent);
            r.popAlpha();
        }

        r.circle(cx, mapY + 16, 9, 0x99000000);
        r.centeredText(Theme.BOLD, Lang.tr("N"), cx, Theme.textY(Theme.BOLD, 9, mapY + 16), 9, Theme.TEXT_80);

        float perBlock = MAP / 2 / half / scale;
        renderDots(context, r, theme, player, position, cx, cy, mapX, mapY, perBlock);
        renderPlayer(context, r, theme, player, cx, cy);
        r.popAlpha();
        r.pop();
    }

    private void renderDots(GuiContext context, Renderer2D r, Theme theme, LocalPlayer player, Vec3 position, float cx, float cy,
                            float mapX, float mapY, float perBlock) {
        String dim = dimension();
        float inset = 8;
        boolean overMap = context.hoverAllowed && context.isHovered(mapX, mapY, MAP, MAP);
        float best = 9;
        for (Point p : visible) {
            if (!p.dimension.equals(dim) || !overMap) continue;
            float sx = cx + (float) (p.x + 0.5 - position.x) * perBlock;
            float sy = cy + (float) (p.z + 0.5 - position.z) * perBlock;
            sx = Math.clamp(sx, mapX + inset, mapX + MAP - inset);
            sy = Math.clamp(sy, mapY + inset, mapY + MAP - inset);
            float d = (float) Math.hypot(context.mouseX - sx, context.mouseY - sy);
            if (d < best) {
                best = d;
                hoveredDot = p;
            }
        }
        for (Point p : visible) {
            if (!p.dimension.equals(dim)) continue;
            Row row = row(p);
            float sx = cx + (float) (p.x + 0.5 - position.x) * perBlock;
            float sy = cy + (float) (p.z + 0.5 - position.z) * perBlock;
            boolean outside = sx < mapX + inset || sx > mapX + MAP - inset || sy < mapY + inset || sy > mapY + MAP - inset;
            sx = Math.clamp(sx, mapX + inset, mapX + MAP - inset);
            sy = Math.clamp(sy, mapY + inset, mapY + MAP - inset);
            float h = context.animate(row.dot, hoveredDot == p ? 1 : 0, 1.5f);
            float sel = row.selected.get();
            float pop = row.pop.get();
            boolean death = p.kind == Kind.DEATH;
            int color = death ? RED : theme.accent;
            float radius = (outside ? 3 : 4.5f) * (1 + h * 0.3f + pop * 0.04f);
            r.pushAlpha(outside ? 0.6f : 1);
            if (isTarget(p)) {
                float t = (float) ((context.time * 0.8f) % 1.0);
                r.circleOutline(sx, sy, radius + 3 + t * 10, 1.2f, Color.multiplyAlpha(color, 0.6f * (1 - t)));
                r.circle(sx, sy, radius + 3, Color.multiplyAlpha(color, 0.22f));
            }
            if (sel > 0.01f) r.circleOutline(sx, sy, radius + 3 * sel, 1.2f, Color.multiplyAlpha(Color.WHITE, 0.8f * sel));
            r.circle(sx, sy, radius + 1.5f, 0xCC000000);
            r.circle(sx, sy, radius, color);
            if (death && !outside) Icons.cross(r, sx, sy, radius * 1.1f, 0xFF000000);
            r.popAlpha();
            if (hoveredDot == p) {
                int d = distance(player, p);
                context.tooltip(p.name, Lang.format("%d blocks · click to find it in the list", d));
            }
        }
    }

    private void renderPlayer(GuiContext context, Renderer2D r, Theme theme, LocalPlayer player, float cx, float cy) {
        float yaw = player.getViewYRot(partial());
        float breath = 0.5f + 0.5f * (float) Math.sin(context.time * 3);
        r.circle(cx, cy, 11 + breath * 2, Color.multiplyAlpha(theme.accent, 0.16f));
        r.circle(cx, cy, 8.5f, 0xE6000000);
        r.push();
        r.rotate(yaw + 90, cx, cy);
        Icons.arrow(r, cx, cy, 11, false, theme.accent);
        r.pop();
    }

    private void renderInfo(GuiContext context, Renderer2D r, float appear, int hovered) {
        float in = Animation.easeOutCubic(Animation.stagger(appear, 0.25f, 0.5f));
        if (in <= 0.01f) return;
        float pillX = x + SIDEBAR + MAP_X;
        float pillY = y + INFO_Y + (1 - in) * 8;
        float centerY = pillY + INFO_HEIGHT / 2;
        r.pushAlpha(in);
        r.rect(pillX, pillY, MAP, INFO_HEIGHT, INFO_HEIGHT / 2, Theme.FIELD);
        LocalPlayer player = Minecraft.getInstance().player;
        String where = player == null ? Lang.tr("No world") : String.format(Locale.ROOT, "X %d  Y %d  Z %d", player.getBlockX(), player.getBlockY(), player.getBlockZ());
        r.text(Theme.MEDIUM, where, pillX + 16, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, centerY), Theme.LABEL_SIZE, Theme.LABEL);

        zoomText.update("1:" + ZOOMS[zoom], context.delta);
        float labelX = pillX + MAP - 56;
        zoomText.draw(r, Theme.MEDIUM, labelX, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE + 1, centerY), Theme.HINT_SIZE + 1, Theme.MUTED, 1);
        for (int i = B_ZOOM_OUT; i <= B_ZOOM_IN; i++) {
            float h = context.animate(hovers[i], hovered == i ? 1 : 0, 1.4f);
            float press = context.spring(presses[i], 0, 600, 14);
            float bx = x + zoomButtonX(i);
            boolean enabled = i == B_ZOOM_OUT ? zoom < ZOOMS.length - 1 : zoom > 0;
            float radius = 10 * (1 + h * 0.06f - press * 0.1f);
            r.circle(bx, centerY, radius, Color.lerp(0x0AFFFFFF, 0x26FFFFFF, enabled ? h : 0));
            int color = Color.multiplyAlpha(Color.lerp(Theme.LABEL, Theme.TEXT, h), enabled ? 1 : 0.4f);
            if (i == B_ZOOM_OUT) Icons.minus(r, bx, centerY, 6, color);
            else Icons.plus(r, bx, centerY, 6, color);
        }
        if (hovered == B_ZOOM_OUT || hovered == B_ZOOM_IN) {
            context.tooltip(Lang.tr("Zoom"), Lang.format("%d blocks per pixel, the wheel over the map works too", ZOOMS[zoom]));
        }
        r.popAlpha();
    }

    private static float zoomButtonX(int index) {
        return SIDEBAR + MAP_X + MAP - (index == B_ZOOM_OUT ? 41 : 17);
    }

    private void renderList(GuiContext context, Renderer2D r, Theme theme, float appear) {
        float left = x + SIDEBAR + LIST_X;
        float top = y + LIST_TOP;
        float bottom = y + LIST_BOTTOM;
        LocalPlayer player = Minecraft.getInstance().player;

        if (visible.isEmpty()) {
            float in = Animation.easeOutCubic(Animation.stagger(appear, 0.2f, 0.5f));
            r.pushAlpha(in);
            float cx = left + LIST_WIDTH / 2;
            float cy = top + (bottom - top) / 2 - 20 + (1 - in) * 8;
            r.icon(tab == ALL ? IconFont.FILL_COMPASS : IconFont.HEART_FILLED, cx, cy - 22, 26, Theme.MUTED);
            r.centeredText(Theme.BOLD, Lang.tr(tab == ALL ? "No points yet" : "No deaths here"), cx, Theme.textY(Theme.BOLD, 13, cy + 10), 13, Theme.TEXT);
            r.centeredText(Theme.REGULAR, Lang.tr(tab == ALL ? "Add one with the pill above" : "Death Info adds one every time you die"), cx,
                Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, cy + 28), Theme.LABEL_SIZE, Theme.MUTED);
            r.popAlpha();
            return;
        }

        float overflow = Math.max(0, visible.size() * ROW - (bottom - top) - (ROW - ROW_BOX));
        scroll = Math.clamp(scroll, 0, overflow);
        float offset = context.animate(scrollShown, scroll, 1.5f);
        float shake = context.spring(nudge, 0, 900, 12);
        String dim = dimension();
        float yaw = player == null ? 0 : player.getViewYRot(partial());
        r.pushClip(left - 6, top - 4, LIST_WIDTH + 12, bottom - top + 8);
        for (int i = 0; i < visible.size(); i++) {
            Point p = visible.get(i);
            Row row = row(p);
            float rowY = top + i * ROW - offset;
            float born = context.animate(row.born, 1, 1.2f);
            if (rowY + ROW < top || rowY > bottom) continue;
            float rowIn = Animation.easeOutCubic(Math.min(Animation.stagger(appear, 0.2f + Math.min(i, 10) * 0.035f, 0.4f), born));
            boolean over = context.hoverAllowed && context.isHovered(left, rowY, LIST_WIDTH, ROW_BOX) && context.mouseY >= top && context.mouseY < bottom;
            float h = context.animate(row.hover, over || hoveredDot == p ? 1 : 0, 1.4f);
            float sel = context.animate(row.selected, selected == p ? 1 : 0, 1.3f);
            boolean target = isTarget(p);
            float act = context.animate(row.active, target ? 1 : 0, 1.2f);
            boolean confirming = pendingDelete == p;
            float asking = context.animate(row.asking, confirming ? 1 : 0, 1.5f);
            float pop = context.spring(row.pop, 0, 500, 14);
            boolean here = p.dimension.equals(dim);
            boolean death = p.kind == Kind.DEATH;
            int kindColor = death ? RED : theme.accent;

            r.pushAlpha(rowIn);
            r.push();
            float rcx = left + LIST_WIDTH / 2;
            float rcy = rowY + ROW_BOX / 2;
            float rs = 1 + pop * 0.012f;
            r.translate((1 - rowIn) * 12 + (confirming ? shake : 0), 0);
            r.translate(rcx, rcy);
            r.scale(rs, rs);
            r.translate(-rcx, -rcy);
            r.rect(left, rowY, LIST_WIDTH, ROW_BOX, 10, Color.lerp(0xFF0E0E10, 0xFF17171A, h));
            if (act > 0.01f) {
                r.rect(left, rowY, LIST_WIDTH, ROW_BOX, 10, Color.multiplyAlpha(theme.accent, 0.07f * act));
                r.rect(left, rowY + 10, 3 * act, ROW_BOX - 20, 1.5f, theme.accent);
            }
            if (asking > 0.01f) r.rect(left, rowY, LIST_WIDTH, ROW_BOX, 10, Color.multiplyAlpha(Theme.ERROR, 0.10f * asking));
            if (sel > 0.01f) r.outline(left, rowY, LIST_WIDTH, ROW_BOX, 10, 1, Color.multiplyAlpha(kindColor, 0.45f * sel));

            float bx = left + 21;
            r.circle(bx, rcy, 12, Color.multiplyAlpha(kindColor, 0.16f + 0.08f * h));
            if (death) Icons.cross(r, bx, rcy, 7, kindColor);
            else {
                r.circleOutline(bx, rcy, 5.5f, 1.3f, kindColor);
                r.circle(bx, rcy, 2.5f * (1 + pop * 0.2f), kindColor);
            }

            float right = left + LIST_WIDTH - 6;
            float textX = left + 40;
            float textRight = right - 4 - (h > 0.01f ? 104 * h : 0) - 22 * (1 - h);
            if (renaming == p && field != null) {
                field.render(context, r, textX - 4, rowY + 7, right - 60 - (textX - 4), ROW_BOX - 14);
            } else {
                String name = Theme.MEDIUM.trim(p.name, Theme.LABEL_SIZE, textRight - textX);
                if (name.length() < p.name.length()) name = name.stripTrailing() + "…";
                r.text(Theme.MEDIUM, name, textX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, rcy - 7), Theme.LABEL_SIZE, Color.lerp(Theme.LABEL, Theme.TEXT, Math.max(h, act)));
                String sub;
                if (confirming) sub = Lang.tr("Click again to delete");
                else if (player == null) sub = String.format(Locale.ROOT, "%d %d %d", p.x, p.y, p.z);
                else if (!here) sub = Lang.format("%s · %d %d %d", dimensionName(p.dimension), p.x, p.y, p.z);
                else if (target) sub = Lang.format("Navigating · %d blocks", distance(player, p));
                else sub = Lang.format("%d blocks · %d %d %d", distance(player, p), p.x, p.y, p.z);
                sub = Theme.REGULAR.trim(sub, Theme.DESCRIPTION_SIZE, textRight - textX);
                row.sub.update(sub, context.delta);
                row.sub.draw(r, Theme.REGULAR, textX, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, rcy + 8), Theme.DESCRIPTION_SIZE,
                    confirming ? Theme.ERROR : act > 0.5f ? Color.multiplyAlpha(theme.accent, 0.9f) : Theme.MUTED, 0);
            }

            if (here && player != null && h < 0.99f && renaming != p) {
                double dx = p.x + 0.5 - player.getX();
                double dz = p.z + 0.5 - player.getZ();
                float bearing = (float) Math.toDegrees(Math.atan2(-dx, dz));
                float relative = Mth.wrapDegrees(bearing - yaw);
                float ax = right - 14;
                r.pushAlpha(1 - h);
                r.push();
                r.rotate(relative - 90, ax, rcy);
                Icons.arrow(r, ax, rcy, 10, false, Color.lerp(Theme.MUTED, kindColor, act));
                r.pop();
                r.popAlpha();
            }

            if (h > 0.01f && renaming != p) renderRowButtons(context, r, theme, p, row, h, right, rcy, here, target, confirming);
            r.pop();
            r.popAlpha();
        }
        r.popClip();
    }

    private void renderRowButtons(GuiContext context, Renderer2D r, Theme theme, Point p, Row row, float h, float right, float cy,
                                  boolean here, boolean target, boolean confirming) {
        int part = context.hoverAllowed ? partAt(p, context.mouseX, context.mouseY) : -1;
        float slide = (1 - h) * 10;
        r.pushAlpha(h);
        r.push();
        r.translate(slide, 0);

        float goHover = context.animate(row.parts[0], part == PART_GO ? 1 : 0, 1.5f);
        float goX = right - 98;
        float goW = 46;
        int goFill = here ? Color.lerp(Color.multiplyAlpha(theme.accent, target ? 0.25f : 0.85f), target ? Color.multiplyAlpha(theme.accent, 0.4f) : theme.accent, goHover) : 0x14FFFFFF;
        r.rect(goX, cy - 12, goW, 24, 12, goFill);
        int goText = !here ? Theme.MUTED : target ? Theme.TEXT : theme.onAccent();
        r.centeredText(Theme.MEDIUM, Lang.tr(target ? "Stop" : "Go"), goX + goW / 2, Theme.textY(Theme.MEDIUM, Theme.DESCRIPTION_SIZE, cy), Theme.DESCRIPTION_SIZE, goText);
        if (part == PART_GO) {
            if (!here) context.tooltip(Lang.tr("Go"), Lang.format("The point is in the %s", dimensionName(p.dimension)));
            else context.tooltip(Lang.tr(target ? "Stop" : "Go"), Lang.tr(target ? "Takes the GPS mark away" : "Puts the GPS mark on this point"));
        }

        float editHover = context.animate(row.parts[1], part == PART_RENAME ? 1 : 0, 1.5f);
        float ex = right - 41;
        r.circle(ex, cy, 11 * (1 + editHover * 0.06f), Color.lerp(0x0AFFFFFF, 0x26FFFFFF, editHover));
        int pen = Color.lerp(Theme.LABEL, Theme.TEXT, editHover);
        r.line(ex - 3.2f, cy + 3.2f, ex + 2.6f, cy - 2.6f, 2, pen);
        r.line(ex - 4.2f, cy + 4.6f, ex - 2.4f, cy + 4.6f, 1.2f, pen);
        if (part == PART_RENAME) context.tooltip(Lang.tr("Rename"), Lang.tr("Enter saves, Escape cancels"));

        float delHover = context.animate(row.parts[2], part == PART_DELETE ? 1 : 0, 1.5f);
        float dx = right - 15;
        int delFill = confirming ? Color.multiplyAlpha(Theme.ERROR, 0.35f + 0.25f * delHover) : Color.lerp(0x0AFFFFFF, Color.multiplyAlpha(Theme.ERROR, 0.22f), delHover);
        r.circle(dx, cy, 11 * (1 + delHover * 0.06f), delFill);
        r.push();
        r.rotate(confirming ? 90 : 0, dx, cy);
        Icons.cross(r, dx, cy, 6, confirming ? Theme.TEXT : Color.lerp(Theme.LABEL, Theme.ERROR, delHover));
        r.pop();
        if (part == PART_DELETE) context.tooltip(Lang.tr("Delete"), Lang.tr(confirming ? "Click again to delete" : "Asks once more before it goes"));

        r.pop();
        r.popAlpha();
    }

    private int buttonAt(float mouseX, float mouseY) {
        float centerX = x + SIDEBAR / 2;
        if (Math.hypot(mouseX - centerX, mouseY - (y + ICON_MODULES)) <= 19) return B_BACK;
        for (int i = 0; i < ICON_TABS.length; i++) {
            if (Math.hypot(mouseX - centerX, mouseY - (y + ICON_TABS[i])) <= 19) return B_TAB + i;
        }
        float pillX = x + SIDEBAR + ADD_X;
        if (mouseX >= pillX && mouseX < pillX + ADD_WIDTH && mouseY >= y + PILL_Y && mouseY < y + PILL_Y + PILL_HEIGHT) return B_ADD;
        if (clearShown.get() > 0.5f && Math.hypot(mouseX - (x + SIDEBAR + CLEAR_X + PILL_HEIGHT / 2), mouseY - (y + PILL_Y + PILL_HEIGHT / 2)) <= PILL_HEIGHT / 2) return B_CLEAR;
        float infoY = y + INFO_Y + INFO_HEIGHT / 2;
        for (int i = B_ZOOM_OUT; i <= B_ZOOM_IN; i++) {
            if (Math.hypot(mouseX - (x + zoomButtonX(i)), mouseY - infoY) <= 11) return i;
        }
        return -1;
    }

    private boolean overMap(float mouseX, float mouseY) {
        float mapX = x + SIDEBAR + MAP_X;
        float mapY = y + MAP_Y;
        return mouseX >= mapX && mouseX < mapX + MAP && mouseY >= mapY && mouseY < mapY + MAP;
    }

    private boolean overList(float mouseX, float mouseY) {
        float left = x + SIDEBAR + LIST_X;
        return mouseX >= left && mouseX < left + LIST_WIDTH && mouseY >= y + LIST_TOP && mouseY < y + LIST_BOTTOM;
    }

    private int indexAt(float mouseX, float mouseY) {
        if (!overList(mouseX, mouseY)) return -1;
        float local = mouseY - (y + LIST_TOP) + scrollShown.get();
        int i = (int) Math.floor(local / ROW);
        if (i < 0 || i >= visible.size() || local - i * ROW > ROW_BOX) return -1;
        return i;
    }

    private int partAt(Point p, float mouseX, float mouseY) {
        int i = indexAt(mouseX, mouseY);
        if (i < 0 || visible.get(i) != p) return -1;
        float rowY = y + LIST_TOP + i * ROW - scrollShown.get();
        float cy = rowY + ROW_BOX / 2;
        float right = x + SIDEBAR + LIST_X + LIST_WIDTH - 6;
        if (renaming == p) return PART_ROW;
        if (Math.hypot(mouseX - (right - 15), mouseY - cy) <= 11) return PART_DELETE;
        if (Math.hypot(mouseX - (right - 41), mouseY - cy) <= 11) return PART_RENAME;
        if (mouseX >= right - 98 && mouseX < right - 52 && Math.abs(mouseY - cy) <= 12) return PART_GO;
        return PART_ROW;
    }

    public int mouseClicked(GuiContext context, float mouseX, float mouseY, int button) {
        if (!isOver(mouseX, mouseY)) {
            if (renaming != null) stopRenaming(true);
            return NONE;
        }
        if (renaming != null && field != null && !field.isOver(mouseX, mouseY)) stopRenaming(true);
        if (renaming != null) return HANDLED;
        int index = buttonAt(mouseX, mouseY);
        if (button == InputConstants.MOUSE_BUTTON_RIGHT && index < 0) {
            int i = indexAt(mouseX, mouseY);
            if (i >= 0) startRenaming(visible.get(i));
            return HANDLED;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return HANDLED;

        if (index >= 0) {
            presses[index].kick(6);
            switch (index) {
                case B_BACK -> {
                    return BACK;
                }
                case B_TAB, B_TAB + 1 -> selectTab(index - B_TAB);
                case B_ADD -> addHere(context);
                case B_CLEAR -> {
                    Waypoints.clearDeaths();
                    pendingDelete = null;
                }
                case B_ZOOM_OUT -> setZoom(zoom + 1);
                case B_ZOOM_IN -> setZoom(zoom - 1);
                default -> {
                }
            }
            return HANDLED;
        }

        if (overMap(mouseX, mouseY)) {
            if (hoveredDot != null) select(hoveredDot);
            return HANDLED;
        }

        int i = indexAt(mouseX, mouseY);
        if (i >= 0) {
            Point p = visible.get(i);
            int part = partAt(p, mouseX, mouseY);
            switch (part) {
                case PART_GO -> go(p);
                case PART_RENAME -> startRenaming(p);
                case PART_DELETE -> delete(p);
                default -> select(p);
            }
            if (part != PART_DELETE) pendingDelete = null;
            return HANDLED;
        }
        pendingDelete = null;

        boolean header = mouseY < y + 70 && mouseX >= x + SIDEBAR;
        boolean sidebar = mouseX < x + SIDEBAR;
        return header || sidebar ? DRAG : HANDLED;
    }

    private void addHere(GuiContext context) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        Point point = Waypoints.add(Waypoints.nextName(), player.getBlockX(), player.getBlockY(), player.getBlockZ(), dimension(), Kind.USER);
        if (tab != ALL) selectTab(ALL);
        refreshVisible();
        select(point);
        if (context.theme.particles) {
            context.particles.burst(x + SIDEBAR + ADD_X + 18, y + PILL_Y + PILL_HEIGHT / 2, 10, Particles.Kind.SPARKLE, context.theme.accent, 60);
        }
    }

    private void go(Point p) {
        Gps gps = Gps.get();
        if (gps == null || !p.dimension.equals(dimension())) return;
        if (isTarget(p)) gps.clear();
        else gps.set(p.x + 0.5, (double) p.y, p.z + 0.5, p.name);
        row(p).pop.kick(8);
    }

    private void delete(Point p) {
        if (pendingDelete != p) {
            pendingDelete = p;
            pendingAt = System.currentTimeMillis();
            nudge.kick(60);
            return;
        }
        pendingDelete = null;
        if (isTarget(p) && Gps.get() != null) Gps.get().clear();
        Waypoints.remove(p);
        if (selected == p) selected = null;
        refreshVisible();
    }

    private void select(Point p) {
        selected = p;
        row(p).pop.kick(8);
        int i = visible.indexOf(p);
        if (i < 0) return;
        float view = LIST_BOTTOM - LIST_TOP;
        float rowTop = i * ROW;
        if (rowTop < scroll) scroll = rowTop;
        else if (rowTop + ROW_BOX > scroll + view) scroll = rowTop + ROW_BOX - view;
    }

    private void startRenaming(Point p) {
        renaming = p;
        field = new TextField("Name", Waypoints.MAX_NAME, codepoint -> codepoint >= 32 && codepoint != 127);
        field.text = p.name;
        field.focused = true;
        pendingDelete = null;
        selected = p;
    }

    private void stopRenaming(boolean save) {
        if (renaming != null && field != null && save) Waypoints.rename(renaming, field.text);
        if (renaming != null) row(renaming).pop.kick(6);
        renaming = null;
        field = null;
    }

    private void setZoom(int next) {
        int clamped = Math.clamp(next, 0, ZOOMS.length - 1);
        if (clamped == zoom) return;
        zoomFx.set(clamped > zoom ? 0.7f : 1.1f);
        zoom = clamped;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) image.setScale(ZOOMS[zoom], player.getBlockX(), player.getBlockZ());
    }

    public void mouseReleased(float mouseX, float mouseY, int button) {
    }

    public boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        if (!isOver(mouseX, mouseY)) return false;
        if (mouseX < x + SIDEBAR) {
            selectTab(Math.clamp(tab + (amount < 0 ? 1 : -1), 0, ICON_TABS.length - 1));
            return true;
        }
        if (overMap(mouseX, mouseY)) {
            setZoom(zoom + (amount < 0 ? 1 : -1));
            presses[amount < 0 ? B_ZOOM_OUT : B_ZOOM_IN].kick(4);
            return true;
        }
        if (overList(mouseX, mouseY)) {
            scroll -= (float) amount * 40;
            return true;
        }
        return false;
    }

    void selectTab(int next) {
        if (next == tab) {
            iconBounce.kick(6);
            return;
        }
        if (renaming != null) stopRenaming(true);
        lastTab = tab;
        tab = next;
        scroll = 0;
        scrollShown.set(0);
        pendingDelete = null;
        iconBounce.set(0);
        iconBounce.kick(10);
        presses[B_TAB + next].kick(6);
        for (Row row : rows.values()) row.born.set(0);
    }

    public boolean keyPressed(int key, boolean control) {
        if (renaming != null && field != null) {
            if (Keys.isEnter(key)) {
                stopRenaming(true);
                return true;
            }
            if (key == InputConstants.KEY_ESCAPE) {
                stopRenaming(false);
                return true;
            }
            return field.keyPressed(key, control);
        }
        if (key == InputConstants.KEY_TAB) {
            selectTab((tab + 1) % ICON_TABS.length);
            return true;
        }
        if (key == InputConstants.KEY_DELETE && selected != null) {
            delete(selected);
            return true;
        }
        if (key == InputConstants.KEY_F2 && selected != null) {
            startRenaming(selected);
            return true;
        }
        return false;
    }

    public void charTyped(int codepoint) {
        if (renaming != null && field != null) field.charTyped(codepoint);
    }

    public boolean capturesKeys() {
        return renaming != null;
    }

    public void cancelInput() {
        stopRenaming(false);
        pendingDelete = null;
    }
}
