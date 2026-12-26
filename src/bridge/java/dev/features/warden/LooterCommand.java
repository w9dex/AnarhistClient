package dev.features.warden;

import dev.boot.Ruhtles;
import dev.core.command.Command;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public final class LooterCommand extends Command {
    public LooterCommand() {
        super("looter", ".looter add farm|loot / list / remove <номер> / mode auto|custom", "Выбор сундуков AutoWarden", "warden");
    }

    @Override
    public java.util.List<String[]> suggestions(String[] words, int index) {
        var hints = new java.util.ArrayList<String[]>();
        if (index == 0) add(hints, "add", "Добавить метку", "list", "Показать метки", "remove", "Удалить метку", "mode", "Выбор сундуков");
        if (index == 1 && is(arg(words, 0), "add")) add(hints, "farm", "Сундук для фарма", "loot", "Склад добычи");
        if (index == 1 && is(arg(words, 0), "mode")) add(hints, "auto", "Ближайшие сундуки", "custom", "Только метки");
        return hints;
    }

    public void run(String[] args) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) { error("Сначала войди в мир"); return; }
        AutoWarden mod = Ruhtles.MODULES.get(AutoWarden.class);
        var marks = mod.marks.here(mc);
        switch (arg(args, 0)) {
            case "list" -> {
                if (marks.isEmpty()) info("В этом мире меток нет");
                for (int i = 0; i < marks.size(); i++) {
                    var mark = marks.get(i);
                    info((i + 1) + ". " + (mark.storage() ? "Склад " : "Фарм ") + mark.pos().toShortString());
                }
            }
            case "remove" -> {
                int index;
                try { index = Integer.parseInt(arg(args, 1)); } catch (NumberFormatException e) { usage(syntax); return; }
                if (index < 1 || index > marks.size()) { error("Нет такой метки"); return; }
                mod.marks.remove(marks.get(index - 1));
                info("Метка удалена");
            }
            case "mode" -> {
                String mode = arg(args, 1);
                if (!is(mode, "auto", "custom")) { usage(syntax); return; }
                mod.mode.set(mode);
                info("Режим " + mode);
            }
            case "add" -> {
                String role = arg(args, 1);
                if (!is(role, "farm", "loot")) { usage(syntax); return; }
                if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK ||
                    !WardenTargets.container(mc, hit.getBlockPos())) { error("Наведи прицел на сундук или бочку"); return; }
                mod.marks.put(mc, hit.getBlockPos(), role.equals("loot"));
                info("Метка сохранена: " + hit.getBlockPos().toShortString());
            }
            default -> usage(syntax);
        }
    }
}
