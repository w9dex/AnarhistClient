package dev.mixin.optimization.hud;

import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.gui.render.DynamicAtlasAllocator;
import net.minecraft.client.gui.render.GuiItemAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiItemAtlas.class)
public interface GuiAtlasAccess {
    @Accessor("texture")
    GpuTexture ruhtles$texture();

    @Accessor("depthTexture")
    GpuTexture ruhtles$depthTexture();

    @Accessor("allocator")
    DynamicAtlasAllocator<Object> ruhtles$allocator();
}
