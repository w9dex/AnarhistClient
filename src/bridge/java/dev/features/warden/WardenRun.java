package dev.features.warden;

import dev.game.world.BlockAim;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.Entity;
import java.util.regex.Pattern;

final class WardenRun {
    private static final Pattern TIMER = Pattern.compile("(?<![0-9])([0-9]{1,2}):([0-5][0-9])(?![0-9])");
    private final WardenTargets targets = new WardenTargets();
    private final WardenWalk walk = new WardenWalk();
    final WardenTransfer transfer = new WardenTransfer();
    private long ticks, selected, clicked = -100, next;
    private ChestMenu opened;
    BlockPos target;
    boolean deposit;
    String status = "Поиск сундука";
    int visited;

    void stop(Minecraft mc) {
        walk.stop();
        if (opened != null && mc.player != null && mc.player.containerMenu == opened) mc.player.closeContainer();
        opened = null;
    }

    void tick(Minecraft mc, AutoWarden mod) {
        ticks++;
        var player = mc.player;
        if (player.containerMenu != player.inventoryMenu) {
            if (opened == null && target != null && ticks - clicked <= 12 && player.containerMenu instanceof ChestMenu chest) {
                opened = chest;
                transfer.opened();
            }
            if (opened == null || opened != player.containerMenu) { walk.stop(); return; }
            status = deposit ? "Сдаю добычу" : "Забираю предметы";
            if (ticks % 3 == 0 && !transfer.step(mc, opened, deposit, mod.items.get())) {
                player.closeContainer();
                if (!deposit) visited++;
                finish(deposit ? 100 : 400);
            }
            return;
        }
        if (opened != null) { finish(100); return; }
        if (mc.gui.screen() != null) { walk.stop(); return; }
        if (target == null) {
            if (ticks < next) return;
            next = ticks + 15;
            deposit = transfer.carrying(mc) && mod.marks.here(mc).stream().anyMatch(WardenMarks.Mark::storage);
            target = targets.find(mc, mod, deposit, ticks);
            if (target == null) { status = deposit ? "Ожидаю склад" : "Поиск сундука"; return; }
            selected = ticks;
        }
        if (ticks - selected > 240 || !WardenTargets.container(mc, target)) { finish(160); return; }
        double reach = player.blockInteractionRange();
        var point = BlockAim.visiblePoint(target, reach);
        if (point == null || player.getEyePosition().distanceTo(point) > reach) {
            status = deposit ? "Иду на склад" : "Иду к сундуку";
            walk.approach(mc, target);
            return;
        }
        walk.stop();
        if (!deposit && ticks - clicked > 12) {
            for (var entity : mc.level.getEntitiesOfClass(Entity.class, new AABB(target).inflate(0.5, 2, 0.5))) {
                var label = entity instanceof net.minecraft.world.entity.Display.TextDisplay display && display.textRenderState() != null
                    ? display.textRenderState().text() : entity.getCustomName();
                if (label == null) continue;
                var match = TIMER.matcher(label.getString());
                if (!match.find()) continue;
                int seconds = Integer.parseInt(match.group(1)) * 60 + Integer.parseInt(match.group(2));
                if (seconds > 0) { status = "Таймер " + match.group(); finish(seconds * 20); return; }
            }
        }
        status = "Открываю контейнер";
        BlockAim.aim(point, 46, 40);
        var hit = BlockAim.serverHit(reach);
        if (ticks - clicked > 12 && hit != null && hit.getBlockPos().equals(target) && !player.isShiftKeyDown()) {
            mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
            clicked = ticks;
        }
    }

    private void finish(int cooldown) {
        walk.stop();
        if (target != null) targets.retry.put(target, ticks + cooldown);
        target = null;
        opened = null;
        clicked = -100;
    }
}
