package dev.features.visuals.screen;

import dev.core.event.bus.EventHandler;
import dev.core.event.client.ModuleToggleEvent;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.features.visuals.screen.island.IslandActivities;
import dev.features.visuals.screen.island.IslandActivity;
import dev.features.visuals.screen.island.IslandActivity.Look;
import dev.features.visuals.screen.island.IslandMotion;
import dev.features.visuals.screen.island.IslandMotion.Transition;
import dev.features.visuals.screen.island.IslandSpring;
import dev.game.combat.CombatMemory;
import dev.gfx.canvas.Renderer2D;
import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * A Dynamic Island at the top of the screen. It rests as a small pill, opens around the sensor to
 * show music or your target, splits off a second capsule when both are on, and expands to a card
 * when a new track starts. The shapes, springs and crossfades follow islandcn (MIT,
 * github.com/opencoredev/islandcn), which measured them frame by frame on the phone simulator.
 * Everything is laid out in the phone's points and scaled onto the screen.
 */
public class DynamicIsland extends Module {
    // geometry in points, from islandcn's metrics.ts
    private static final float IDLE_W = 94.85f;
    private static final float IDLE_H = 36.84f;
    private static final float COMPACT_H = 36.85f;
    private static final float EDGE_PADDING = 7.18f;
    private static final float INNER_LEADING = -0.18f;
    private static final float INNER_TRAILING = 0.07f;
    private static final float BALANCE = 0.7475f;
    private static final float COMPACT_MAX = 260;
    private static final float SPLIT_OUTER = 6.59f;
    private static final float SPLIT_GAP = 6.15f;
    private static final float SPLIT_INNER = 8.18f;
    private static final float BUBBLE_GAP = 7.82f;
    private static final float BUBBLE_W = 62.18f;
    private static final float EXPANDED_W = 374.34f;
    private static final float EXPANDED_RADIUS = 47.9f;
    private static final float CONTENT_CLIP = 34.4f;
    private static final float BRIDGE_GAP = 5;
    private static final float SHADOW_Y = 10.7f;
    private static final float SHADOW_BLUR = 30.76f;
    private static final float SHADOW_OPACITY = 0.3533f;
    private static final float KEYLINE = 1.5f;
    private static final float KEYLINE_ALPHA = 0.16f;
    private static final float POINT = 0.5f;

    private final BooleanSetting music = add(new BooleanSetting("Music", "The track that is playing", true));
    private final BooleanSetting trackAlert = add(new BooleanSetting("Track Alert", "Opens into a card for a moment when a new track starts", true));
    private final BooleanSetting target = add(new BooleanSetting("Target", "Your combat target with health", true));
    private final BooleanSetting notices = add(new BooleanSetting("Toggles", "A module you just turned on or off", true));
    private final BooleanSetting idle = add(new BooleanSetting("Idle Pill", "Keep the small pill when there is nothing to show", true));
    private final BooleanSetting keyline = add(new BooleanSetting("Keyline", "A thin light edge around the island", true));
    private final NumberSetting offset = add(new NumberSetting("Offset", "Distance from the top of the screen", 6, 0, 60, 1));
    private final NumberSetting scale = add(new NumberSetting("Scale", "", 1, 0.5, 2, 0.05));

    private enum Kind { HIDDEN, IDLE, COMPACT, SPLIT, EXPANDED }

    private record Presentation(Kind kind, @Nullable IslandActivity a, @Nullable IslandActivity b) {
        String key() {
            return kind + "|" + (a == null ? "" : a.id()) + "|" + (b == null ? "" : b.id());
        }
    }

    private record Geometry(float left, float right, float height, float radius, float bubbleLeft, float bubbleRight, float bubbleHeight) {
        float width() {
            return right - left;
        }

        boolean near(Geometry other) {
            return Math.abs(left - other.left) < 0.75f && Math.abs(right - other.right) < 0.75f && Math.abs(height - other.height) < 0.75f
                && Math.abs(bubbleLeft - other.bubbleLeft) < 0.75f && Math.abs(bubbleRight - other.bubbleRight) < 0.75f;
        }
    }

