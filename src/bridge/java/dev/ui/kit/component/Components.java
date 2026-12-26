package dev.ui.kit.component;

import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.KeybindSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.module.setting.Setting;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

public final class Components {
    private static final Map<Class<?>, Function<Setting<?>, Component<?>>> FACTORIES = new HashMap<>();

    static {
        register(BooleanSetting.class, BooleanComponent::new);
        register(NumberSetting.class, SliderComponent::new);
        register(ModeSetting.class, ModeComponent::new);
        register(MultiModeSetting.class, MultiModeComponent::new);
        register(ColorSetting.class, ColorComponent::new);
        register(KeybindSetting.class, KeybindComponent::new);
        register(dev.core.module.setting.PreviewSetting.class, PreviewComponent::new);
        register(dev.core.module.setting.TextSetting.class, TextComponent::new);
    }

    private Components() {
    }

    @SuppressWarnings("unchecked")
    public static <S extends Setting<?>> void register(Class<S> type, Function<S, ? extends Component<S>> factory) {
        FACTORIES.put(type, setting -> factory.apply((S) setting));
    }

    public static boolean supports(Setting<?> setting) {
        for (Class<?> klass = setting.getClass(); klass != null; klass = klass.getSuperclass()) {
            if (FACTORIES.containsKey(klass)) return true;
        }
        return false;
    }

    public static Component<?> create(Setting<?> setting) {
        for (Class<?> klass = setting.getClass(); klass != null; klass = klass.getSuperclass()) {
            Function<Setting<?>, Component<?>> factory = FACTORIES.get(klass);
            if (factory != null) return factory.apply(setting);
        }

        throw new IllegalArgumentException("No GUI component for " + setting.getClass().getName());
    }
}
