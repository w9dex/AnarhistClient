package dev.features.visuals.screen;

import dev.features.visuals.world.Sparkles;
import com.mojang.blaze3d.platform.InputConstants;
import dev.ui.clickgui.ClickGuiScreen;
import dev.boot.HotReload;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;

import java.util.List;

public class ClickGui extends Module {
    public final ModeSetting mode = add(new ModeSetting("Client Mode", "Standard: every module. CherryPizza: only what that server allows, with its own modules",
        "Standard", List.of("Standard", "CherryPizza")));
    public final ModeSetting look = add(new ModeSetting("Interface", "The look of the HUD, the nametags and the menu: the new one or the old one",
        "New", List.of("New", "Old"))).visibleWhen(() -> false);
    public final ModeSetting musicLook = add(new ModeSetting("Music panel", "The music window: the old one follows what plays on the system and opens tracks from the catalog, the new one is the own player",
        "Old", List.of("Old", "New")));
    public final dev.core.module.setting.LanguageSetting language = add(new dev.core.module.setting.LanguageSetting());
    public final ColorSetting accent = add(new ColorSetting("Accent", "Main color of the interface, white like the design by default", 0xFFFFFFFF).withoutTheme());
    public final ModeSetting accentStyle = add(new ModeSetting("Accent style",
        "Static: the accent color. Sakura, Torii, Matcha: Japanese palettes that flow. Russia: white, blue and red. Rainbow: every color in turn",
        "Russia", List.of("Static", "Russia", "Sakura", "Torii", "Matcha", "Rainbow")));
    public final ModeSetting style = add(new ModeSetting("Style", "Glass: the sidebar shows the blurred game behind it", "Glass", List.of("Glass", "Solid")));
    public final ModeSetting openAnimation = add(new ModeSetting("Open animation", "How the menu shows up: unrolls from the sidebar, slides up, fades in or gathers from sakura petals",
        "Unroll", List.of("Unroll", "Slide", "Fade", "Sakura")));
    public final ModeSetting background = add(new ModeSetting("Background", "What is behind the menu: the game blurred, dimmed, dimmed with falling sakura petals, or as it is",
        "Blur", List.of("Blur", "Dim", "Sakura", "None")));
    public final NumberSetting blurStrength = add(new NumberSetting("Blur strength", "How strong the blur is", 3, 0.5, 6, 0.1));
    public final NumberSetting scale = add(new NumberSetting("Scale", "Size of the interface", 1, 0.6, 1.6, 0.05));
    public final NumberSetting animationSpeed = add(new NumberSetting("Animation speed", "How fast panels and switches move", 1, 0.25, 3, 0.05));
    public final BooleanSetting descriptions = add(new BooleanSetting("Descriptions", "Shows what a setting does when hovering it", true));
    public final BooleanSetting particles = add(new BooleanSetting("Particles", "Sparkles and hearts in the menu", true));
    public final BooleanSetting browser = add(new BooleanSetting("Browser", "Runs the built-in Chromium browser. Off closes its pages so it does not eat memory and CPU in the background", true)
            .onChange(on -> { if (!on) dev.features.browser.BrowserPanel.closeViews(); }));
    public final dev.core.module.setting.KeybindSetting radialKey = add(new dev.core.module.setting.KeybindSetting("Radial menu",
        "Hold it in game: your favorite modules in a circle, the mouse picks one, letting go toggles it", dev.core.module.setting.KeybindSetting.NONE));

    private ClickGuiScreen screen;
    private String lastMode = "Standard";
    private int screenGeneration;

    public ClickGui() {
        super("ClickGUI", "The menu you are looking at", Category.RENDER, InputConstants.KEY_RSHIFT);
        blurStrength.visibleWhen(() -> background.is("Blur"));
        dev.ui.clickgui.RadialMenu.install(this);
        mode.onChange(value -> {
            if (dev.boot.Ruhtles.MODULES == null) return;
            boolean switching = dev.boot.Ruhtles.CONFIGS == null || !dev.boot.Ruhtles.CONFIGS.isLoading();
            if (switching && lastMode != null && !lastMode.equals(value)) ModeStates.remember(lastMode);
            lastMode = value;
            for (Module module : dev.boot.Ruhtles.MODULES.getAll()) {
                if (module.isEnabled() && !dev.boot.Ruhtles.MODULES.available(module)) module.setEnabled(false);
            }
            if (switching) ModeStates.restore(value);
            Minecraft mc = Minecraft.getInstance();
            boolean open = screen != null && mc.gui != null && mc.gui.screen() == screen;
            screen = null;
            if (open) mc.execute(() -> {
                screen = new ClickGuiScreen(this);
                screen.openSettings();
                mc.gui.setScreen(screen);
            });
        });
    }

    @Override
    public boolean savesEnabledState() {
        return false;
    }

    @Override
    public void toggle() {
        boolean shown = screen != null && Minecraft.getInstance().gui.screen() == screen;
        if (isEnabled() && !shown) setEnabled(false);
        setEnabled(!shown);
    }

    @Override
    protected void onEnable() {
        if (Minecraft.getInstance().gui.screen() instanceof net.minecraft.client.gui.screens.PauseScreen) {
            Minecraft.getInstance().execute(() -> setEnabled(false));
            return;
        }
        dev.lib.Trace.log("gui", "menu opens" + (screen == null ? ", built new" : ""));
        if (screen == null || screenGeneration != HotReload.generation()) {
            screen = new ClickGuiScreen(this);
            screenGeneration = HotReload.generation();
        }
        Minecraft.getInstance().gui.setScreen(screen);
    }

    @Override
    protected void onDisable() {
        dev.lib.Trace.log("gui", "menu closes");
        Minecraft minecraft = Minecraft.getInstance();
        if (screen != null && minecraft.gui.screen() == screen) screen.onClose();
    }
}
