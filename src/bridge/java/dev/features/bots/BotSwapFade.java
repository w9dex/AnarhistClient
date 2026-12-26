package dev.features.bots;

import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.core.event.render.RenderOverlayEvent;
import dev.lib.Color;

/**
 * A control swap points the level renderer at another world, which rebuilds it from scratch for a few frames. A short
 * fade from black covers that rebuild so the swap doesn't look like a broken blink.
 */
public final class BotSwapFade {
    private static final BotSwapFade INSTANCE = new BotSwapFade();
    private static final long HOLD_MILLIS = 60;
    private static final long FADE_MILLIS = 200;
    private static volatile long startedAt;

    private BotSwapFade() {
    }

    public static void install() {
        Ruhtles.EVENT_BUS.subscribe(INSTANCE);
    }

    static void start() {
        startedAt = System.currentTimeMillis();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onRender(RenderOverlayEvent event) {
        long elapsed = System.currentTimeMillis() - startedAt;
        if (startedAt == 0 || elapsed > HOLD_MILLIS + FADE_MILLIS) return;
        float alpha = elapsed < HOLD_MILLIS ? 1 : 1 - (float) (elapsed - HOLD_MILLIS) / FADE_MILLIS;
        event.renderer.rect(0, 0, event.renderer.width(), event.renderer.height(), 0, Color.withAlpha(Color.BLACK, Math.max(0, alpha) * 0.9f));
    }
}