    /** One presentation's content, fading in or out on its transition's timing. */
    private static final class Layer {
        final Presentation presentation;
        Geometry rest;
        final IslandSpring presence = new IslandSpring(0);
        final IslandSpring bubblePresence = new IslandSpring(0);
        IslandMotion.Content enterTiming;
        IslandMotion.Content exitTiming;
        boolean leaving;

        Layer(Presentation presentation, Geometry rest, IslandMotion.Content timing) {
            this.presentation = presentation;
            this.rest = rest;
            this.enterTiming = timing;
            this.exitTiming = timing;
        }

        Look look(IslandSpring spring) {
            float p = (float) Math.clamp(spring.get(), 0, 1.2);
            float q = Math.min(1, p);
            if (!leaving) {
                IslandMotion.Content t = enterTiming;
                float blur = (float) (Math.pow(1 - q, t.sharpen()) * t.enterBlur());
                return new Look((float) Math.pow(q, t.fade()), blur, (float) (t.scale() + (1 - t.scale()) * p));
            }
            IslandMotion.Content t = exitTiming;
            return new Look((float) Math.pow(q, t.exitFade()), (float) ((1 - q) * t.blur()), (float) (t.scale() + (1 - t.scale()) * q));
        }
    }

    // the shape
    private final IslandSpring left = new IslandSpring(-IDLE_W / 2);
    private final IslandSpring right = new IslandSpring(IDLE_W / 2);
    private final IslandSpring height = new IslandSpring(IDLE_H);
    private final IslandSpring radius = new IslandSpring(IDLE_H / 2);
    private final IslandSpring bubbleLeft = new IslandSpring(0);
    private final IslandSpring bubbleRight = new IslandSpring(0);
    private final IslandSpring bubbleHeight = new IslandSpring(0);
    private final IslandSpring lift = new IslandSpring(0);
    private final IslandSpring shadow = new IslandSpring(0);
    private final IslandSpring visible = new IslandSpring(0);
    private double keylineDipAt = -10;

    private final List<Layer> layers = new ArrayList<>();
    private Presentation current = new Presentation(Kind.HIDDEN, null, null);
    private Geometry currentTarget = idleGeometry();

    // the activities
    private final IslandActivities.Music musicActivity = new IslandActivities.Music();
    private IslandActivities.@Nullable Target targetActivity;
    private IslandActivities.@Nullable Toggle toggle;
    private String lastTrack = "";
    private double alertUntil = -1;
    private boolean alertShown;

    private final long origin = System.nanoTime();
    private double lastNow = -1;

    public DynamicIsland() {
        super("DynamicIsland", "A Dynamic Island at the top of the screen for music, your target and toggled modules", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        layers.clear();
        current = new Presentation(Kind.HIDDEN, null, null);
        currentTarget = idleGeometry();
        visible.snap(0);
        snapShape(idleGeometry());
        toggle = null;
        alertUntil = -1;
    }

    @EventHandler
    private void onWorld(WorldChangeEvent event) {
        targetActivity = null;
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        targetActivity = null;
    }

    @EventHandler
    private void onToggle(ModuleToggleEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!notices.isEnabled() || event.module == this || event.module instanceof ClickGui || mc.level == null) return;
        toggle = new IslandActivities.Toggle(event.module.name, event.enabled);
    }

    private double now() {
        return (System.nanoTime() - origin) / 1.0e9;
    }

    // ---------------------------------------------------------------------------- what to show

    private Presentation wanted(double now) {
        Minecraft mc = Minecraft.getInstance();
        if (toggle != null && System.currentTimeMillis() - toggle.at() > 1900) toggle = null;

        boolean playing = music.isEnabled() && IslandActivities.Music.track() != null;
        if (playing) {
            String id = musicActivity.id();
            if (!id.equals(lastTrack)) {
                if (!lastTrack.isEmpty() && trackAlert.isEnabled()) alertUntil = now + 4.5;
                lastTrack = id;
            }
        } else {
            lastTrack = "";
        }

        IslandActivity fight = null;
        if (target.isEnabled()) {
            LivingEntity entity = CombatMemory.get().target();
            if (entity != null) {
                if (targetActivity == null || targetActivity.entity() != entity) targetActivity = new IslandActivities.Target(entity);
                fight = targetActivity;
            } else {
                targetActivity = null;
            }
        }

        if (toggle != null) return new Presentation(Kind.COMPACT, toggle, null);
        if (playing && now < alertUntil) return new Presentation(Kind.EXPANDED, musicActivity, null);
        if (fight != null && playing) return new Presentation(Kind.SPLIT, fight, musicActivity);
        if (fight != null) return new Presentation(Kind.COMPACT, fight, null);
        if (playing) return new Presentation(Kind.COMPACT, musicActivity, null);
        return new Presentation(idle.isEnabled() ? Kind.IDLE : Kind.HIDDEN, null, null);
    }

