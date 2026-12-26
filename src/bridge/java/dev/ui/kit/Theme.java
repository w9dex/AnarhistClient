package dev.ui.kit;

import dev.boot.Ruhtles;
import dev.features.visuals.screen.ClickGui;
import dev.lib.Color;
import dev.gfx.canvas.font.Font;
import dev.gfx.canvas.font.Fonts;
import net.minecraft.resources.Identifier;

public final class Theme {
    public static final Font BOLD = Fonts.SEMIBOLD;
    public static final Font MEDIUM = Fonts.MEDIUM;
    public static final Font REGULAR = Fonts.REGULAR;
    public static final float GLASS_BLUR = 2;
    public static final int GLASS = 0xA8000000;
    public static final float GLASS_SHADOW_SIZE = 16;
    public static final int GLASS_SHADOW = 0x99000000;

    public static final float CAP_HEIGHT = 0.727f;

    public static final float TITLE_SIZE = 16;
    public static final float SUBTITLE_SIZE = 11;
    public static final float NAME_SIZE = 12.5f;
    public static final float DESCRIPTION_SIZE = 10;
    public static final float LABEL_SIZE = 11;
    public static final float HINT_SIZE = 9;

    public static final int TEXT = 0xFFFFFFFF;
    public static final int TEXT_80 = 0xCCFFFFFF;
    public static final int LABEL = 0xA6FFFFFF;
    public static final int MUTED = 0x66FFFFFF;

    public static final int CARD = 0x0AFFFFFF;
    public static final int CARD_BORDER = 0x12FFFFFF;
    public static final int FIELD = 0x0FFFFFFF;
    public static final int FIELD_BORDER = 0x14FFFFFF;
    public static final int TRACK = 0x1AFFFFFF;
    public static final int KEY = 0x14FFFFFF;
    public static final int SWITCH_OFF = 0x26FFFFFF;
    public static final int KNOB_OFF = 0x99FFFFFF;
    public static final int CHECK_BORDER = 0x40FFFFFF;
    public static final int POPOVER = 0xF60C0C0E;
    public static final int ERROR = 0xFFFF6B6B;

    public static final Identifier LOGO = texture("gui/logo");
    public static final Identifier AVATAR = texture("gui/avatar");

    public int accent;
    public boolean glass;
    public boolean backgroundBlur;
    public String background = "Blur";
    public String openAnimation = "Unroll";
    public float blurStrength;
    public float scale;
    public float speed;
    public boolean descriptions;
    public boolean particles;

    private static final float ACCENT_SPEED = 10;
    private float accentRed = -1;
    private float accentGreen;
    private float accentBlue;
    private long lastUpdate;

    public static boolean russia() {
        return dev.boot.Ruhtles.MODULES.get(ClickGui.class).accentStyle.is("Russia");
    }

    public static void flag(dev.gfx.canvas.Renderer2D r, float x, float y, float width, float height, java.util.function.IntConsumer draw) {
        int[] colors = { 0xFFFFFFFF, 0xFF1C4FD8, 0xFFE0231B };
        float band = height / 3;
        for (int i = 0; i < 3; i++) {
            r.pushClip(x, y + band * i, width, band + (i < 2 ? 0.5f : 0));
            draw.accept(colors[i]);
            r.popClip();
        }
    }

    private static long accentMillis;
    private static int accentColor;

    /**
     * The accent as it looks right now. Asked for all over the drawing code, sometimes once per element, and the
     * answer only moves with the clock, so it is worked out once a millisecond; the value is the same either way.
     */
    public static int accentNow() {
        long millis = System.currentTimeMillis();
        if (millis == accentMillis) return accentColor;
        ClickGui module = dev.boot.Ruhtles.MODULES.get(ClickGui.class);
        int color = module.accentStyle.is("Static") ? Color.withAlpha(module.accent.getColor(), 255)
            : dev.gfx.world.ColorFx.color(module.accentStyle, module.accent, module.accent, 0, (millis % 10_000_000L) / 1000f);
        accentMillis = millis;
        accentColor = color;
        return color;
    }

    public static int accentAt(float position) {
        return accentAt(position, 1);
    }

    public static int accentAt(float position, float speed) {
        ClickGui module = dev.boot.Ruhtles.MODULES.get(ClickGui.class);
        if (module.accentStyle.is("Static")) return Color.withAlpha(module.accent.getColor(), 255);
        return dev.gfx.world.ColorFx.color(module.accentStyle, module.accent, module.accent, position, (System.currentTimeMillis() % 10_000_000L) / 1000f * speed);
    }

    public void update(ClickGui module) {
        updateAccent(accentNow());
        glass = module.style.is("Glass");
        background = module.background.get();
        backgroundBlur = background.equals("Blur");
        openAnimation = module.openAnimation.get();
        blurStrength = module.blurStrength.getFloat();
        if (!dev.ui.kit.component.SliderComponent.isHeld(module.scale)) scale = module.scale.getFloat();
        speed = 22 * module.animationSpeed.getFloat();
        descriptions = module.descriptions.isEnabled();
        particles = module.particles.isEnabled();
    }

    private void updateAccent(int target) {
        long now = System.nanoTime();
        float delta = lastUpdate == 0 ? 0 : Math.min((now - lastUpdate) / 1.0e9f, 0.1f);
        lastUpdate = now;
        if (accentRed < 0) {
            accentRed = Color.red(target);
            accentGreen = Color.green(target);
            accentBlue = Color.blue(target);
        } else {
            float step = 1 - (float) Math.exp(-ACCENT_SPEED * delta);
            accentRed += (Color.red(target) - accentRed) * step;
            accentGreen += (Color.green(target) - accentGreen) * step;
            accentBlue += (Color.blue(target) - accentBlue) * step;
        }
        accent = Color.rgba(Math.round(accentRed), Math.round(accentGreen), Math.round(accentBlue), 255);
    }

    public static int icon(int color) {
        int accent;
        try {
            accent = accentNow();
        } catch (RuntimeException e) {
            return color;
        }
        return Color.rgba(
            Color.red(accent) * Color.red(color) / 255,
            Color.green(accent) * Color.green(color) / 255,
            Color.blue(accent) * Color.blue(color) / 255,
            Color.alpha(color));
    }

    public int accent(float alpha) {
        return Color.multiplyAlpha(accent, alpha);
    }

    public int onAccent() {
        float luminance = (0.299f * Color.red(accent) + 0.587f * Color.green(accent) + 0.114f * Color.blue(accent)) / 255f;
        return luminance > 0.6f ? Color.BLACK : Color.WHITE;
    }

    public static float textY(Font font, float size, float centerY) {
        return centerY + CAP_HEIGHT * size / 2 - font.ascent(size);
    }

    public static float baseline(Font font, float size, float baseline) {
        return baseline - font.ascent(size);
    }

    public static Identifier texture(String path) {
        return Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "textures/" + path + ".png");
    }
}
