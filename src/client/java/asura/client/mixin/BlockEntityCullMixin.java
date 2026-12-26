package asura.client.mixin;

import asura.client.modules.impl.render.NoRenderModule;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher")
public abstract class BlockEntityCullMixin {
	@Inject(method = "tryExtractRenderState", at = @At("HEAD"), cancellable = true, require = 0)
	private void asura$cull(CallbackInfoReturnable<Object> cir, @Local(argsOnly = true) BlockEntity entity) {
		int max = NoRenderModule.blockDistance();
		var self = Minecraft.getInstance().player;
		if (max <= 0 || self == null || entity instanceof BeaconBlockEntity) {
			return;
		}
		BlockPos pos = entity.getBlockPos();
		if (self.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > (double) max * max) {
			cir.setReturnValue(null);
		}
	}
}