    // ------------------------------------------------------------------------------- geometry

    private static Geometry idleGeometry() {
        return new Geometry(-IDLE_W / 2, IDLE_W / 2, IDLE_H, IDLE_H / 2, 0, 0, 0);
    }

    private static Geometry geometry(Presentation p) {
        return switch (p.kind) {
            case HIDDEN, IDLE -> idleGeometry();
            case COMPACT -> {
                IslandActivity a = p.a;
                float leading = INNER_LEADING + a.leadingWidth() + EDGE_PADDING;
                float trailing = INNER_TRAILING + a.trailingWidth() + EDGE_PADDING;
                float most = Math.max(leading, trailing);
                leading = Math.max(leading, most * BALANCE);
                trailing = Math.max(trailing, most * BALANCE);
                float total = IDLE_W + leading + trailing;
                if (total > COMPACT_MAX) {
                    float cut = (total - COMPACT_MAX) / 2;
                    leading -= cut;
                    trailing -= cut;
                }
                yield new Geometry(-IDLE_W / 2 - leading, IDLE_W / 2 + trailing, COMPACT_H, COMPACT_H / 2, 0, 0, 0);
            }
            case SPLIT -> {
                IslandActivity a = p.a;
                float l = -IDLE_W / 2 - SPLIT_INNER - a.trailingWidth() - SPLIT_GAP - a.leadingWidth() - SPLIT_OUTER;
                float bl = IDLE_W / 2 + BUBBLE_GAP;
                yield new Geometry(l, IDLE_W / 2, COMPACT_H, COMPACT_H / 2, bl, bl + BUBBLE_W, COMPACT_H);
            }
            case EXPANDED -> {
                float h = Math.clamp(p.a.expandedHeight(), 84, 180);
                yield new Geometry(-EXPANDED_W / 2, EXPANDED_W / 2, h, Math.min(EXPANDED_RADIUS, h / 2), 0, 0, 0);
            }
        };
    }

    private Geometry live() {
        return new Geometry((float) left.get(), (float) right.get(), (float) height.get(), (float) radius.get(),
            (float) bubbleLeft.get(), (float) bubbleRight.get(), (float) bubbleHeight.get());
    }

    private void snapShape(Geometry g) {
        left.snap(g.left);
        right.snap(g.right);
        height.snap(g.height);
        radius.snap(g.radius);
        bubbleLeft.snap(g.bubbleLeft);
        bubbleRight.snap(g.bubbleRight);
        bubbleHeight.snap(g.bubbleHeight);
        lift.snap(0);
        shadow.snap(0);
    }

    // ------------------------------------------------------------------------------ transitions

    private static boolean sameActivity(@Nullable IslandActivity a, @Nullable IslandActivity b) {
        return a != null && b != null && a == b;
    }

    private Transition pick(Presentation from, Presentation to) {
        Kind f = from.kind == Kind.HIDDEN ? Kind.IDLE : from.kind;
        Kind t = to.kind;
        if (t == Kind.IDLE || t == Kind.HIDDEN) return Transition.DISMISS;
        return switch (f) {
            case IDLE, HIDDEN -> t == Kind.EXPANDED ? Transition.APPEAR_EXPAND : t == Kind.SPLIT ? Transition.SPLIT : Transition.APPEAR;
            case COMPACT -> switch (t) {
                case EXPANDED -> sameActivity(from.a, to.a) ? Transition.EXPAND : Transition.SWAP;
                case SPLIT -> Transition.SPLIT;
                default -> Transition.RESIZE;
            };
            case SPLIT -> switch (t) {
                case COMPACT -> sameActivity(from.a, to.a) || sameActivity(from.b, to.a) ? Transition.UNSPLIT : Transition.RESIZE;
                case EXPANDED -> Transition.SWAP;
                default -> Transition.RESIZE;
            };
            case EXPANDED -> switch (t) {
                case EXPANDED -> Transition.SWAP;
                default -> alertShown ? Transition.ALERT_COLLAPSE : Transition.COLLAPSE;
            };
        };
    }

