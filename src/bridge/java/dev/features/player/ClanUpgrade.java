package dev.features.player;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.game.ChatUtil;
import dev.game.inventory.PlayerInv;
import dev.mixin.client.MinecraftClickInvoker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public class ClanUpgrade extends Module {
    private static final float DOWNWARD_PITCH = 90.0F;
    private static final float AIM_PITCH_DIVISOR = 1.5F;
    private static final double MIN_PLACEMENT_PITCH = 89.5;
    private static final long CYCLE_MILLIS = 1L;
    private static final int SWAP_HOTBAR_SLOT = 4;

    private boolean breakReady;
    private boolean placementCycleActive;
    private boolean breakCompleted;
    private boolean placementCompleted;
    private long cycleStart;

    public ClanUpgrade() {
        super("ClanUpgrade", "Levels up your clan by placing and breaking redstone", Category.PLAYER);
    }

    @Override
    protected void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null) {
            ChatUtil.warn("закройте гуи и потом включайте функцию");
            setEnabled(false);
            return;
        }
        if (mc.player != null && !mc.player.getMainHandItem().is(Items.REDSTONE) && PlayerInv.find(stack -> stack.is(Items.REDSTONE)) == -1) {
            ChatUtil.warn("Нет редстоуна в инвентаре");
            setEnabled(false);
            return;
        }
        breakReady = false;
        placementCycleActive = false;
        placementCompleted = false;
        breakCompleted = false;
        cycleStart = System.currentTimeMillis();
    }

    private boolean elapsed() {
        long now = System.currentTimeMillis();
        if (now - cycleStart >= CYCLE_MILLIS) {
            cycleStart = now;
            return true;
        }
        return false;
    }

    private static Block targetBlock(Minecraft mc) {
        HitResult hit = mc.hitResult;
        if (hit == null || hit.getType() != HitResult.Type.BLOCK || mc.level == null) return null;
        return mc.level.getBlockState(((BlockHitResult) hit).getBlockPos()).getBlock();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null) return;
        if (!player.getMainHandItem().is(Items.REDSTONE)) {
            int slot = PlayerInv.find(stack -> stack.is(Items.REDSTONE));
            if (slot == -1) {
                ChatUtil.warn("Нет редстоуна в инвентаре");
                setEnabled(false);
                return;
            }
            if (slot < 9) {
                if (PlayerInv.inventory().getSelectedSlot() != slot) PlayerInv.select(slot);
            } else {
                mc.gameMode.handleContainerInput(0, slot, SWAP_HOTBAR_SLOT, ContainerInput.SWAP, player);
                PlayerInv.select(SWAP_HOTBAR_SLOT);
            }
        }

        float pitch = player.getXRot();
        float next = pitch + (DOWNWARD_PITCH - pitch) / AIM_PITCH_DIVISOR;
        if (DOWNWARD_PITCH - next < 0.05F) next = DOWNWARD_PITCH;
        player.setXRot(next);

        MinecraftClickInvoker clicks = (MinecraftClickInvoker) mc;
        if (!placementCycleActive && !breakReady) {
            Block block = targetBlock(mc);
            if (block != null && !block.getDescriptionId().contains("redstone") && player.getXRot() >= MIN_PLACEMENT_PITCH) {
                clicks.ruhtles$startUseItem();
                placementCompleted = true;
                placementCycleActive = true;
                breakReady = false;
                cycleStart = System.currentTimeMillis();
            }
        }

        if (placementCompleted && elapsed()) {
            placementCompleted = false;
            breakReady = true;
        }

        if (breakReady && placementCycleActive) {
            Block block = targetBlock(mc);
            if (block != null && block.getDescriptionId().contains("redstone")) {
                clicks.ruhtles$startAttack();
                breakCompleted = true;
                breakReady = false;
                cycleStart = System.currentTimeMillis();
            }
        }

        if (breakCompleted && elapsed()) {
            breakCompleted = false;
            placementCycleActive = false;
        }
    }
}
