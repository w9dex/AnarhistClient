package dev.game.inventory;

import dev.features.visuals.screen.Notifications;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Predicate;

public final class FarmKit {
    private static final Map<String, Long> lastNotice = new HashMap<>();

    private FarmKit() {
    }

    public static void notice(String key, String title, String message, boolean error) {
        long now = System.currentTimeMillis();
        Long last = lastNotice.get(key);
        if (last != null && now - last < 20_000) return;
        lastNotice.put(key, now);
        Notifications.show(title, message, error);
    }

    public static boolean inventoryFull() {
        return PlayerInv.find(ItemStack::isEmpty) < 0;
    }

    public static boolean safe(ItemStack stack, int minLeft) {
        return !stack.isDamageableItem() || stack.getMaxDamage() - stack.getDamageValue() > minLeft;
    }

    public static int bestTool(BlockState state, int minLeft, Predicate<ItemStack> allowed) {
        int best = -1;
        float bestSpeed = 1.0f;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = PlayerInv.get(i);
            if (stack.isEmpty() || !allowed.test(stack) || !safe(stack, minLeft)) continue;
            float speed = stack.getDestroySpeed(state);
            if (speed > bestSpeed) {
                bestSpeed = speed;
                best = i;
            }
        }
        return best;
    }

    public static void swing() {
        LocalPlayer player = Minecraft.getInstance().player;
        player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false);
    }

    public static final class Verifier {
        private record Attempt(Predicate<BlockState> done, long tick, int misses) {
        }

        private final Map<BlockPos, Attempt> pending = new HashMap<>();
        private final Map<BlockPos, Long> skipped = new HashMap<>();
        private long tick;

        public void tick() {
            tick++;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) {
                pending.clear();
                return;
            }
            skipped.values().removeIf(until -> until < tick);
            Iterator<Map.Entry<BlockPos, Attempt>> it = pending.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<BlockPos, Attempt> entry = it.next();
                Attempt attempt = entry.getValue();
                if (attempt.done.test(mc.level.getBlockState(entry.getKey()))) {
                    it.remove();
                } else if (tick - attempt.tick > 8) {
                    it.remove();
                    if (attempt.misses + 1 >= 3) skipped.put(entry.getKey(), tick + 200);
                    else misses.put(entry.getKey(), attempt.misses + 1);
                }
            }
        }

        private final Map<BlockPos, Integer> misses = new HashMap<>();

        public void attempted(BlockPos pos, Predicate<BlockState> done) {
            BlockPos key = pos.immutable();
            pending.put(key, new Attempt(done, tick, misses.getOrDefault(key, 0)));
        }

        public boolean waiting(BlockPos pos) {
            return pending.containsKey(pos);
        }

        public boolean skipped(BlockPos pos) {
            return skipped.containsKey(pos);
        }

        public void clear() {
            pending.clear();
            skipped.clear();
            misses.clear();
        }
    }
}
