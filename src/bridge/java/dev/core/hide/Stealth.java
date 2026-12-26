package dev.core.hide;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.Set;

/**
 * Hides mods from the Mod Menu list. Mod Menu keeps its list in the static maps {@code MODS} and {@code ROOT_MODS};
 * the hidden ids are removed from both. This only happens once the client is unhooked ({@code !Hooks.active}); until
 * then the mod shows in Mod Menu as normal. Called every client tick.
 */
public final class Stealth {
    /** Mod ids to drop from Mod Menu once unhooked. */
    private static final Set<String> MOD_MENU = Set.of("dev");

    private static boolean done;

    private Stealth() {
    }

    public static void tick() {
        // Only hide our mod from Mod Menu after .unhook; before that it stays visible.
        if (done || Hooks.active) return;
        try {
            Class<?> modMenu = Class.forName("com.terraformersmc.modmenu.ModMenu");
            boolean removed = false;
            for (String name : new String[] { "MODS", "ROOT_MODS" }) {
                try {
                    Field field = modMenu.getField(name);
                    if (field.get(null) instanceof Map<?, ?> map && !map.isEmpty()) {
                        for (String id : MOD_MENU) map.remove(id);
                        removed = true;
                    }
                } catch (NoSuchFieldException ignored) {
                }
            }
            if (removed) done = true;
        } catch (ClassNotFoundException missing) {
            done = true;
        } catch (Throwable ignored) {
        }
    }
}
