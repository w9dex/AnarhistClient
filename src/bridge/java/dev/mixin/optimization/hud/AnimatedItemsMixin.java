package dev.mixin.optimization.hud;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.features.misc.Optimization;
import dev.optimization.AnimatedItemAtlas;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashSet;
import java.util.Set;

@Mixin(GuiRenderer.class)
public abstract class AnimatedItemsMixin {
    @Unique
    private static final int WORTH_IT = 3;

    @Shadow
    @Final
    private GuiRenderState renderState;
    @Shadow
    @Final
    private FeatureRenderDispatcher featureRenderDispatcher;
    @Shadow
    private int cachedGuiScale;

    @Unique
    private @Nullable AnimatedItemAtlas ruhtles$animated;
    @Unique
    private boolean ruhtles$useAnimated;

    @Inject(method = "prepareItemElements", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;prepareItemAtlas(Ljava/util/Set;I)Lnet/minecraft/client/gui/render/GuiItemAtlas;"))
    private void ruhtles$prepareAnimated(CallbackInfo ci) {
        ruhtles$useAnimated = false;
        if (!Optimization.running()) return;
        Set<Object> animated = new HashSet<>();
        renderState.forEachItem(item -> {
            TrackingItemStackRenderState stack = item.itemStackRenderState();
            if (item.oversizedItemBounds() == null && stack.isAnimated()) animated.add(stack.getModelIdentity());
        });
        if (animated.size() < WORTH_IT) return;
        int slotSize = GuiRenderer.DEFAULT_ITEM_SIZE * cachedGuiScale;
        int size = AnimatedItemAtlas.sizeFor(slotSize, animated.size());
        if (ruhtles$animated == null || size > ruhtles$animated.textureSize() || size < ruhtles$animated.textureSize() / 4) {
            ruhtles$close();
            ruhtles$animated = new AnimatedItemAtlas(featureRenderDispatcher, size, slotSize);
        }
        ruhtles$useAnimated = ruhtles$animated.tryPrepareFor(animated);
    }

    @WrapOperation(method = "lambda$prepareItemElements$0", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/render/GuiItemAtlas;getOrUpdate(Lnet/minecraft/client/renderer/item/TrackingItemStackRenderState;)Lnet/minecraft/client/gui/render/GuiItemAtlas$SlotView;"))
    private GuiItemAtlas.SlotView ruhtles$animatedSlot(GuiItemAtlas atlas, TrackingItemStackRenderState item, Operation<GuiItemAtlas.SlotView> original) {
        return original.call(ruhtles$useAnimated && item.isAnimated() && ruhtles$animated != null ? ruhtles$animated : atlas, item);
    }

    @Inject(method = "endFrame", at = @At("RETURN"))
    private void ruhtles$endAnimated(CallbackInfo ci) {
        if (ruhtles$animated != null) ruhtles$animated.endFrame();
    }

    @Inject(method = { "invalidateItemAtlas", "close" }, at = @At("RETURN"))
    private void ruhtles$dropAnimated(CallbackInfo ci) {
        ruhtles$close();
    }

    @Unique
    private void ruhtles$close() {
        if (ruhtles$animated == null) return;
        ruhtles$animated.close();
        ruhtles$animated = null;
    }
}
