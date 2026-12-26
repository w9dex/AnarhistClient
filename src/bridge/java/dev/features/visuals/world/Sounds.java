package dev.features.visuals.world;

import dev.features.visuals.screen.Notifications;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.ClientSounds;
import net.minecraft.client.Minecraft;

public class Sounds extends Module {
    private final NumberSetting volume = add(new NumberSetting("Volume", "Follows the game's master volume too", 0.7, 0, 1, 0.05));
    private final dev.core.module.setting.ModeSetting hit = add(new dev.core.module.setting.ModeSetting("Hit Sound", "A sound when you hit something",
        "Off", java.util.List.of("Off", "Hit 1", "Hit 2", "Hit 3", "Hit 4")).visibleWhen(() -> !dev.features.pizza.logic.CherryPlayers.active()));
    private final NumberSetting hitVolume = add(new NumberSetting("Hit Volume", "How loud the hit sound is", 0.7, 0.05, 1, 0.05)
        .visibleWhen(() -> !this.hit.is("Off") && !dev.features.pizza.logic.CherryPlayers.active()));
    private final BooleanSetting gui = add(new BooleanSetting("Menu", "Sounds of the menu: pages, cards, settings, binds and typing", true));
    private final BooleanSetting notifications = add(new BooleanSetting("Notifications", "A small bell for notifications", true));

    private static final float NOTIFICATION_GAIN = 0.8f;
    private static final long PAIRED_SOUND_MS = 150;
    private static volatile Sounds instance;
    private static volatile long lastUi;

    public Sounds() {
        super("Sounds", "Japanese style sounds for the client", Category.RENDER);
        instance = this;
        volume.onChange(value -> ClientSounds.setVolume(value.floatValue()));
        hit.onChange(value -> {
            if (isEnabled() && audible()) playHit();
        });
    }

    @Override
    public boolean enabledByDefault() {
        return true;
    }

    @Override
    protected void onEnable() {
        ClientSounds.setVolume(volume.getFloat());
    }

    private static boolean on(BooleanSetting setting) {
        Sounds module = instance;
        return module != null && module.isEnabled() && setting.isEnabled();
    }

    public static void guiOpened() {
        ui(ClientSounds.Sound.GUI_OPEN);
    }

    public static void guiClosed() {
        ui(ClientSounds.Sound.GUI_CLOSE);
    }

    public static void ui(ClientSounds.Sound sound) {
        ui(sound, 1);
    }

    public static void ui(ClientSounds.Sound sound, float gain) {
        if (instance == null || !on(instance.gui)) return;
        lastUi = System.currentTimeMillis();
        ClientSounds.play(sound, gain);
    }

    public static void alert(ClientSounds.Sound sound) {
        if (instance == null || !on(instance.notifications)) return;
        lastUi = System.currentTimeMillis();
        ClientSounds.play(sound, NOTIFICATION_GAIN);
    }

    public static void notification(boolean error) {
        if (instance == null || !on(instance.notifications)) return;
        if (System.currentTimeMillis() - lastUi < PAIRED_SOUND_MS) return;
        ClientSounds.play(error ? ClientSounds.Sound.ERROR : ClientSounds.Sound.INFO, NOTIFICATION_GAIN);
    }

    @EventHandler
    private void onAttack(dev.core.event.entity.player.AttackEntityEvent event) {
        if (Minecraft.getInstance().level != null && !dev.features.pizza.logic.CherryPlayers.active()) playHit();
    }

    private void playHit() {
        if (hit.is("Off")) return;
        if (dev.features.pizza.logic.CherryPlayers.active()) return;
        ClientSounds.play("hit/hit_" + hit.get().substring(hit.get().length() - 1), hitVolume.getFloat());
    }

    private static boolean audible() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.gui != null && (mc.level != null || mc.gui.screen() != null);
    }

}
