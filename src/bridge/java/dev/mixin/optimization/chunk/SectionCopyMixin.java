package dev.mixin.optimization.chunk;

import com.google.common.collect.ImmutableMap;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.chunk.SectionCopy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.HashMap;
import java.util.Map;

@Mixin(SectionCopy.class)
public abstract class SectionCopyMixin {
    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/google/common/collect/ImmutableMap;copyOf(Ljava/util/Map;)Lcom/google/common/collect/ImmutableMap;"))
    private ImmutableMap<BlockPos, BlockEntity> ruhtles$onlyThisSection(Map<BlockPos, BlockEntity> all, Operation<ImmutableMap<BlockPos, BlockEntity>> original,
                                                                         @Local(argsOnly = true) LevelChunk chunk, @Local(argsOnly = true) int sectionIndex) {
        if (all.isEmpty()) return ImmutableMap.of();
        int minY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(sectionIndex));
        int maxY = minY + SectionPos.SECTION_SIZE;
        Map<BlockPos, BlockEntity> inside = null;
        for (Map.Entry<BlockPos, BlockEntity> entry : all.entrySet()) {
            int y = entry.getKey().getY();
            if (y < minY || y >= maxY) continue;
            if (inside == null) inside = new HashMap<>();
            inside.put(entry.getKey(), entry.getValue());
        }
        return inside == null ? ImmutableMap.of() : original.call(inside);
    }
}
