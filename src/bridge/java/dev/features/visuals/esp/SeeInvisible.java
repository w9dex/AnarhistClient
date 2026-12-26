package dev.features.visuals.esp;

import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

public class SeeInvisible extends Module {
    private final NumberSetting opacity = add(new NumberSetting("Opacity", "How visible the invisible ones are", 0.5, 0.05, 1, 0.05));
    private final BooleanSetting players = add(new BooleanSetting("Players", "Invisible players", true));
    private final BooleanSetting mobs = add(new BooleanSetting("Mobs", "Invisible mobs and other entities", true));
    private final BooleanSetting self = add(new BooleanSetting("Self", "Yourself while invisible, in third person", true));

    private static volatile @Nullable SeeInvisible instance;

    public SeeInvisible() {
        super("SeeInvisible", "Shows invisible players and mobs see-through", Category.RENDER);
        instance = this;
    }

    public static boolean reveals(Entity entity) {
        SeeInvisible module = instance;
        if (module == null || !module.isEnabled()) return false;
        if (entity == Minecraft.getInstance().player) return module.self.isEnabled();
        return entity instanceof Player ? module.players.isEnabled() : module.mobs.isEnabled();
    }

    public static int tint(int vanilla) {
        SeeInvisible module = instance;
        if (module == null || !module.isEnabled()) return vanilla;
        return Math.round(module.opacity.getFloat() * 255) << 24 | 0xFFFFFF;
    }
}
