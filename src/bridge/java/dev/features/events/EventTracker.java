package dev.features.events;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.ReceiveMessageEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.ui.hud.Notifications;
import dev.ui.kit.Lang;
import net.minecraft.client.Minecraft;
import net.minecraft.world.BossEvent;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Follows server events (volcano, geyser, airdrops and the rest) from chat lines, the /event delay answer and bossbars.
 * Only in-game sources are read.
 */
public class EventTracker extends Module {
    private final BooleanSetting notify = add(new BooleanSetting("Notify", "Pops a notification when an event starts or opens", true));
    private final BooleanSetting autoMarks = add(new BooleanSetting("Auto marks", "Puts a marker on every event whose coordinates are known", true));
    private final BooleanSetting bossbars = add(new BooleanSetting("Bossbars", "Also reads event names and timers from bossbars", true));
    private final NumberSetting poll = add(new NumberSetting("Poll", "Sends /event delay every this many seconds, 0 never", 0, 0, 600, 10));
    private final NumberSetting keep = add(new NumberSetting("Keep", "Minutes an event stays listed without news", 20, 1, 120, 1));

    private static final Pattern HEADER = Pattern.compile("^\\s*\\[(\\d+)]\\s*(.+?):?\\s*$");
    private static final Pattern BRACKETS = Pattern.compile("\\[\\s*(-?\\d+)[\\s,;]+(-?\\d+)[\\s,;]+(-?\\d+)\\s*]");
    private static final Pattern AXES = Pattern.compile("(?i)x\\s*[:=]?\\s*(-?\\d+)[\\s,;]+y\\s*[:=]?\\s*(-?\\d+)[\\s,;]+z\\s*[:=]?\\s*(-?\\d+)");
    private static final Pattern TRIPLE = Pattern.compile("(-?\\d{1,6})[\\s,;]+(-?\\d{1,3})[\\s,;]+(-?\\d{1,6})");
    private static final Pattern HOURS = Pattern.compile("(\\d+)\\s*ч");
    private static final Pattern MINUTES = Pattern.compile("(\\d+)\\s*мин");
    private static final Pattern SECONDS = Pattern.compile("(\\d+)\\s*(?:сек|с(?![а-я]))");
    private static final Pattern CLOCK = Pattern.compile("(?<![\\d:])(\\d{1,2}):(\\d{2})(?![\\d:])");

    private static volatile @Nullable EventTracker instance;
    private final Map<String, TrackedEvent> events = new LinkedHashMap<>();
    private @Nullable TrackedEvent context;
    private long contextAt;
    private int ticks;

    public EventTracker() {
        super("EventTracker", "Lists server events with phase, timer and coordinates from chat and bossbars", Category.MISC);
        instance = this;
    }

    public static @Nullable EventTracker get() {
        return instance;
    }

    public synchronized List<TrackedEvent> list() {
        List<TrackedEvent> out = new ArrayList<>(events.values());
        out.sort(Comparator.comparingInt(EventTracker::rank).thenComparingLong(e -> e.deadline == 0 ? Long.MAX_VALUE : e.deadline));
        return out;
    }

    private static int rank(TrackedEvent event) {
        return switch (event.phase) {
            case OPEN -> 0;
            case ACTIVE -> 1;
            case UPCOMING -> 2;
            case ENDED -> 3;
        };
    }

    public synchronized void clear() {
        for (TrackedEvent event : events.values()) Markers.dropAuto(event.key());
        events.clear();
        context = null;
    }

    @Override
    protected void onDisable() {
        clear();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        clear();
    }

    @EventHandler
    private void onMessage(ReceiveMessageEvent event) {
        if (event.message == null) return;
        for (String line : event.message.getString().split("\n")) read(line.strip());
    }

    synchronized void read(String line) {
        if (line.isEmpty()) return;
        long now = System.currentTimeMillis();
        if (line.contains("До следующего ивента")) {
            context = null;
            return;
        }
        Matcher header = HEADER.matcher(line);
        EventKind kind = EventKind.find(line);
        if (kind != null && header.matches() && header.group(2).length() < 40) {
            // A block of the /event delay answer: "[12] Вулкан:" followed by lines with coordinates and timers.
            context = track(kind, header.group(1));
            contextAt = now;
            return;
        }
        TrackedEvent target = null;
        if (kind != null) target = track(kind, "");
        else if (context != null && now - contextAt < 3000) target = context;
        if (target == null) return;
        if (target == context) contextAt = now;

        Vec3 at = coordinates(line, true);
        if (at != null) target.position = at;
        long seconds = duration(line);
        if (seconds >= 0) target.deadline = now + seconds * 1000;
        TrackedEvent.Phase phase = phase(line);
        if (phase != null) setPhase(target, phase);
        target.updated = now;
        mark(target);
    }

    private static TrackedEvent.@Nullable Phase phase(String line) {
        String lower = line.toLowerCase(Locale.ROOT).replace('ё', 'е');
        if (lower.contains("заверш") && !lower.contains("до заверш") || lower.contains("закончил") || lower.contains("исчез") || lower.contains("окончен"))
            return TrackedEvent.Phase.ENDED;
        if (lower.contains("открыт") && !lower.contains("до открыт") || lower.contains("открыл") || lower.contains("можно лутать") || lower.contains("лут доступ"))
            return TrackedEvent.Phase.OPEN;
        if (lower.contains("через") || lower.contains("начнется") || lower.contains("до начала") || lower.contains("до старта")
            || lower.contains("до появления") || lower.contains("ожида")) return TrackedEvent.Phase.UPCOMING;
        if (lower.contains("появил") || lower.contains("начал") || lower.contains("активир") || lower.contains("идет") || lower.contains("упал")
            || lower.contains("извер") || lower.contains("до открыт") || lower.contains("до конца") || lower.contains("до заверш")) return TrackedEvent.Phase.ACTIVE;
        return null;
    }

