package dev.mixin.entity;

import dev.features.movement.BoatFly;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(AbstractBoat.class)
public abstract class BoatFlyMixin {
    @Shadow
    private float deltaRotation;

    @ModifyArg(method = "tick", index = 1, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/vehicle/boat/AbstractBoat;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"))
    private Vec3 ruhtles$boatFly(Vec3 movement) {
        AbstractBoat self = (AbstractBoat) (Object) this;
        Vec3 flight = BoatFly.motion(self);
        if (flight == null) return movement;
        deltaRotation = 0;
        self.setDeltaMovement(flight);
        return flight;
    }
}
