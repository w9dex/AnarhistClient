package asura.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import asura.client.modules.impl.misc.HelperModule;
import net.minecraft.client.gui.Font;

@Mixin(GuiGraphicsExtractor.class)
public abstract class SpawnerIconMixin {
	@Inject(method = "itemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V",
			at = @At("HEAD"), require = 0)
	private void asura$spawner(Font font, ItemStack stack, int x, int y, String text, CallbackInfo ci) {
		HelperModule.drawSpawner((GuiGraphicsExtractor) (Object) this, stack, x, y);
	}
}
