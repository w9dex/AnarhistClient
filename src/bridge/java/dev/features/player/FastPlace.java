package dev.features.player;

import dev.core.event.game.TickEvent;
import dev.mixin.client.MinecraftRightClickAccessor;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.BlockItem;

public class FastPlace extends Module {
    private final dev.core.module.setting.BooleanSetting onlyBlocks = add(new dev.core.module.setting.BooleanSetting("Only Blocks", "Only with a block in hand; off: every item used with the right button (crystals, pearls, food, bows)", true));
    private final NumberSetting delay = add(new NumberSetting("Delay", "Ticks between two placed blocks, the game waits 4", 0, 0, 3, 1));

    public FastPlace() {
        super("FastPlace", "Places blocks without the usual delay", Category.PLAYER);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null) return;
        if (onlyBlocks.isEnabled() && !(mc.player.getMainHandItem().getItem() instanceof BlockItem) && !(mc.player.getOffhandItem().getItem() instanceof BlockItem)) return;
        MinecraftRightClickAccessor accessor = (MinecraftRightClickAccessor) mc;
        int target = delay.getInt();
        if (accessor.getRightClickDelay() > target) accessor.setRightClickDelay(target);
    }
}
