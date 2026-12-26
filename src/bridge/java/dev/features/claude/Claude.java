package dev.features.claude;

import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;

public class Claude extends Module {
    public final NumberSetting scale = add(new NumberSetting("Scale", "How big Clawd is", 1.0, 0.5, 2.0, 0.05));
    public final BooleanSetting sleep = add(new BooleanSetting("Sleep", "Falls asleep while you stand still", true));
    public final NumberSetting sleepDelay = add(new NumberSetting("Sleep Delay", "Seconds of standing still before it sleeps", 6, 2, 60, 1)
        .visibleWhen(sleep::isEnabled));
    public final BooleanSetting building = add(new BooleanSetting("Building", "Hard hat and hammer while you mine or place blocks", true));
    public final BooleanSetting typing = add(new BooleanSetting("Typing", "Opens a laptop while chat or a screen is open", true));
    public final BooleanSetting alerts = add(new BooleanSetting("Alerts", "Jumps with a \"!\" when you get hurt", true));
    public final BooleanSetting mentions = add(new BooleanSetting("Mentions", "Jumps with a \"!\" when someone writes your name in chat", true));
    public final BooleanSetting reactions = add(new BooleanSetting("Click Reactions", "Right click Clawd for a random animation", true));
    public final BooleanSetting lighting = add(new BooleanSetting("Lighting", "Darker in dark places, like a real mob", true));
    public final BooleanSetting shadow = add(new BooleanSetting("Shadow", "A soft shadow under it", true));

    public Claude() {
        super("Claude", "Clawd the companion: follows you, sleeps, builds, types and reacts", Category.MISC);
        alias("Clawd");
    }
}
