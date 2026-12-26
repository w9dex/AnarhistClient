package dev.features.movement;

import dev.core.event.render.RenderHudEvent;
import dev.ui.kit.Animation;
import dev.ui.kit.Theme;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

public class ElytraHelper extends Module {
    private static final int SAKURA = 0xFFFFB0CB;
    private static final int DANGER = 0xFFFF4A4A;

    private final BooleanSetting warning = add(new BooleanSetting("Warning", "Warn when the ground comes too fast", true));

    private final Animation shown = new Animation(0);
    private final Animation danger = new Animation(0);
    private long lastFrame;
    private final long start = System.currentTimeMillis();

    public ElytraHelper() {
        super("ElytraHelper", "Speed, height and a ground warning while gliding", Category.MOVEMENT);
    }

    private static double groundDistance(LocalPlayer player) {
        Vec3 from = player.position();
        Vec3 to = from.add(0, -256, 0);
        BlockHitResult hit = player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
        return hit.getType() == HitResult.Type.MISS ? Double.MAX_VALUE : from.y - hit.getLocation().y;
    }

    @EventHandler
    private void onRender(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        boolean flying = player != null && player.isFallFlying() && mc.gui.screen() == null && !mc.gui.hud.isHidden();
        float in = shown.update(flying ? 1 : 0, delta, 10);
        if (in <= 0.01f || player == null) return;

        Vec3 motion = player.getDeltaMovement();
        double speed = motion.length() * 20;
        double ground = groundDistance(player);
        double sink = -motion.y * 20;
        boolean risky = warning.isEnabled() && sink > 4 && ground < 256 && ground / sink < 2.2;
        float alarm = danger.update(risky ? 1 : 0, delta, 12);
        float time = (System.currentTimeMillis() - start) / 1000f;

        Renderer2D r = event.renderer;
        float w = 150;
        float h = 34;
        float x = r.width() / 2 - w / 2;
        float y = r.height() / 2 + 26 + (1 - Animation.easeOutBack(in)) * 10;
        r.pushAlpha(Math.min(1, in * 1.4f));
        r.rect(x, y, w, h, 8, 0xCC000000);
        if (alarm > 0.01f) r.outline(x, y, w, h, 8, 1, Color.withAlpha(DANGER, alarm * (0.6f + 0.4f * (float) Math.sin(time * 14))));

        stat(r, x + 25, y + 13, String.format(Locale.ROOT, "%.0f", speed), "m/s", 0xFFFFFFFF);
        stat(r, x + 75, y + 13, ground == Double.MAX_VALUE ? "--" : String.format(Locale.ROOT, "%.0f", ground), "height", risky ? DANGER : 0xFFFFFFFF);
        stat(r, x + 125, y + 13, String.format(Locale.ROOT, "%.0f°", -player.getXRot()), "pitch", 0xFFFFFFFF);

        float barX = x + 12;
        float barW = w - 24;
        float barY = y + h - 6;
        r.rect(barX, barY, barW, 1.2f, 0.6f, 0x26FFFFFF);
        float pitch = Math.clamp(-player.getXRot() / 90f, -1, 1);
        float mark = barX + barW / 2 + pitch * barW / 2;
        int markColor = Color.lerp(SAKURA, DANGER, alarm);
        r.rect(Math.min(mark, barX + barW / 2), barY - 0.4f, Math.abs(mark - (barX + barW / 2)), 2, 1, Color.withAlpha(markColor, 0.6f));
        r.circle(mark, barY + 0.6f, 2.2f, markColor);

        if (alarm > 0.01f) {
            String text = "PULL UP";
            float size = 11;
            float tw = Theme.BOLD.width(text, size);
            float pulse = 0.7f + 0.3f * (float) Math.sin(time * 14);
            r.text(Theme.BOLD, text, r.width() / 2 - tw / 2, Theme.textY(Theme.BOLD, size, y - 10), size, Color.withAlpha(DANGER, alarm * pulse));
        }
        r.popAlpha();
    }

    private static void stat(Renderer2D r, float centerX, float centerY, String value, String label, int color) {
        float vw = Theme.MEDIUM.width(value, 11);
        r.text(Theme.MEDIUM, value, centerX - vw / 2, Theme.textY(Theme.MEDIUM, 11, centerY - 2), 11, color);
        float lw = Theme.MEDIUM.width(label, 7);
        r.text(Theme.MEDIUM, label, centerX - lw / 2, Theme.textY(Theme.MEDIUM, 7, centerY + 9), 7, 0x8CFFFFFF);
    }
}