    private void setPhase(TrackedEvent event, TrackedEvent.Phase phase) {
        TrackedEvent.Phase was = event.phase;
        event.phase = phase;
        if (was == phase || !notify.get()) return;
        if (phase == TrackedEvent.Phase.ACTIVE || phase == TrackedEvent.Phase.OPEN) {
            String where = event.position == null ? "" : " " + (int) Math.floor(event.position.x) + " " + (int) event.position.y + " " + (int) Math.floor(event.position.z);
            Notifications.push(Lang.tr("Event"), event.label() + ": " + Lang.tr(phase.title) + where, Notifications.Kind.INFO, null);
        }
    }

    private TrackedEvent track(EventKind kind, String server) {
        TrackedEvent event = events.get(kind.name() + "#" + server);
        if (event == null && server.isEmpty()) {
            for (TrackedEvent any : events.values()) if (any.kind == kind) event = any;
        }
        if (event == null && !server.isEmpty()) {
            // An event first seen without a server number gets one from the /event delay answer.
            TrackedEvent bare = events.remove(kind.name() + "#");
            if (bare != null) {
                Markers.dropAuto(bare.key());
                event = new TrackedEvent(kind, server);
                event.phase = bare.phase;
                event.deadline = bare.deadline;
                event.position = bare.position;
            }
        }
        if (event == null) {
            event = new TrackedEvent(kind, server);
            if (notify.get()) Notifications.push(Lang.tr("Event"), Lang.format("%s spotted", event.label()), Notifications.Kind.INFO, null);
        }
        events.put(event.key(), event);
        return event;
    }

    private void mark(TrackedEvent event) {
        if (!autoMarks.get() || event.position == null) return;
        if (event.phase == TrackedEvent.Phase.ENDED) Markers.dropAuto(event.key());
        else Markers.putAuto(event.key(), event.label(), event.position, event.kind.color);
    }

    static @Nullable Vec3 coordinates(String line, boolean loose) {
        Matcher m = AXES.matcher(line);
        if (!m.find()) {
            m = BRACKETS.matcher(line);
            if (!m.find()) {
                if (!loose) return null;
                m = TRIPLE.matcher(line);
                if (!m.find()) return null;
            }
        }
        int y = Integer.parseInt(m.group(2));
        if (y < -64 || y > 320) return null;
        return new Vec3(Integer.parseInt(m.group(1)) + 0.5, y, Integer.parseInt(m.group(3)) + 0.5);
    }

    static long duration(String line) {
        String lower = line.toLowerCase(Locale.ROOT);
        long total = 0;
        boolean found = false;
        Matcher m = HOURS.matcher(lower);
        if (m.find()) { total += Long.parseLong(m.group(1)) * 3600; found = true; }
        m = MINUTES.matcher(lower);
        if (m.find()) { total += Long.parseLong(m.group(1)) * 60; found = true; }
        m = SECONDS.matcher(lower);
        if (m.find()) { total += Long.parseLong(m.group(1)); found = true; }
        if (found) return total;
        m = CLOCK.matcher(lower);
        return m.find() ? Long.parseLong(m.group(1)) * 60 + Long.parseLong(m.group(2)) : -1;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        ticks++;
        int every = poll.getInt();
        if (every > 0 && ticks % (every * 20) == 0 && mc.getConnection() != null) mc.getConnection().sendCommand("event delay");
        if (ticks % 20 != 0) return;
        if (bossbars.get()) readBossbars(mc);
        expire();
    }

    private void readBossbars(Minecraft mc) {
        try {
            Object overlay = mc.gui.hud.getBossOverlay();
            for (java.lang.reflect.Field field : overlay.getClass().getDeclaredFields()) {
                if (!Map.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                for (Object value : ((Map<?, ?>) field.get(overlay)).values()) {
                    if (!(value instanceof BossEvent boss)) continue;
                    String name = boss.getName().getString();
                    EventKind kind = EventKind.find(name);
                    if (kind == null) continue;
                    synchronized (this) {
                        TrackedEvent tracked = track(kind, "");
                        long seconds = duration(name);
                        if (seconds >= 0) tracked.deadline = System.currentTimeMillis() + seconds * 1000;
                        TrackedEvent.Phase phase = phase(name);
                        setPhase(tracked, phase == null ? TrackedEvent.Phase.ACTIVE : phase);
                        Vec3 at = coordinates(name, false);
                        if (at != null) tracked.position = at;
                        tracked.updated = System.currentTimeMillis();
                        mark(tracked);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private synchronized void expire() {
        long now = System.currentTimeMillis();
        long stale = (long) (keep.get() * 60_000);
        events.values().removeIf(event -> {
            boolean gone = event.phase == TrackedEvent.Phase.ENDED ? now - event.updated > 60_000
                : now - event.updated > stale && (event.deadline == 0 || now > event.deadline + 60_000);
            if (gone) Markers.dropAuto(event.key());
            return gone;
        });
    }
}
