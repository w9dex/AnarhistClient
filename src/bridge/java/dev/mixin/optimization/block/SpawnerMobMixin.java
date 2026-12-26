package dev.mixin.optimization.block;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.features.misc.Optimization;
import dev.optimization.Far;
import dev.optimization.FrozenPoses;
import dev.optimization.TickMemo;
import net.minecraft.client.renderer.blockentity.SpawnerRenderer;
import net.minecraft.client.renderer.blockentity.state.SpawnerRenderState;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SpawnerRenderer.class)
public abstract class SpawnerMobMixin {
    private static final float MOB_SCALE = 0.53125F;
    private static final float SPIN_SPEED = 10.0F;

    @WrapOperation(method = "extractRenderState(Lnet/minecraft/world/level/block/entity/SpawnerBlockEntity;Lnet/minecraft/client/renderer/blockentity/state/SpawnerRenderState;FLnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/blockentity/TrialSpawnerRenderer;extractSpawnerData(Lnet/minecraft/client/renderer/blockentity/state/SpawnerRenderState;FLnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;DD)V"))
    private void ruhtles$cheapMob(SpawnerRenderState state, float partialTicks, Entity mob, EntityRenderDispatcher dispatcher, double oSpin, double spin,
                                  Operation<Void> original, SpawnerBlockEntity spawner, SpawnerRenderState sameState, float sameTicks, Vec3 camera,
                                  ModelFeatureRenderer.CrumblingOverlay crumbling) {
        if (!Optimization.running() || mob == null) {
            original.call(state, partialTicks, mob, dispatcher, oSpin, spin);
            return;
        }
        if (Far.spawnerMob(Vec3.atCenterOf(spawner.getBlockPos()).distanceToSqr(camera))) {
            state.displayEntity = null;
            return;
        }
        TickMemo memo = (TickMemo) spawner.getSpawner();
        long tick = mob.level().getGameTime();
        if (memo.ruhtles$remembered(tick) instanceof EntityRenderState remembered) {
            state.displayEntity = remembered;
            remembered.lightCoords = state.lightCoords;
            state.spin = (float) Mth.lerp(partialTicks, oSpin, spin) * SPIN_SPEED;
            float size = Math.max(mob.getBbWidth(), mob.getBbHeight());
            state.scale = size > 1 ? MOB_SCALE / size : MOB_SCALE;
            return;
        }
        original.call(state, partialTicks, mob, dispatcher, oSpin, spin);
        if (state.displayEntity == null) return;
        memo.ruhtles$remember(state.displayEntity, tick);
        FrozenPoses.spawnerMob(state.displayEntity);
    }
}
