package asura.client.mixin;

import asura.client.modules.impl.combat.AimAssistModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class AimGameRendererMixin {
	@Inject(method = "render()V", at = @At("HEAD"), require = 0)
	private void asura$aimRender(CallbackInfo ci) {
		AimAssistModule.frameFromRenderer(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
	}
}
