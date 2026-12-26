package dev.features.player;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.event.bus.EventHandler;
import dev.game.inventory.PlayerInv;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public class AutoTool extends Module {
    private final BooleanSetting switchBack = add(new BooleanSetting("Switch Back", "Go back to the slot you had after breaking", true));
    private final BooleanSetting saveTools = add(new BooleanSetting("Save Tools", "Skip tools that are about to break", true));

    private int previous = -1;
    private int idle;

    public AutoTool() {
        super("AutoTool", "Picks the best tool for the block you break", Category.PLAYER);
    }

    @Override
    protected void onDisable() {
        previous = -1;
    }

    private boolean usable(ItemStack stack) {
        return !saveTools.isEnabled() || !stack.isDamageableItem() || stack.getMaxDamage() - stack.getDamageValue() > 3;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gui.screen() != null) return;
        boolean mining = mc.options.keyAttack.isDown() && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK;
        if (!mining) {
            if (previous >= 0 && switchBack.isEnabled() && ++idle > 4) {
                PlayerInv.select(previous);
                previous = -1;
            }
            return;
        }
        idle = 0;
        BlockState state = mc.level.getBlockState(((BlockHitResult) mc.hitResult).getBlockPos());
        if (state.isAir()) return;
        int best = -1;
        float bestScore = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = PlayerInv.get(i);
            if (!usable(stack)) continue;
            float score = stack.getDestroySpeed(state) * (stack.isCorrectToolForDrops(state) ? 1.5f : 1);
            if (score > bestScore + 0.01f) {
                bestScore = score;
                best = i;
            }
        }
        int selected = PlayerInv.inventory().getSelectedSlot();
        if (best < 0 || best == selected || bestScore <= 1.01f) return;
        if (previous < 0) previous = selected;
        PlayerInv.select(best);
    }
}
