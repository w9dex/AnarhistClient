package dev.game.world;

import dev.game.inventory.PlayerInv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class BlockPlace {
    private BlockPlace() {
    }

    public static @Nullable BlockHitResult against(BlockPos pos, double range) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 eyes = mc.player.getEyePosition();
        BlockHitResult best = null;
        double bestDist = range * range;
        for (Direction direction : Direction.values()) {
            BlockPos neighbour = pos.relative(direction);
            if (mc.level.getBlockState(neighbour).canBeReplaced()) continue;
            Direction face = direction.getOpposite();
            Vec3 point = Vec3.atCenterOf(neighbour).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
            double dist = eyes.distanceToSqr(point);
            if (dist <= bestDist) {
                bestDist = dist;
                best = new BlockHitResult(point, face, neighbour, false);
            }
        }
        return best;
    }

    public static BlockHitResult top(BlockPos pos) {
        return new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
    }

    public static void use(BlockHitResult hit, int slot, boolean swapBack) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        int previous = PlayerInv.inventory().getSelectedSlot();
        PlayerInv.select(slot);
        mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        player.swing(InteractionHand.MAIN_HAND, player.getItemInHand(InteractionHand.MAIN_HAND).getAttackAnimation(), false);
        if (swapBack) PlayerInv.select(previous);
    }

    public static boolean aimed(BlockHitResult hit, boolean rotate, int priority, float speed, double range) {
        if (!rotate) return true;
        BlockAim.aim(hit.getLocation(), priority, speed);
        BlockHitResult server = BlockAim.serverHit(range);
        return server != null && server.getBlockPos().equals(hit.getBlockPos()) && server.getDirection() == hit.getDirection();
    }
}
