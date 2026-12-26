package asura.client.mixin;

import asura.client.modules.impl.render.FullBrightModule;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.client.renderer.LightmapRenderStateExtractor")
public abstract class FullBrightMixin {
	// only the value used for lighting changes, the game option stays as it is
	@WrapOperation(method = "extract", require = 0,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;"))
	private Object asura$fullBright(OptionInstance<?> option, Operation<Object> original) {
		if (FullBrightModule.active() && option == Minecraft.getInstance().options.gamma()) {
			return Double.valueOf(16.0);
		}
		return original.call(option);
	}
}