    private void transition(Presentation to, double now) {
        Transition kind = pick(current, to);
        Geometry target = geometry(to);
        retarget(kind, target, now, to.kind == Kind.EXPANDED && current.kind != Kind.EXPANDED);
        crossfade(to, target, IslandMotion.of(kind).content(), kind, now);
        alertShown = to.kind == Kind.EXPANDED;

        IslandMotion.Shape shape = IslandMotion.of(Transition.DISMISS);
        if (to.kind == Kind.HIDDEN) visible.schedule(0, now + 0.25, shape.edges());
        else if (visible.target() < 1) {
            if (visible.get() < 0.01) snapShape(idleGeometry());
            visible.to(1, now, IslandMotion.of(Transition.APPEAR).body());
        }
        current = to;
        currentTarget = target;
    }

    /** Moves every edge toward the new shape on the transition's springs, through idle when it calls for it. */
    private void retarget(Transition kind, Geometry to, double now, boolean opening) {
        IslandMotion.Shape s = IslandMotion.of(kind);
        Geometry from = live();
        IslandSpring.Config second = s.retarget() != null ? s.retarget() : s.edges();
        if (s.viaIdle() > 0) {
            left.to(-IDLE_W / 2, now, s.edges());
            left.schedule(to.left, now + s.viaIdle(), second);
            right.to(IDLE_W / 2, now, s.edges());
            right.schedule(to.right, now + s.viaIdle(), second);
        } else {
            left.to(to.left, now, s.edges());
            right.to(to.right, now, s.edges());
        }
        if (s.bodyDelay() > 0) height.schedule(to.height, now + s.bodyDelay(), s.body());
        else height.to(to.height, now, s.body());
        if (s.cornerDelay() > 0) radius.schedule(to.radius, now + s.cornerDelay(), s.corner());
        else radius.to(to.radius, now, s.corner());

        if (kind == Transition.COLLAPSE || kind == Transition.ALERT_COLLAPSE) {
            lift.to(IslandMotion.COLLAPSE_LIFT, now, s.edges());
            lift.schedule(0, now + IslandMotion.COLLAPSE_LIFT_SETTLE, IslandMotion.COLLAPSE_LIFT_BACK);
            keylineDipAt = now;
        }
        if (opening && from.height < IDLE_H + 0.05f * (to.height - IDLE_H)) {
            shadow.snap(0);
            shadow.to(1, now, IslandMotion.SHADOW_RAMP);
        } else if (to.height > COMPACT_H + 1) {
            shadow.to(1, now, s.body());
        } else {
            shadow.to(0, now, s.body());
        }

        boolean bubbleShown = from.bubbleHeight >= 0.5f;
        if (to.bubbleHeight > 0 && !bubbleShown) {
            // the capsule grows out of the pill's right end, rides its edge, then springs off and pinches away
            float edge = from.right;
            bubbleHeight.snap(COMPACT_H);
            bubbleRight.snap(edge);
            bubbleRight.to(to.bubbleRight, now, s.edges());
            bubbleLeft.snap(edge - COMPACT_H);
            bubbleLeft.schedule(to.bubbleLeft, now + IslandMotion.BUBBLE_SPLIT_DELAY, IslandMotion.BUBBLE_SPLIT);
        } else if (to.bubbleHeight > 0) {
            bubbleLeft.to(to.bubbleLeft, now, s.edges());
            bubbleRight.to(to.bubbleRight, now, s.edges());
            bubbleHeight.to(to.bubbleHeight, now, s.body());
        } else if (bubbleShown) {
            if (kind == Transition.UNSPLIT || kind == Transition.SWAP) {
                // the capsule's left edge closes the gap, then it slides under the sensor as a lobe and is gone
                bubbleLeft.to(from.right - 2, now, IslandMotion.BUBBLE_UNSPLIT);
                bubbleLeft.schedule(0, now + 0.05, IslandMotion.BUBBLE_UNSPLIT_SLIDE);
                bubbleRight.schedule(COMPACT_H, now + 0.05, IslandMotion.BUBBLE_UNSPLIT_SLIDE);
                bubbleHeight.schedule(0, now + IslandMotion.BUBBLE_UNSPLIT_ABSORB, IslandSpring.Config.INSTANT);
            } else {
                bubbleHeight.to(0, now, s.edges());
                bubbleLeft.to(from.right - COMPACT_H, now, s.edges());
                bubbleRight.to(from.right, now, s.edges());
            }
        }
    }

