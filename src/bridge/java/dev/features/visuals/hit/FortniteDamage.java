package dev.features.visuals.hit;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import dev.game.combat.CombatMemory;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.world.Projector;
import dev.lib.Color;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Big bold damage numbers that pop out of the target and drift up, like in a battle royale. */
public class FortniteDamage extends Module {
    private static final float LIFE = 1.1f;

    private final ColorSetting normal = add(new ColorSetting("Color", "Normal hits", 0xFFFFFFFF));
    private final ColorSetting crit = add(new ColorSetting("Crit Color", "Critical hits", 0xFFFFD23B));
    private final ColorSetting kill = add(new ColorSetting("Kill Color", "The hit that kills", 0xFF4FC3FF));
    private final BooleanSetting all = add(new BooleanSetting("All Damage", "Also damage you did not deal", false));
    private final BooleanSetting decimals = add(new BooleanSetting("Decimals", "Show tenths for small hits", true));
    private final NumberSetting scale = add(new NumberSetting("Scale", "", 1, 0.5, 2.5, 0.05));

    private record Number(Vec3 at, String text, int kind, long start, float drift) {
    }

    private final List<Number> numbers = new ArrayList<>();
    private final Map<Integer, Float> health = new HashMap<>();

    public FortniteDamage() {
        super("FortniteDamage", "Big bold damage numbers that pop out of your target", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        numbers.clear();
        health.clear();
    }

    @EventHandler
    private void onWorld(WorldChangeEvent event) {
        numbers.clear();
        health.clear();
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        numbers.clear();
        health.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Map<Integer, Float> seen = new HashMap<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || living == mc.player || living.distanceToSqr(mc.player) > 48 * 48) continue;
            float now = dev.features.visuals.esp.ScoreboardHealth.health(living);
            seen.put(living.getId(), now);
            Float before = health.get(living.getId());
            if (before == null || now >= before - 0.01f) continue;
            if (!all.isEnabled() && !CombatMemory.get().wasHitRecently(living)) continue;
            boolean critical = CombatMemory.get().lastAttackCrit() && CombatMemory.get().wasHitRecently(living);
            int kind = now <= 0.01f || living.isDeadOrDying() ? 2 : critical ? 1 : 0;
            show(living, before - now, kind);
        }
        health.clear();
        health.putAll(seen);
    }

    /** Spawns a number over an entity; also used by the game tests. */
    public void show(LivingEntity living, float damage, int kind) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Vec3 at = living.position().add((random.nextDouble() - 0.5) * 0.6, living.getBbHeight() * (0.75 + random.nextDouble() * 0.25), (random.nextDouble() - 0.5) * 0.6);
        String text = !decimals.isEnabled() || damage >= 10 ? String.format(Locale.ROOT, "%.0f", Math.max(1, damage)) : String.format(Locale.ROOT, "%.1f", damage);
        numbers.add(new Number(at, text, kind, System.currentTimeMillis(), (float) (random.nextDouble() - 0.5)));
        if (numbers.size() > 40) numbers.removeFirst();
    }

    @EventHandler
    private void onRenderHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (numbers.isEmpty() || mc.gui.hud.isHidden()) return;
        long now = System.currentTimeMillis();
        Renderer2D r = event.renderer;
        for (Iterator<Number> iterator = numbers.iterator(); iterator.hasNext(); ) {
            Number number = iterator.next();
            float t = (now - number.start) / 1000f / LIFE;
            if (t >= 1) {
                iterator.remove();
                continue;
            }
            float rise = 1 - (1 - t) * (1 - t);
            float[] at = Projector.toScreen(number.at.add(0, rise * 0.7, 0));
            if (at == null) continue;
            float seconds = t * LIFE;
            // a quick overshoot when it appears, then it settles and shrinks a little before fading
            float pop = seconds < 0.08f ? seconds / 0.08f * 1.55f : seconds < 0.2f ? 1.55f - (seconds - 0.08f) / 0.12f * 0.55f : 1 - (t - 0.18f) * 0.15f;
            float alpha = t > 0.72f ? 1 - (t - 0.72f) / 0.28f : 1;
            float base = number.kind == 0 ? 15 : 19;
            float size = base * scale.getFloat() * Math.max(0.01f, pop);
            int color = switch (number.kind) {
                case 1 -> crit.getColor();
                case 2 -> kill.getColor();
                default -> normal.getColor();
            };
            float x = at[0] + number.drift * 30 * rise - Theme.BOLD.width(number.text, size) / 2;
            float y = Theme.textY(Theme.BOLD, size, at[1]);
            r.push();
            float tilt = number.kind == 0 ? 0 : -6;
            if (tilt != 0) r.rotate(tilt, at[0], at[1]);
            r.text(Theme.BOLD, number.text, x + size * 0.07f, y + size * 0.09f, size, Color.withAlpha(0xFF000000, alpha * 0.55f), 0.25f, 0.1f);
            r.text(Theme.BOLD, number.text, x, y, size, Color.withAlpha(0xFF0B0B12, alpha), 0.3f, 0);
            r.text(Theme.BOLD, number.text, x, y, size, Color.withAlpha(color, alpha));
            r.pop();
        }
    }
}
