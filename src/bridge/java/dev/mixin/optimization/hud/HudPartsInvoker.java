package dev.mixin.optimization.hud;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Hud.class)
public interface HudPartsInvoker {
    @Invoker("extractCameraOverlays")
    void ruhtles$cameraOverlays(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker);

    @Invoker("extractCrosshair")
    void ruhtles$crosshair(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker);

    @Invoker("extractSlot")
    void ruhtles$slot(GuiGraphicsExtractor graphics, int x, int y, DeltaTracker deltaTracker, Player player, ItemStack itemStack, int seed);
}
