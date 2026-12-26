package dev.mixin.gui;

import dev.features.player.ItemScroller;
import dev.features.player.ShulkerPreview;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
public abstract class ContainerScreenItemsMixin {
    @Shadow protected @Nullable Slot hoveredSlot;
    @Shadow protected int leftPos;
    @Shadow protected int topPos;
    @Shadow @Final protected AbstractContainerMenu menu;
    @Shadow @Final protected int imageWidth;
    @Shadow protected boolean isQuickCrafting;
    @Shadow @Final protected java.util.Set<Slot> quickCraftSlots;

    @Inject(method = "extractTooltip", at = @At("HEAD"), cancellable = true, require = 0)
    private void ruhtles$shulkerTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo ci) {
        ItemStack stack = hoveredSlot != null && hoveredSlot.hasItem() && menu.getCarried().isEmpty() ? hoveredSlot.getItem() : ItemStack.EMPTY;
        if (ShulkerPreview.extract(graphics, Minecraft.getInstance().font, stack, mouseX, mouseY)) ci.cancel();
    }

    @Inject(method = "extractContents", at = @At("HEAD"), require = 0)
    private void ruhtles$scrollerFrame(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        ItemScroller.frame((Screen) (Object) this);
        ItemScroller.poll((Screen) (Object) this, menu, leftPos, topPos);
        ItemScroller.drawButtons((Screen) (Object) this, graphics, menu, leftPos, topPos, imageWidth, mouseX, mouseY);
    }

    @Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true, require = 0)
    private void ruhtles$scrollerRelease(MouseButtonEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (ItemScroller.release((Screen) (Object) this)) {
            isQuickCrafting = false;
            quickCraftSlots.clear();
            cir.setReturnValue(true);
            return;
        }
        if (ItemScroller.overButtons((Screen) (Object) this, menu, leftPos, topPos, imageWidth, event.x(), event.y())) cir.setReturnValue(true);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true, require = 0)
    private void ruhtles$scrollerPress(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (ItemScroller.clickButtons((Screen) (Object) this, menu, leftPos, topPos, imageWidth, event.x(), event.y(), event.button())) {
            cir.setReturnValue(true);
            return;
        }
        ItemScroller.press((Screen) (Object) this, menu, leftPos, topPos, event.x(), event.y());
    }

    @Inject(method = "mouseDragged", at = @At("HEAD"), cancellable = true, require = 0)
    private void ruhtles$scrollerDrag(MouseButtonEvent event, double dx, double dy, CallbackInfoReturnable<Boolean> cir) {
        if (ItemScroller.drag((Screen) (Object) this, menu, leftPos, topPos, event.x(), event.y(), event.button(), event.hasShiftDown() || net.minecraft.client.Minecraft.getInstance().hasShiftDown())) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true, require = 0)
    private void ruhtles$scrollerWheel(double x, double y, double scrollX, double scrollY, CallbackInfoReturnable<Boolean> cir) {
        if (ItemScroller.scroll((Screen) (Object) this, menu, hoveredSlot, scrollY)) cir.setReturnValue(true);
    }

    @Inject(method = "removed", at = @At("HEAD"), require = 0)
    private void ruhtles$scrollerClosed(CallbackInfo ci) {
        ItemScroller.closed();
    }
}
