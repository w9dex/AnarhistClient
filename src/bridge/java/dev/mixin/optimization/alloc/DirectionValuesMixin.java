package dev.mixin.optimization.alloc;

import dev.optimization.SharedArrays;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

public final class DirectionValuesMixin {
    private DirectionValuesMixin() {
    }

    @Mixin(PistonBaseBlock.class)
    public abstract static class Piston {
        @Redirect(method = "getNeighborSignal", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Direction;values()[Lnet/minecraft/core/Direction;"))
        private Direction[] ruhtles$sharedValues() {
            return SharedArrays.DIRECTIONS;
        }
    }

    @Mixin(PistonStructureResolver.class)
    public abstract static class PistonStructure {
        @Redirect(method = "addBranchingBlocks", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Direction;values()[Lnet/minecraft/core/Direction;"))
        private Direction[] ruhtles$sharedValues() {
            return SharedArrays.DIRECTIONS;
        }
    }

    @Mixin(RedstoneWireBlock.class)
    public abstract static class RedstoneWire {
        @Redirect(method = {"onPlace", "affectNeighborsAfterRemoval"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Direction;values()[Lnet/minecraft/core/Direction;"))
        private Direction[] ruhtles$sharedValues() {
            return SharedArrays.DIRECTIONS;
        }
    }
}
