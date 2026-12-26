package dev.mixin.optimization.particle;

import dev.features.misc.Optimization;
import dev.optimization.Far;
import dev.optimization.Workers;
import net.minecraft.CrashReport;
import net.minecraft.ReportedException;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.ParticleGroupRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Mixin(QuadParticleGroup.class)
public abstract class ParallelParticleMixin extends ParticleGroup<SingleQuadParticle> {
    @Unique
    private static final int WORTH_IT = 1024;
    @Unique
    private static final int BLOCK = 256;

    @Shadow
    @Final
    private QuadParticleRenderState particleTypeRenderState;

    @Unique
    private final List<QuadParticleRenderState> ruhtles$blocks = new ArrayList<>();
    @Unique
    private SingleQuadParticle[] ruhtles$snapshot = new SingleQuadParticle[0];

    private ParallelParticleMixin(ParticleEngine engine) {
        super(engine);
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void ruhtles$parallel(Frustum frustum, Camera camera, float partialTicks, CallbackInfoReturnable<ParticleGroupRenderState> cir) {
        int count = particles.size();
        if (count < WORTH_IT || Workers.COUNT < 2 || !Optimization.running()) return;
        SingleQuadParticle[] snapshot = particles.toArray(ruhtles$snapshot);
        ruhtles$snapshot = snapshot;
        int blocks = (count + BLOCK - 1) / BLOCK;
        while (ruhtles$blocks.size() < blocks) ruhtles$blocks.add(new QuadParticleRenderState());
        Vec3 eye = camera.position();
        Throwable failure = Workers.run(blocks, block -> ruhtles$extract(snapshot, block * BLOCK, Math.min(count, (block + 1) * BLOCK),
            ruhtles$blocks.get(block), frustum, camera, eye, partialTicks));
        if (failure != null) throw new ReportedException(CrashReport.forThrowable(failure, "Rendering Particle"));
        for (int block = 0; block < blocks; block++) {
            QuadParticleRenderState part = ruhtles$blocks.get(block);
            ruhtles$merge(part, particleTypeRenderState);
            part.clear();
        }
        cir.setReturnValue(particleTypeRenderState);
    }

    @Unique
    private static void ruhtles$extract(SingleQuadParticle[] snapshot, int from, int to, QuadParticleRenderState out, Frustum frustum, Camera camera, Vec3 eye,
                                        float partialTicks) {
        for (int index = from; index < to; index++) {
            SingleQuadParticle particle = snapshot[index];
            ParticlePositionAccess at = (ParticlePositionAccess) particle;
            double x = at.ruhtles$x();
            double y = at.ruhtles$y();
            double z = at.ruhtles$z();
            if (!frustum.pointInFrustum(x, y, z)) continue;
            double ox = x - eye.x;
            double oy = y - eye.y;
            double oz = z - eye.z;
            int stride = Far.particleStride(ox * ox + oy * oy + oz * oz);
            if (stride > 1 && (System.identityHashCode(particle) >>> 4) % stride != 0) continue;
            particle.extract(out, camera, partialTicks);
        }
    }

    @Unique
    private static void ruhtles$merge(QuadParticleRenderState from, QuadParticleRenderState into) {
        for (Map.Entry<SingleQuadParticle.Layer, Object> layer : ((QuadStateAccess) from).ruhtles$layers().entrySet()) {
            QuadStorageAccess storage = (QuadStorageAccess) layer.getValue();
            float[] f = storage.ruhtles$floats();
            int[] i = storage.ruhtles$ints();
            for (int particle = 0, n = storage.ruhtles$count(); particle < n; particle++) {
                int fo = particle * 12;
                int io = particle * 2;
                into.add(layer.getKey(), f[fo], f[fo + 1], f[fo + 2], f[fo + 3], f[fo + 4], f[fo + 5], f[fo + 6], f[fo + 7], f[fo + 8], f[fo + 9],
                    f[fo + 10], f[fo + 11], i[io], i[io + 1]);
            }
        }
    }
}
