package dev.mixin.character;

import dev.features.characters.CharacterAnimator;
import dev.features.characters.CharacterRender;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
public abstract class CharacterPoseMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
    private void onSetupAnim(AvatarRenderState state, CallbackInfo ci) {
        if (CharacterRender.active(state) != null) CharacterAnimator.apply((PlayerModel) (Object) this, state);
        else dev.features.characters.cosmetic.Mounts.pose((PlayerModel) (Object) this, state);
    }
}
