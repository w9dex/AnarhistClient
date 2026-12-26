package asura.client.mixin;

import asura.client.modules.impl.render.ViewModelModule;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer")
public abstract class ViewModelMixin {
	@Inject(method = "submitArmWithItem", at = @At("HEAD"), require = 0)
	private void asura$before(CallbackInfo ci, @Local(argsOnly = true) PoseStack pose,
			@Local(argsOnly = true) InteractionHand hand) {
		pose.pushPose();
		var player = Minecraft.getInstance().player;
		ViewModelModule mod = ViewModelModule.active();
		if (mod == null || player == null) {
			return;
		}
		HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
		boolean left = arm == HumanoidArm.LEFT;
		float[] v = mod.values(left);
		// scale around the point where vanilla holds the hand
		float px = left ? -0.56f : 0.56f, py = -0.52f, pz = -0.72f;
		pose.translate(v[0] + px, v[1] + py, v[2] + pz);
		pose.scale(v[3], v[3], v[3]);
		pose.translate(-px, -py, -pz);
	}

	@Inject(method = "submitArmWithItem", at = @At("RETURN"), require = 0)
	private void asura$after(CallbackInfo ci, @Local(argsOnly = true) PoseStack pose) {
		pose.popPose();
	}
}
