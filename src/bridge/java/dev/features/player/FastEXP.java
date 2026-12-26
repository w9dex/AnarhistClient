package dev.features.player;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.mixin.client.MinecraftRightClickAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public class FastEXP extends Module {
    public FastEXP() {
        super("FastEXP", "Removes the right-click delay on experience bottles", Category.PLAYER);
    }

    private static boolean targetingInteractiveBlock(Minecraft mc) {
        if (mc.level == null || mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.BLOCK) return false;
        if (!(mc.hitResult instanceof BlockHitResult hit)) return false;
        Block block = mc.level.getBlockState(hit.getBlockPos()).getBlock();
        return block instanceof ChestBlock || block instanceof BarrelBlock || block instanceof AnvilBlock
            || block instanceof EnderChestBlock || block instanceof ShulkerBoxBlock || block instanceof CraftingTableBlock;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (!mc.player.getMainHandItem().is(Items.EXPERIENCE_BOTTLE) && !mc.player.getOffhandItem().is(Items.EXPERIENCE_BOTTLE)) return;
        if (targetingInteractiveBlock(mc)) return;
        ((MinecraftRightClickAccessor) mc).setRightClickDelay(0);
    }
}
