package dev.core.config;

import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public final class Profile {
    private static final Profile INSTANCE = new Profile();

    private Profile() {
    }

    public static Profile get() {
        return INSTANCE;
    }

    public String name() {
        return Minecraft.getInstance().getUser().getName();
    }

    public Identifier avatar() {
        return Theme.AVATAR;
    }
}
