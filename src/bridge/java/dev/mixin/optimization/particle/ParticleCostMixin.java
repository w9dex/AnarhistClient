package dev.mixin.optimization.particle;

import dev.features.misc.Optimization;
import dev.gfx.world.Projector;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.BaseAshSmokeParticle;
import net.minecraft.client.particle.BubbleColumnUpParticle;
import net.minecraft.client.particle.CampfireSmokeParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Particle.class)
public abstract class ParticleCostMixin {
    private static final double COLLISION_REACH = 16;

    @Shadow
    @Final
    protected ClientLevel level;
    @Shadow
    protected boolean hasPhysics;
    @Shadow
    protected double x;
    @Shadow
    protected double y;
    @Shadow
    protected double z;

    @Unique
    private long ruhtles$lightTick = Long.MIN_VALUE;
    @Unique
    private int ruhtles$light;
    @Unique
    private boolean ruhtles$collides;

    @Inject(method = "getLightCoords", at = @At("HEAD"), cancellable = true)
    private void ruhtles$sameTick(float partialTicks, CallbackInfoReturnable<Integer> cir) {
        if (ruhtles$lightTick == level.getGameTime() && Optimization.running()) cir.setReturnValue(ruhtles$light);
    }

    @Inject(method = "getLightCoords", at = @At("RETURN"))
    private void ruhtles$remember(float partialTicks, CallbackInfoReturnable<Integer> cir) {
        ruhtles$light = cir.getReturnValue();
        ruhtles$lightTick = level.getGameTime();
    }

    @Inject(method = "move", at = @At("HEAD"))
    private void ruhtles$skipCollision(double dx, double dy, double dz, CallbackInfo ci) {
        ruhtles$collides = hasPhysics;
        if (hasPhysics && Optimization.running() && ruhtles$noCollisionNeeded()) hasPhysics = false;
    }

    @Inject(method = "move", at = @At("RETURN"))
    private void ruhtles$restoreCollision(double dx, double dy, double dz, CallbackInfo ci) {
        hasPhysics = ruhtles$collides;
    }

    @Unique
    private boolean ruhtles$noCollisionNeeded() {
        Object self = this;
        if (self instanceof BaseAshSmokeParticle || self instanceof CampfireSmokeParticle || self instanceof BubbleColumnUpParticle) return true;
        Vec3 camera = Projector.cameraPos();
        double ox = x - camera.x;
        double oy = y - camera.y;
        double oz = z - camera.z;
        return ox * ox + oy * oy + oz * oz > COLLISION_REACH * COLLISION_REACH;
    }
}
