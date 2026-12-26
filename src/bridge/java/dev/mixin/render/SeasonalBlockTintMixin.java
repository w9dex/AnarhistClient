package dev.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.features.visuals.world.AmbientSeasons;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(BlockColors.class)
public abstract class SeasonalBlockTintMixin {
    @ModifyReturnValue(method = "getTintSources", at = @At("RETURN"))
    private List<BlockTintSource> ruhtles$seasonalTint(List<BlockTintSource> sources, BlockState state) {
        return AmbientSeasons.tintSources(state, sources);
    }
}
