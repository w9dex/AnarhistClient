package dev.mixin.render;

import dev.features.visuals.screen.NoOverlay;
import dev.features.visuals.screen.NoOverlay.Overlay;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import net.minecraft.client.renderer.fog.environment.LavaFogEnvironment;
import net.minecraft.client.renderer.fog.environment.PowderedSnowFogEnvironment;
import net.minecraft.client.renderer.fog.environment.WaterFogEnvironment;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.FogType;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({ LavaFogEnvironment.class, WaterFogEnvironment.class, PowderedSnowFogEnvironment.class, AtmosphericFogEnvironment.class })
public abstract class NoOverlayFluidFogMixin {
    @Inject(method = "isApplicable", at = @At("HEAD"), cancellable = true)
    private void ruhtles$fluidFog(@Nullable FogType fogType, Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!hiddenFluid(fogType)) return;
        cir.setReturnValue((Object) this instanceof AtmosphericFogEnvironment);
    }

    private static boolean hiddenFluid(@Nullable FogType fogType) {
        if (fogType == null) return false;
        return switch (fogType) {
            case LAVA -> NoOverlay.hides(Overlay.LAVA_FOG);
            case WATER -> NoOverlay.hides(Overlay.WATER_FOG);
            case POWDER_SNOW -> NoOverlay.hides(Overlay.SNOW_FOG);
            default -> false;
        };
    }
}
