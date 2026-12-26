package dev.mixin.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin {



    @Inject(method = "extractSlot", at = @At("HEAD"), require = 0)
    private void onExtractSlot(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        int color = dev.features.player.AuctionHelper.slotColor(slot);
        if (color == 0) color = dev.features.rw.AhHelper.slotColor(slot);
        if (color != 0) graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, color);
        if (slot.hasItem()) dev.features.visuals.PvpItemHelper.slot(graphics, slot.x, slot.y, slot.getItem());
    }

    @org.spongepowered.asm.mixin.Shadow
    protected Slot hoveredSlot;

    @Inject(method = "extractSlot", at = @At("TAIL"), require = 0)
    private void ruhtles$lockOverlay(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        dev.features.player.LockSlot.draw(graphics, slot);
    }

    @Inject(method = "slotClicked(Lnet/minecraft/world/inventory/Slot;IILnet/minecraft/world/inventory/ContainerInput;)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void ruhtles$lockedClick(Slot slot, int slotId, int button, net.minecraft.world.inventory.ContainerInput input, CallbackInfo ci) {
        if (dev.features.player.LockSlot.blocks(slot, button, input)) ci.cancel();
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true, require = 0)
    private void ruhtles$lockKey(net.minecraft.client.input.KeyEvent event, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
        if (dev.features.player.LockSlot.keyPressed(event.key(), hoveredSlot)) cir.setReturnValue(true);
    }
}
