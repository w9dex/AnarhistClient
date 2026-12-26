package asura.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import asura.client.modules.impl.misc.HelperModule;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.inventory.Slot;

@Mixin(AbstractContainerScreen.class)
public abstract class LockScreenMixin {
	@Shadow
	protected Slot hoveredSlot;

	@Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
	private void asura$toggleLock(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
		if (HelperModule.lockKey.matches(event) && HelperModule.toggle(hoveredSlot)) cir.setReturnValue(true);
	}

	@Inject(method = "extractSlot", at = @At("TAIL"), require = 0)
	private void asura$drawLock(GuiGraphicsExtractor g, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
		if (HelperModule.isSlotLocked(slot)) HelperModule.drawLock(g, slot.x, slot.y);
	}
}
