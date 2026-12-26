package dev.mixin.optimization.world;

import dev.optimization.RayHits;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(BlockGetter.class)
public interface RaycastMixin {
    @Overwrite
    default BlockHitResult clip(ClipContext context) {
        BlockGetter level = (BlockGetter) this;
        return BlockGetter.traverseBlocks(context.getFrom(), context.getTo(), context, (ctx, pos) -> RayHits.hit(level, ctx, pos), RayHits::miss);
    }
}
