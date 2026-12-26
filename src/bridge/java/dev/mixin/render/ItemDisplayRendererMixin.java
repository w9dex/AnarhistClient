package dev.mixin.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.features.pizza.visuals.NoCherry;
import dev.features.pizza.visuals.WeaponView;
import dev.gfx.world.WeaponViewState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.client.renderer.entity.state.ItemDisplayEntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.world.entity.Display;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DisplayRenderer.ItemDisplayRenderer.class)
public abstract class ItemDisplayRendererMixin {
    @Shadow
    @Final
    private ItemModelResolver itemModelResolver;

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Display$ItemDisplay;Lnet/minecraft/client/renderer/entity/state/ItemDisplayEntityRenderState;F)V",
        at = @At("RETURN"))
    private void onExtract(Display.ItemDisplay display, ItemDisplayEntityRenderState state, float partialTicks, CallbackInfo ci) {
        if (NoCherry.hides(display) || NoCherry.hidesFlash(display)) state.item.clear();
        ((WeaponViewState) state).ruhtles$setSkinContext(state.item.isEmpty() ? 0 : dev.features.pizza.visuals.SkinChanger.contextFor(display));
        boolean own = WeaponView.owns(display);
        ((WeaponViewState) state).ruhtles$setWeaponView(own);
        if (!own || state.item.isEmpty()) return;
        ItemStack skin = WeaponView.skinFor(display);
        Display.ItemDisplay.ItemRenderState item = display.itemRenderState();
        if (skin != null && item != null) itemModelResolver.updateForNonLiving(state.item, skin, item.itemTransform(), display);
        int glow = WeaponView.glow();
        if (glow != 0) {
            state.outlineColor = glow;
            state.lightCoords = net.minecraft.util.LightCoordsUtil.FULL_BRIGHT;
        }
    }

    @Inject(method = "submitInner(Lnet/minecraft/client/renderer/entity/state/ItemDisplayEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;IF)V",
        at = @At("HEAD"), cancellable = true)
    private void onSubmitInner(ItemDisplayEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, float progress, CallbackInfo ci) {
        dev.features.pizza.visuals.SkinChanger.begin(((WeaponViewState) state).ruhtles$skinContext());
        if (!((WeaponViewState) state).ruhtles$weaponView()) return;
        if (WeaponView.hidden()) {
            dev.features.pizza.visuals.SkinChanger.end();
            ci.cancel();
            return;
        }
        WeaponView.applyDisplay(poseStack);
        WeaponView.beginDraw();
    }

    @Inject(method = "submitInner(Lnet/minecraft/client/renderer/entity/state/ItemDisplayEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;IF)V",
        at = @At("RETURN"))
    private void onSubmitInnerEnd(ItemDisplayEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, float progress, CallbackInfo ci) {
        WeaponView.endDraw();
        dev.features.pizza.visuals.SkinChanger.end();
    }
}
