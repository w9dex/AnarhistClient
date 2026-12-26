package dev.gfx.canvas.font;

public final class Fonts {
    public static final Font REGULAR = load("Inter-Regular");
    public static final Font MEDIUM = load("Inter-Medium");
    public static final Font SEMIBOLD = load("Inter-SemiBold");
    /** JetBrains Mono (OFL, see JetBrainsMono-OFL.txt): fixed advance, for code. */
    public static final Font MONO = load("JetBrainsMono-Regular");

    private Fonts() {
    }

    private static Font load(String name) {
        return Font.fromClasspath("/assets/ruhtles/fonts/" + name + ".ttf");
    }
}
