package dev.features.chain;

import dev.game.inventory.InventoryActions;
import dev.game.inventory.PlayerInv;
import dev.game.world.BlockAim;
import dev.game.world.BlockPlace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Set;
import java.util.function.Predicate;

final class Hands {
    static final int PRIORITY = 46;

    private Hands() {
    }

    static Minecraft mc() {
        return Minecraft.getInstance();
    }

    static int count(@Nullable Item item) {
        LocalPlayer player = mc().player;
        if (item == null || player == null) return 0;
        Inventory inv = player.getInventory();
        int total = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.is(item)) total += stack.getCount();
        }
        ItemStack off = inv.getItem(Inventory.SLOT_OFFHAND);
        if (off.is(item)) total += off.getCount();
        return total;
    }

    static int count(Predicate<ItemStack> filter) {
        LocalPlayer player = mc().player;
        if (player == null) return 0;
        int total = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty() && filter.test(stack)) total += stack.getCount();
        }
        return total;
    }

    static @Nullable BlockPos nearest(Predicate<BlockState> match, int radius, Set<BlockPos> skip) {
        Minecraft mc = mc();
        if (mc.player == null || mc.level == null) return null;
        BlockPos feet = mc.player.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        int height = Math.min(radius, 8);
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-radius, -height, -radius), feet.offset(radius, height, radius))) {
            if (!match.test(mc.level.getBlockState(pos)) || skip.contains(pos)) continue;
            double d = pos.distSqr(feet);
            if (d < bestDist) {
                bestDist = d;
                best = pos.immutable();
            }
        }
        return best;
    }

    static boolean inReach(BlockPos pos) {
        LocalPlayer player = mc().player;
        return player != null && player.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) <= player.blockInteractionRange() - 0.3;
    }

    static boolean open(BlockPos pos, boolean click) {
        Minecraft mc = mc();
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) return false;
        double reach = player.blockInteractionRange();
        Vec3 point = BlockAim.visiblePoint(pos, reach);
        if (point == null) point = Vec3.atCenterOf(pos);
        BlockAim.aim(point, PRIORITY, 40);
        BlockHitResult hit = BlockAim.serverHit(reach);
        if (!click || hit == null || !hit.getBlockPos().equals(pos)) return false;
        if (player.isShiftKeyDown()) return false;
        mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        dev.game.inventory.FarmKit.swing();
        return true;
    }

    static int toHotbar(Predicate<ItemStack> filter) {
        int hot = PlayerInv.findHotbar(filter);
        if (hot >= 0) return hot;
        int any = PlayerInv.find(filter);
        if (any < 0) return -1;
        if (!InventoryActions.canClick() || InventoryActions.get().busy()) return -2;
        int target = PlayerInv.emptyHotbar();
        if (target < 0) target = 8;
        InventoryActions.get().enqueue(InventoryActions.Click.swap(InventoryActions.menuSlot(any), target));
        return -2;
    }

    static @Nullable BlockPos placeSpot() {
        Minecraft mc = mc();
        if (mc.player == null || mc.level == null) return null;
        BlockPos feet = mc.player.blockPosition();
        for (int distance = 2; distance <= 3; distance++) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                for (int dy = 0; dy >= -1; dy--) {
                    BlockPos spot = feet.relative(d, distance).above(dy);
                    if (!mc.level.getBlockState(spot).canBeReplaced() || !mc.level.getFluidState(spot).isEmpty()) continue;
                    if (!mc.level.getBlockState(spot.above()).canBeReplaced()) continue;
                    BlockPos below = spot.below();
                    if (!mc.level.getBlockState(below).isFaceSturdy(mc.level, below, Direction.UP)) continue;
                    if (BlockPlace.against(spot, mc.player.blockInteractionRange()) == null) continue;
                    return spot;
                }
            }
        }
        return null;
    }

    static boolean place(BlockPos spot, int slot) {
        LocalPlayer player = mc().player;
        if (player == null) return false;
        BlockHitResult hit = BlockPlace.against(spot, player.blockInteractionRange());
        if (hit == null) return false;
        if (!BlockPlace.aimed(hit, true, PRIORITY, 40, player.blockInteractionRange())) return false;
        BlockPlace.use(hit, slot, false);
        return true;
    }

    static void click(AbstractContainerMenu menu, int slot, int button, ContainerInput input) {
        Minecraft mc = mc();
        if (mc.gameMode == null || mc.player == null) return;
        mc.gameMode.handleContainerInput(menu.containerId, slot, button, input, mc.player);
    }

    static void close() {
        Minecraft mc = mc();
        if (mc.player != null && mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
        else if (mc.gui.screen() != null) mc.gui.setScreen(null);
    }

    static int playerStart(AbstractContainerMenu menu) {
        return menu.slots.size() - Inventory.INVENTORY_SIZE;
    }
}
