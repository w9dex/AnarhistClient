package dev.mixin.gui;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.game.ChatUtil;
import net.minecraft.network.chat.TextColor;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.client.gui.Font$PreparedTextBuilder")
public abstract class FontFlowMixin {
    @ModifyReturnValue(method = "getTextColor", at = @At("RETURN"))
    private int ruhtles$flow(int color, @Nullable TextColor textColor) {
        if (textColor == null) return color;
        int index = ChatUtil.flowIndex(textColor.getValue());
        if (index < 0) return color;
        int accent;
        try {
            accent = dev.ui.kit.Theme.accentAt(index * 0.07f, 2.5f);
        } catch (RuntimeException e) {
            return color;
        }
        return (color & 0xFF000000) | (accent & 0xFFFFFF);
    }
}
