package asura.client.modules.impl.bridge;

import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.modules.setting.BooleanSetting;
import asura.client.modules.setting.ColorSetting;
import asura.client.modules.setting.BindSetting;
import asura.client.modules.setting.ModeSetting;
import asura.client.modules.setting.MultiSetting;
import asura.client.modules.setting.NumberSetting;
import asura.client.modules.setting.Setting;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Adapter exposing a source-client module through Asura's module list and configuration UI. */
public final class SourceBridgeModule extends Module {
    private final String sourceClass;
    private Object sourceModule;
    private final Map<Setting<?>, Object> settingLinks = new IdentityHashMap<>();
    private final Map<Setting<?>, Integer> colorAlpha = new IdentityHashMap<>();
    private boolean resolved;

    public SourceBridgeModule(String name, String description, Category category, String sourceClass) {
        super(name, description, category);
        this.sourceClass = sourceClass;
        bind.setMode(defaultBindMode());
        resolve();
    }

    /** Zoom is a hold key in the source client, so it starts that way here too. */
    @Override protected asura.client.bind.Bind.Mode defaultBindMode() {
        return sourceClass.endsWith(".Zoom") ? asura.client.bind.Bind.Mode.HOLD : asura.client.bind.Bind.Mode.TOGGLE;
    }

    private void resolve() {
        if (resolved) return;
        try {
            Class<?> boot = Class.forName("dev.boot.Ruhtles");
            Object manager = boot.getField("MODULES").get(null);
            if (manager == null) return;
            Class<?> type = Class.forName(sourceClass);
            Method get = manager.getClass().getMethod("get", Class.class);
            sourceModule = get.invoke(manager, type);
            if (sourceModule == null) return;
            resolved = true;
            boolean sourceEnabled = (boolean) sourceModule.getClass().getMethod("isEnabled").invoke(sourceModule);
            enabled = sourceEnabled;
            toggleAnim = sourceEnabled ? 1f : 0f;
            Object sourceSettings = sourceModule.getClass().getMethod("getSettings").invoke(sourceModule);
            if (sourceSettings instanceof Iterable<?> iterable) {
                for (Object setting : iterable) mirror(setting);
            }
        } catch (Throwable ignored) {
            sourceModule = null;
        }
    }

    private void mirror(Object source) {
        try {
            String name = String.valueOf(source.getClass().getField("name").get(source));
            // Asura already has Toggle/Hold in its own bind row
            if (name.equals("Bind Mode")) return;
            Object value = source.getClass().getMethod("get").invoke(source);
            Setting<?> local = null;
            if (isKind(source.getClass(), "BooleanSetting") && value instanceof Boolean b) {
                local = add(new BooleanSetting(name, b));
            } else if (isKind(source.getClass(), "NumberSetting") && value instanceof Number n) {
                double min = ((Number) source.getClass().getField("min").get(source)).doubleValue();
                double max = ((Number) source.getClass().getField("max").get(source)).doubleValue();
                double step = ((Number) source.getClass().getField("step").get(source)).doubleValue();
                if (max > min && step > 0) local = add(new NumberSetting(name, n.doubleValue(), min, max, step));
            } else if (isKind(source.getClass(), "ModeSetting") && value instanceof String mode) {
                @SuppressWarnings("unchecked") List<String> modes = (List<String>) source.getClass().getField("modes").get(source);
                if (modes != null && !modes.isEmpty()) local = add(new ModeSetting(name, modes.contains(mode) ? mode : modes.get(0), modes.toArray(String[]::new)));
            } else if (isKind(source.getClass(), "KeybindSetting") && value instanceof Number key) {
                BindSetting bind = add(new BindSetting(name, () -> { }));
                int raw = key.intValue();
                if (raw >= 100000) bind.bind().setMouse(raw - 100000);
                else if (raw >= 0) bind.bind().setKeyboard(raw);
                local = bind;
            } else if (isKind(source.getClass(), "MultiModeSetting") && value instanceof Set<?> selected) {
                @SuppressWarnings("unchecked") List<String> modes = (List<String>) source.getClass().getField("modes").get(source);
                List<String> defaults = new ArrayList<>();
                for (Object item : selected) if (item instanceof String s) defaults.add(s);
                if (modes != null && !modes.isEmpty()) local = add(new MultiSetting(name, defaults, modes.toArray(String[]::new)));
            } else if (isKind(source.getClass(), "ColorSetting") && value instanceof Number color) {
                local = add(new ColorSetting(name, color.intValue()));
                colorAlpha.put(local, color.intValue() & 0xFF000000);
            }
            if (local != null) settingLinks.put(local, source);
        } catch (Throwable ignored) {
            // Preview and text widgets have no equivalent control in Asura; source defaults are preserved.
        }
    }

    private static boolean isKind(Class<?> type, String simpleName) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            if (current.getSimpleName().equals(simpleName)) return true;
        }
        return false;
    }

    private void syncSettings() {
        for (Map.Entry<Setting<?>, Object> entry : settingLinks.entrySet()) {
            try {
                Object value = entry.getKey().get();
                Object source = entry.getValue();
                if (entry.getKey() instanceof BindSetting bindSetting) {
                    asura.client.bind.Bind bind = bindSetting.bind();
                    int key = bind.isUnbound() ? -1 : (bind.isMouse() ? 100000 + bind.key() : bind.key());
                    Method setter = source.getClass().getMethod("set", Object.class);
                    setter.invoke(source, key);
                } else {
                    if (entry.getKey() instanceof ColorSetting && value instanceof Number rgb) {
                        value = (colorAlpha.getOrDefault(entry.getKey(), 0xFF000000) | (rgb.intValue() & 0x00FFFFFF));
                    }
                    Method setter = source.getClass().getMethod("set", Object.class);
                    setter.invoke(source, value);
                }
            } catch (NoSuchMethodException ignored) {
                try {
                    Object source = entry.getValue();
                    Method setter = source.getClass().getMethod("set", double.class);
                    setter.invoke(source, ((Number) entry.getKey().get()).doubleValue());
                } catch (Throwable ignoredAgain) { }
            } catch (Throwable ignored) { }
        }
    }

    @Override protected void onEnable() {
        resolve();
        if (sourceModule == null) return;
        syncSettings();
        try { sourceModule.getClass().getMethod("setEnabled", boolean.class).invoke(sourceModule, true); }
        catch (Throwable ignored) { }
    }

    @Override protected void onDisable() {
        resolve();
        if (sourceModule == null) return;
        try { sourceModule.getClass().getMethod("setEnabled", boolean.class).invoke(sourceModule, false); }
        catch (Throwable ignored) { }
    }

    @Override protected void onTick() {
        resolve();
        if (sourceModule != null && enabled) {
            syncSettings();
            try { sourceModule.getClass().getMethod("setEnabled", boolean.class).invoke(sourceModule, true); }
            catch (Throwable ignored) { }
        }
    }
}
