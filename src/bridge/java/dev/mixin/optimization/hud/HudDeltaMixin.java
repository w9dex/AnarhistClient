package dev.mixin.optimization.hud;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.optimization.HudCache;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DeltaTracker.Timer.class)
public abstract class HudDeltaMixin {
    @ModifyReturnValue(method = "getGameTimeDeltaTicks", at = @At("RETURN"))
    private float ruhtles$deltaSinceRefresh(float delta) {
        return HudCache.delta(delta);
    }
}
