package asura.client.mixin;

import asura.client.modules.impl.render.NoRenderModule;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.client.renderer.entity.EntityRenderDispatcher")
public abstract class EntityCullMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true, require = 0)
	private void asura$cull(CallbackInfoReturnable<Boolean> cir, @Local(argsOnly = true) Entity entity) {
		int max = NoRenderModule.entityDistance();
		var self = Minecraft.getInstance().player;
		if (max > 0 && self != null && !(entity instanceof Player) && self.distanceToSqr(entity) > (double) max * max) {
			cir.setReturnValue(false);
		}
	}
}
