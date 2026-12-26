package dev.optimization;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import dev.mixin.optimization.hud.AllocatorAccess;
import dev.mixin.optimization.hud.AllocatorSlotAccess;
import dev.mixin.optimization.hud.GuiAtlasAccess;
import net.minecraft.client.gui.render.DynamicAtlasAllocator;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.util.Mth;

public final class AnimatedItemAtlas extends GuiItemAtlas {
    private static final int SMALLEST = 128;

    public AnimatedItemAtlas(FeatureRenderDispatcher dispatcher, int textureSize, int slotTextureSize) {
        super(dispatcher, textureSize, slotTextureSize);
    }

    public static int sizeFor(int slotTextureSize, int items) {
        int side = Mth.smallestSquareSide(items + items / 2);
        int limit = RenderSystem.getDevice().getDeviceInfo().limits().maxTextureSizeForFormat(GpuFormat.RGBA8_UNORM);
        return Math.clamp(Mth.smallestEncompassingPowerOfTwo(side * slotTextureSize), SMALLEST, limit);
    }

    @Override
    public void endFrame() {
        GuiAtlasAccess self = (GuiAtlasAccess) (Object) this;
        AllocatorAccess allocator = (AllocatorAccess) self.ruhtles$allocator();
        if (!allocator.ruhtles$usedSlots().isEmpty()) {
            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(self.ruhtles$texture(), GuiRenderer.CLEAR_COLOR, self.ruhtles$depthTexture(), 0.0);
            for (DynamicAtlasAllocator.Slot slot : allocator.ruhtles$usedSlots().values()) ((AllocatorSlotAccess) slot).ruhtles$fresh(true);
        }
        super.endFrame();
    }
}
