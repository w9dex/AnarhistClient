package dev.core.module;

import dev.boot.Ruhtles;
import dev.core.event.client.ModuleToggleEvent;
import dev.core.module.setting.KeybindSetting;
import dev.core.module.setting.Setting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public abstract class Module {
    public final String name;
    public final String description;
    public final Category category;
    public final KeybindSetting bind;
    public final dev.core.module.setting.ModeSetting bindMode;

    private final List<Setting<?>> settings = new ArrayList<>();
    private final List<String> aliases = new ArrayList<>();
    private boolean enabled;

    protected Module(String name, String description, Category category, int defaultKey) {
        this.name = name;
        this.description = description;
        this.category = category;
        this.bind = new KeybindSetting("Bind", "Key that toggles the module", defaultKey);
        this.bindMode = add(new dev.core.module.setting.ModeSetting("Bind Mode", "Toggle: a press turns it on and off. Hold: on while the key is held",
            "Toggle", java.util.List.of("Toggle", "Hold")).visibleWhen(() -> false));
    }

    protected Module(String name, String description, Category category) {
        this(name, description, category, KeybindSetting.NONE);
    }

    protected <S extends Setting<?>> S add(S setting) {
        settings.add(setting);
        return setting;
    }

    public List<Setting<?>> getSettings() {
        return Collections.unmodifiableList(settings);
    }

    protected void alias(String... names) {
        Collections.addAll(aliases, names);
    }

    public List<String> aliases() {
        return Collections.unmodifiableList(aliases);
    }

    public boolean savesEnabledState() {
        return true;
    }

    public boolean enabledByDefault() {
        return false;
    }

    public boolean isEnabled() {
        // Inside a bot's context a module running for that bot reads as enabled (see BotModules).
        return enabled || dev.features.bots.BotModules.forced(this);
    }

    public void toggle() {
        setEnabled(!enabled);
    }

    public void setEnabled(boolean enabled) {
        if (this.enabled == enabled) return;
        if (enabled && Ruhtles.MODULES != null && !Ruhtles.MODULES.available(this)) return;
        if (enabled && ModuleLocks.blocked(this)) return;
        this.enabled = enabled;

        if (enabled) {
            Ruhtles.EVENT_BUS.subscribe(this);
            onEnable();
        } else {
            Ruhtles.EVENT_BUS.unsubscribe(this);
            onDisable();
        }

        Ruhtles.EVENT_BUS.post(ModuleToggleEvent.get(this, enabled));
    }

    protected void onEnable() {
    }

    protected void onDisable() {
    }

    @Override
    public String toString() {
        return name;
    }
}
