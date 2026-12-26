package dev.mixin.optimization.text;

import net.minecraft.client.gui.font.FontTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(FontTexture.class)
public abstract class FontAtlasMixin {
    @Unique
    private static final int ATLAS = 1024;

    @ModifyConstant(method = "*", constant = @Constant(intValue = 256))
    private int ruhtles$biggerAtlas(int vanilla) {
        return ATLAS;
    }

    @ModifyConstant(method = "*", constant = @Constant(floatValue = 256.0F))
    private float ruhtles$biggerAtlasUv(float vanilla) {
        return ATLAS;
    }
}
