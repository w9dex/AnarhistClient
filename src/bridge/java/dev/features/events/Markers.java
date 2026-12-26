package dev.features.events;

import dev.core.event.bus.EventHandler;
import dev.core.event.render.RenderHudEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import dev.gfx.world.Projector;
import dev.lib.Color;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Many world marks at once: event spots found by the tracker and the ones set with .mark, drawn as pills seen through walls. */
public class Markers extends Module {
    private final NumberSetting range = add(new NumberSetting("Range", "Hides marks farther than this, 0 shows all", 0, 0, 10000, 50));
    private final BooleanSetting names = add(new BooleanSetting("Names", "Writes the mark name over the distance", true));
    private final NumberSetting scale = add(new NumberSetting("Scale", "How big the pills are", 1, 0.5, 2, 0.05));

    private final BooleanSetting deaths = add(new BooleanSetting("Death marks", "Puts a mark where you died", true));
    private final NumberSetting deathCount = add(new NumberSetting("Death count", "How many last deaths keep their mark", 3, 1, 10, 1));

    public record Mark(String name, Vec3 position, int color, boolean auto) {
    }

    private boolean wasDead;
    private final java.util.ArrayDeque<String> deathKeys = new java.util.ArrayDeque<>();

    @EventHandler
    private void onTick(dev.core.event.game.TickEvent.Post event) {
        var player = Minecraft.getInstance().player;
        if (player == null) {
            wasDead = false;
            return;
        }
        boolean dead = player.isDeadOrDying() || player.getHealth() <= 0;
        if (dead && !wasDead && deaths.isEnabled()) {
            String key = "death:" + System.currentTimeMillis();
            String time = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
            String dimension = player.level().dimension().identifier().getPath();
            putAuto(key, dev.ui.kit.Lang.tr("Death") + " " + time + (dimension.equals("overworld") ? "" : " · " + dimension), player.position(), 0xFFFF4D4D);
            deathKeys.addLast(key);
            while (deathKeys.size() > deathCount.getInt()) dropAuto(deathKeys.removeFirst());
        }
        wasDead = dead;
    }

    private static final float TEXT = 8.5f;
    private static final float ICON = 9;
    private static final int CARD = 0xFF09090A;
    private static final Map<String, Mark> MARKS = new LinkedHashMap<>();
    private static volatile @Nullable Markers instance;

    public Markers() {
        super("Markers", "Several labelled marks with distance over event spots and places set with .mark, seen through walls", Category.RENDER);
        instance = this;
    }

    public static @Nullable Markers get() {
        return instance;
    }

    public static synchronized void put(String name, Vec3 position, int color) {
        MARKS.put("user:" + name.toLowerCase(Locale.ROOT), new Mark(name, position, color, false));
        Markers markers = instance;
        if (markers != null && !markers.isEnabled()) markers.setEnabled(true);
    }

    public static synchronized boolean remove(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (MARKS.remove("user:" + lower) != null) return true;
        return MARKS.entrySet().removeIf(entry -> entry.getValue().name().equalsIgnoreCase(name));
    }

    static synchronized void putAuto(String key, String name, Vec3 position, int color) {
        MARKS.put("auto:" + key, new Mark(name, position, color, true));
    }

    static synchronized void dropAuto(String key) {
        MARKS.remove("auto:" + key);
    }

    public static synchronized void clear(boolean autoToo) {
        MARKS.values().removeIf(mark -> autoToo || !mark.auto());
    }

    public static synchronized List<Mark> all() {
        return new ArrayList<>(MARKS.values());
    }

    @EventHandler
    private void onHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.hud.isHidden()) return;
        Vec3 eye = mc.player.position();
        double limit = range.get();
        List<Mark> marks = all();
        marks.removeIf(mark -> limit > 0 && mark.position().distanceTo(eye) > limit);
        marks.sort(Comparator.comparingDouble((Mark mark) -> -mark.position().distanceToSqr(eye)));
        for (Mark mark : marks) draw(event.renderer, mark, mark.position().distanceTo(eye));
    }

    private void draw(Renderer2D r, Mark mark, double distance) {
        float[] screen = Projector.toScreen(mark.position().add(0, 1.2, 0));
        if (screen == null) return;
        String meters = distance >= 1000 ? String.format(Locale.ROOT, "%.1fkm", distance / 1000) : Math.round(distance) + "m";
        boolean titled = names.get() && !mark.name().isEmpty();
        float metersWidth = Theme.MEDIUM.width(meters, TEXT);
        float nameWidth = titled ? Theme.MEDIUM.width(mark.name(), TEXT) : 0;
        float width = Math.max(ICON + 6 + metersWidth, nameWidth) + 14;
        float height = titled ? 28 : 17;
        float cx = screen[0];
        float cy = screen[1];
        float size = scale.getFloat();
        r.push();
        r.translate(cx, cy);
        r.scale(size, size);
        r.translate(-cx, -cy);
        float left = cx - width / 2;
        float top = cy - height / 2;
        r.rect(left, top, width, height, 6, CARD);
        r.rect(left + 4, top + height - 2, width - 8, 1.2f, Color.withAlpha(mark.color(), 0.8f));
        float row = top + 8.5f;
        if (titled) {
            r.text(Theme.MEDIUM, mark.name(), cx - nameWidth / 2, Theme.textY(Theme.MEDIUM, TEXT, row), TEXT, 0xFFFFFFFF);
            row += 11;
        }
        float start = cx - (ICON + 4 + metersWidth) / 2;
        r.icon(IconFont.LUM_PIN, start + ICON / 2, row, ICON, mark.color());
        r.text(Theme.MEDIUM, meters, start + ICON + 4, Theme.textY(Theme.MEDIUM, TEXT, row), TEXT, titled ? 0xB4FFFFFF : 0xFFFFFFFF);
        r.pop();
    }
}