    private void crossfade(Presentation to, Geometry target, IslandMotion.Content timing, Transition kind, double now) {
        for (Layer layer : layers) {
            if (layer.leaving) continue;
            layer.leaving = true;
            layer.exitTiming = timing;
            if (timing.exitDelay() > 0) layer.presence.schedule(0, now + timing.exitDelay(), timing.exit());
            else layer.presence.to(0, now, timing.exit());
            if (kind == Transition.UNSPLIT) layer.bubblePresence.schedule(0, now + IslandMotion.BUBBLE_EXIT_DELAY, IslandMotion.BUBBLE_EXIT);
            else layer.bubblePresence.to(0, now, timing.exit());
        }
        if (to.kind == Kind.IDLE || to.kind == Kind.HIDDEN) return;
        Layer layer = new Layer(to, target, timing);
        layer.presence.schedule(1, now + timing.enterDelay(), timing.enter());
        if (kind == Transition.SPLIT) layer.bubblePresence.schedule(1, now + IslandMotion.BUBBLE_ENTER_DELAY, IslandMotion.BUBBLE_ENTER);
        else layer.bubblePresence.schedule(1, now + timing.enterDelay(), timing.enter());
        layers.add(layer);
    }

    // ---------------------------------------------------------------------------------- frame

    // after the HUD, so the island sits above the watermark and the other top elements
    @EventHandler(priority = dev.core.event.bus.EventPriority.LOWEST - 100)
    private void onRenderHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        double now = now();
        double dt = lastNow < 0 ? 0.016 : Math.min(0.1, now - lastNow);
        lastNow = now;

        Presentation next = wanted(now);
        if (!next.key().equals(current.key())) {
            transition(next, now);
        } else {
            Geometry target = geometry(next);
            if (!target.near(currentTarget)) {
                retarget(Transition.RESIZE, target, now, false);
                for (Layer layer : layers) if (!layer.leaving) layer.rest = target;
                currentTarget = target;
            }
        }
        if (current.kind != Kind.EXPANDED) alertShown = false;

