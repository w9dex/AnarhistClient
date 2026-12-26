package dev.core.event.client;

import dev.core.module.Module;

public class ModuleToggleEvent {
    private static final ModuleToggleEvent INSTANCE = new ModuleToggleEvent();

    public Module module;
    public boolean enabled;

    public static ModuleToggleEvent get(Module module, boolean enabled) {
        INSTANCE.module = module;
        INSTANCE.enabled = enabled;
        return INSTANCE;
    }
}
