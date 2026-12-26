package dev.features.combat;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.world.BlockPlace;
import dev.game.inventory.PlayerInv;
import dev.game.world.RayTraceUtil;
import dev.game.entity.TargetFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class AutoWeb extends Module {
    private static final int PRIORITY = 55;

    private final NumberSetting range = add(new NumberSetting("Range", "Targets this close", 5, 1, 7, 0.5));
    private final NumberSetting wallRange = add(new NumberSetting("Wall Range", "Reach for spots you can not see", 3.5, 0, 7, 0.5));
    private final NumberSetting blocksPerTick = add(new NumberSetting("Blocks Per Tick", "Webs at once when not rotating", 4, 1, 12, 1));
    private final NumberSetting delay = add(new NumberSetting("Delay", "Ticks between placements", 3, 0, 10, 1));
    private final BooleanSetting legs = add(new BooleanSetting("Legs", "A web at the feet", true));
    private final BooleanSetting head = add(new BooleanSetting("Head", "A web at the head", true));
    private final BooleanSetting surround = add(new BooleanSetting("Surround", "Webs on the four sides", true));
    private final BooleanSetting upperSurround = add(new BooleanSetting("Upper Surround", "Webs on the four sides at head height", false));
    private final BooleanSetting rotate = add(new BooleanSetting("Rotate", "Turn to each web before placing it, one per tick", true));
    private final NumberSetting speed = add(new NumberSetting("Speed", "Turn speed, degrees per tick", 40, 10, 180, 5));

    private int cooldown;

    public AutoWeb() {
        super("AutoWeb", "Places cobwebs on the nearest player", Category.COMBAT);
    }

    @Override
    protected void onEnable() {
        cooldown = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gui.screen() != null) return;
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        int slot = PlayerInv.findHotbar(stack -> stack.is(Items.COBWEB));
        if (slot < 0) return;
        Player target = mc.level.players().stream()
            .filter(p -> p != player && p.isAlive() && !p.isSpectator() && player.distanceTo(p) <= range.get() && TargetFilter.allowed(p))
            .min(Comparator.comparingDouble(player::distanceTo))
            .orElse(null);
        if (target == null) return;

        double reach = player.blockInteractionRange();
        int budget = rotate.isEnabled() ? 1 : blocksPerTick.getInt();
        for (BlockPos pos : spots(target)) {
            if (budget <= 0) break;
            if (!mc.level.getBlockState(pos).canBeReplaced()) continue;
            BlockHitResult hit = BlockPlace.against(pos, reach);
            if (hit == null) continue;
            if (!RayTraceUtil.canSee(player, hit.getLocation()) && player.getEyePosition().distanceTo(hit.getLocation()) > wallRange.get()) continue;
            if (!BlockPlace.aimed(hit, rotate.isEnabled(), PRIORITY, speed.getFloat(), reach)) return;
            BlockPlace.use(hit, slot, true);
            budget--;
            cooldown = delay.getInt();
        }
    }

    private List<BlockPos> spots(Player target) {
        Vec3 motion = target.position().subtract(target.xo, target.yo, target.zo);
        BlockPos feet = BlockPos.containing(target.getX() + motion.x * 2, target.getY(), target.getZ() + motion.z * 2);
        List<BlockPos> spots = new ArrayList<>();
        if (legs.isEnabled()) spots.add(feet);
        if (head.isEnabled()) spots.add(feet.above());
        if (surround.isEnabled()) {
            spots.add(feet.east());
            spots.add(feet.west());
            spots.add(feet.south());
            spots.add(feet.north());
        }
        if (upperSurround.isEnabled()) {
            spots.add(feet.above().east());
            spots.add(feet.above().west());
            spots.add(feet.above().south());
            spots.add(feet.above().north());
        }
        return spots;
    }
}
