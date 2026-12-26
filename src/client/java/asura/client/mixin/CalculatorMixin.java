package asura.client.mixin;

import asura.client.modules.impl.misc.CalculatorModule;
import asura.client.render.font.MsdfText;
import asura.client.render.sdf.SdfRenderer;
import asura.client.util.MathExpr;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
public abstract class CalculatorMixin {
	@Shadow
	protected EditBox input;

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void asura$result(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		String result = CalculatorModule.active() ? MathExpr.solve(input.getValue()) : null;
		if (result == null) {
			return;
		}
		String text = "= " + result + "  [Tab]";
		float y = Minecraft.getInstance().getWindow().getGuiScaledHeight() - 32f;
		SdfRenderer.rect(g, 4f, y, MsdfText.width(text, 7f) + 10f, 14f, 3f, 0xD0080809);
		MsdfText.draw(g, text, 9f, y + 4f, 7f, 0xFFF2F2F5);
	}

	@Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
	private void asura$insert(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
		if (event.key() != InputConstants.KEY_TAB || !CalculatorModule.active()) {
			return;
		}
		String result = MathExpr.solve(input.getValue());
		if (result != null) {
			input.setValue(result);
			cir.setReturnValue(true);
		}
	}
}
