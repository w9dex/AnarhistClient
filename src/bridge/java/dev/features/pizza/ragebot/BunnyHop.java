package dev.features.pizza.ragebot;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

public class BunnyHop extends Module {
    private final dev.core.module.setting.BooleanSetting bypass = add(new dev.core.module.setting.BooleanSetting("Anti Anti-Bhop",
        "The server takes your jump away for a moment after landing, this keeps it", true));
    private final dev.core.module.setting.BooleanSetting keepSprint = add(new dev.core.module.setting.BooleanSetting("Keep Sprint",
        "The server empties your food after a jump so you can not sprint, this keeps it full here", true));

    private static final net.minecraft.resources.Identifier ANTI_BHOP = net.minecraft.resources.Identifier.fromNamespaceAndPath("cstrike", "antibhop");

    public BunnyHop() {
        super("BunnyHop", "Hold jump to jump again the moment you land", Category.RAGEBOT);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        ((dev.mixin.entity.LivingEntityJumpAccessor) player).setNoJumpDelay(0);
        if (bypass.isEnabled()) {
            var jump = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.JUMP_STRENGTH);
            if (jump != null && jump.hasModifier(ANTI_BHOP)) jump.removeModifier(ANTI_BHOP);
        }
        if (keepSprint.isEnabled() && player.getFoodData().getFoodLevel() <= 6) player.getFoodData().setFoodLevel(20);
    }
}
