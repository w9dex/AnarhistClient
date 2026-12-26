package dev.core.module.setting;

import com.google.gson.JsonElement;
import dev.ui.kit.Lang;

import java.util.List;

public final class LanguageSetting extends ModeSetting {
    public static final String ENGLISH = "English";
    public static final String RUSSIAN = "Русский";

    public LanguageSetting() {
        super("Language", "Language of the menu, the HUD and the music player, the same as the EN/RU button in the header",
            ENGLISH, List.of(ENGLISH, RUSSIAN));
    }

    private void sync() {
        this.value = Lang.russian() ? RUSSIAN : ENGLISH;
    }

    @Override
    public String get() {
        sync();
        return value;
    }

    @Override
    public boolean is(String mode) {
        sync();
        return value.equals(mode);
    }

    @Override
    public void set(String value) {
        sync();
        super.set(value);
        Lang.set(RUSSIAN.equals(this.value));
    }

    @Override
    public void cycle(int direction) {
        sync();
        super.cycle(direction);
    }

    @Override
    public void reset() {
    }

    @Override
    public boolean load(JsonElement element) {
        return true;
    }
}
