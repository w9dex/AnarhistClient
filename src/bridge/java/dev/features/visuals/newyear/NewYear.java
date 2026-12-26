package dev.features.visuals.newyear;

import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.ui.kit.Snow;
import org.jspecify.annotations.Nullable;

public class NewYear extends Module {
    public final BooleanSetting menuSnow = add(new BooleanSetting("Menu snow", "Snow falls behind and in front of the menu", true));
    public final BooleanSetting hudSnow = add(new BooleanSetting("HUD snow", "Snow piles up on the HUD panels", true));
    public final NumberSetting density = add(new NumberSetting("Density", "How much snow falls", 1, 0.2, 3, 0.05));
    public final NumberSetting wind = add(new NumberSetting("Wind", "Which way and how hard the wind blows", 0.35, -1, 1, 0.05));
    public final BooleanSetting piles = add(new BooleanSetting("Snow piles", "Snow lands on the panels and piles up on their top edges", true));
    public final BooleanSetting crumble = add(new BooleanSetting("Crumble", "Snow crumbles off when the mouse digs through it or a panel moves, flakes the mouse hits fall apart", true));
    public final BooleanSetting hats = add(new BooleanSetting("Santa hats", "Santa hats on the logos and the avatar", true));

    public static final Snow MENU = new Snow();
    public static final Snow TITLE = new Snow();
    public static final Snow HUD = new Snow();

    public NewYear() {
        super("NewYear", "Snow, piles that crumble and Santa hats all over the client", Category.RENDER);
        alias("Christmas", "Snow", "Winter");
    }

    @Override
    public boolean enabledByDefault() {
        return true;
    }

    @Override
    protected void onDisable() {
        MENU.clear();
        TITLE.clear();
        HUD.clear();
    }

    public static @Nullable NewYear get() {
        if (dev.boot.Ruhtles.MODULES == null) return null;
        try {
            NewYear module = dev.boot.Ruhtles.MODULES.get(NewYear.class);
            return module != null && module.isEnabled() ? module : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public void configure(Snow snow) {
        snow.crumble = crumble.isEnabled();
    }

    public static boolean hatsOn() {
        NewYear module = get();
        return module != null && module.hats.isEnabled();
    }
}