        for (IslandSpring spring : new IslandSpring[] { left, right, height, radius, bubbleLeft, bubbleRight, bubbleHeight, lift, shadow, visible }) {
            spring.step(now, dt);
        }
        for (Iterator<Layer> iterator = layers.iterator(); iterator.hasNext(); ) {
            Layer layer = iterator.next();
            layer.presence.step(now, dt);
            layer.bubblePresence.step(now, dt);
            if (layer.leaving && layer.presence.get() < 0.004 && layer.presence.target() <= 0 && layer.bubblePresence.get() < 0.004) iterator.remove();
        }
        if (mc.gui.hud.isHidden() || visible.get() < 0.004) return;
        draw(event.renderer, now);
    }

    private void draw(Renderer2D r, double now) {
        float vis = (float) Math.clamp(visible.get(), 0, 1);
        float unit = POINT * scale.getFloat() * (0.6f + 0.4f * vis);
        float l = (float) left.get();
        float rr = (float) right.get();
        float h = (float) Math.max(0, height.get());
        float w = rr - l;
        float rad = (float) Math.clamp(radius.get(), 0, h / 2);
        float top = (float) -lift.get();
        int black = Color.withAlpha(0xFF000000, vis);

        r.push();
        r.translate(r.width() / 2, offset.getFloat());
        r.scale(unit, unit);

        float shade = (float) Math.clamp(shadow.get(), 0, 1);
        if (shade > 0.01f) {
            r.shadow(l, top + SHADOW_Y, w, h, rad, SHADOW_BLUR, Color.withAlpha(0xFF000000, SHADOW_OPACITY * shade * vis));
        }
        boolean idleShape = w < IDLE_W + 2 && h < IDLE_H + 1 && bubbleHeight.get() < 0.5;
        if (keyline.isEnabled() && !idleShape) {
            float dip = keylineFactor(now) * (h > COMPACT_H + 4 ? 0.93f : 1);
            r.outline(l - KEYLINE / 2, top - KEYLINE / 2, w + KEYLINE, h + KEYLINE, rad + KEYLINE / 2, KEYLINE,
                Color.withAlpha(0xFFFFFFFF, KEYLINE_ALPHA * dip * vis));
        }
        r.rect(l, top, w, h, rad, black);

        float bl = (float) bubbleLeft.get();
        float br = (float) bubbleRight.get();
        float bh = (float) Math.max(0, bubbleHeight.get());
        boolean bubble = bh >= 0.5f && br - bl > 0.5f;
        if (bubble) {
            if (keyline.isEnabled()) {
                r.outline(bl - KEYLINE / 2, -KEYLINE / 2, br - bl + KEYLINE, bh + KEYLINE, bh / 2 + KEYLINE / 2, KEYLINE,
                    Color.withAlpha(0xFFFFFFFF, KEYLINE_ALPHA * vis));
            }
            r.rect(bl, 0, br - bl, bh, Math.min(bh, br - bl) / 2, black);
            neck(r, rr, top, h, bl, bh, black);
        }

        // content, oldest layer first so the incoming one draws over the one leaving
        for (Layer layer : layers) {
            Look main = scaled(layer.look(layer.presence), vis);
            if (main.alpha() > 0.003f) {
                float clip = Math.min(rad, CONTENT_CLIP);
                r.pushClip(l, top, w, h, Math.max(clip, Math.min(rad, h / 2)));
                drawMain(r, layer, main, l, top, w, h);
                r.popClip();
            }
            if (bubble && layer.presentation.kind == Kind.SPLIT && layer.presentation.b != null) {
                Look look = scaled(layer.look(layer.bubblePresence), vis);
                if (look.alpha() > 0.003f) {
                    r.pushClip(bl, 0, br - bl, bh, Math.min(bh, br - bl) / 2);
                    float cx = (bl + br) / 2;
                    float s = Math.clamp((br - bl) / BUBBLE_W, 0.2f, 1.2f);
                    r.push();
                    r.translate(cx, bh / 2);
                    r.scale(s * look.scale(), s * look.scale());
                    layer.presentation.b.bubble(r, look);
                    r.pop();
                    r.popClip();
                }
            }
        }

        // the sensor housing never moves and hides whatever slides under it
        r.rect(-IDLE_W / 2, 0, IDLE_W, IDLE_H, IDLE_H / 2, black);
        r.pop();
    }

    private static Look scaled(Look look, float vis) {
        return new Look(look.alpha() * vis, look.blur(), look.scale());
    }

    private float keylineFactor(double now) {
        double t = now - keylineDipAt;
        if (t < 0 || t > IslandMotion.KEYLINE_BACK_AT) return 1;
        if (t < IslandMotion.KEYLINE_DIP_AT) return (float) (1 - (1 - IslandMotion.KEYLINE_DIP) * t / IslandMotion.KEYLINE_DIP_AT);
        return (float) (IslandMotion.KEYLINE_DIP + (1 - IslandMotion.KEYLINE_DIP) * (t - IslandMotion.KEYLINE_DIP_AT) / (IslandMotion.KEYLINE_BACK_AT - IslandMotion.KEYLINE_DIP_AT));
    }

    /**
     * The gooey neck between the pill's right end and the capsule's left end while they part: a
     * metaball field of the two end circles, drawn as thin columns, that thins to nothing as the gap
     * reaches {@link #BRIDGE_GAP}.
     */
    private static void neck(Renderer2D r, float pillRight, float pillTop, float pillHeight, float bubbleLeft, float bubbleHeight, int color) {
        float gap = bubbleLeft - pillRight;
        if (gap <= -bubbleHeight || gap >= BRIDGE_GAP) return;
        float r1 = pillHeight / 2;
        float r2 = bubbleHeight / 2;
        float c1x = pillRight - r1;
        float c1y = pillTop + r1;
        float c2x = bubbleLeft + r2;
        float c2y = r2;
        // the field's falloff is chosen so two equal ends stop touching at the bridge's maximum gap
        double power = Math.log(2) / Math.log(1 + BRIDGE_GAP / (r1 + r2));
        float step = 0.5f;
        for (float x = c1x; x < c2x; x += step) {
            float cy = c1y + (c2y - c1y) * (x - c1x) / Math.max(c2x - c1x, 1e-3f);
            // the neck's half height at this column: the highest y where the field still reaches 1
            float lo = 0;
            float hi = Math.max(r1, r2);
            if (field(x, cy, c1x, c1y, r1, c2x, c2y, r2, power) < 1) continue;
            for (int i = 0; i < 10; i++) {
                float mid = (lo + hi) / 2;
                if (field(x, cy - mid, c1x, c1y, r1, c2x, c2y, r2, power) >= 1) lo = mid;
                else hi = mid;
            }
            r.rect(x, cy - lo, step + 0.05f, lo * 2, 0, color);
        }
    }

    private static double field(float x, float y, float c1x, float c1y, float r1, float c2x, float c2y, float r2, double power) {
        double d1 = Math.max(1e-3, Math.hypot(x - c1x, y - c1y));
        double d2 = Math.max(1e-3, Math.hypot(x - c2x, y - c2y));
        return Math.pow(r1 / d1, power) + Math.pow(r2 / d2, power);
    }

    /** Draws a layer's content: each slot keeps its place as a fraction of the current shape and scales with it. */
    private void drawMain(Renderer2D r, Layer layer, Look look, float l, float top, float w, float h) {
        Presentation p = layer.presentation;
        Geometry rest = layer.rest;
        if (p.a == null) return;
        float follow = Math.clamp((float) Math.sqrt((w / Math.max(rest.width(), 1)) * (h / Math.max(rest.height, 1))), 0.2f, 2.5f);
        switch (p.kind) {
            case COMPACT -> {
                float leadX = rest.left + EDGE_PADDING + p.a.leadingWidth() / 2;
                float trailX = rest.right - EDGE_PADDING - p.a.trailingWidth() / 2;
                slot(r, rest, leadX, rest.height / 2, l, top, w, h, follow, look, () -> p.a.leading(r, look));
                slot(r, rest, trailX, rest.height / 2, l, top, w, h, follow, look, () -> p.a.trailing(r, look));
            }
            case SPLIT -> {
                float leadX = rest.left + SPLIT_OUTER + p.a.leadingWidth() / 2;
                float trailX = rest.left + SPLIT_OUTER + p.a.leadingWidth() + SPLIT_GAP + p.a.trailingWidth() / 2;
                slot(r, rest, leadX, rest.height / 2, l, top, w, h, follow, look, () -> p.a.leading(r, look));
                slot(r, rest, trailX, rest.height / 2, l, top, w, h, follow, look, () -> p.a.trailing(r, look));
            }
            case EXPANDED -> {
                for (IslandActivity.Region region : p.a.expanded(rest.width(), rest.height)) {
                    slot(r, rest, rest.left + region.x(), region.y(), l, top, w, h, follow, look, () -> region.drawer().draw(r, look));
                }
            }
            default -> {
            }
        }
    }

    private static void slot(Renderer2D r, Geometry rest, float x, float y, float l, float top, float w, float h, float follow, Look look, Runnable draw) {
        float fx = (x - rest.left) / Math.max(rest.width(), 1);
        float fy = y / Math.max(rest.height, 1);
        float s = follow * look.scale();
        r.push();
        r.translate(l + fx * w, top + fy * h);
        r.scale(s, s);
        draw.run();
        r.pop();
    }
}
