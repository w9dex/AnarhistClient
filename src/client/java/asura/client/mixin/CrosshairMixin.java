package asura.client.mixin;

import asura.client.modules.impl.render.CrosshairModule;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.gui.Hud")
public abstract class CrosshairMixin {
	@Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
	private void asura$crosshair(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
		CrosshairModule mod = CrosshairModule.instance();
		if (mod != null && mod.render(graphics)) {
			ci.cancel();
		}
	}
}
