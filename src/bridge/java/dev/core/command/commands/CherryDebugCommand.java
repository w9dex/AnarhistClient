package dev.core.command.commands;

import dev.core.command.Command;
import dev.features.misc.CherryDebug;
import dev.core.module.setting.NumberSetting;
import dev.core.module.setting.Setting;
import dev.game.ChatUtil;

import java.util.Locale;

public class CherryDebugCommand extends Command {
    public CherryDebugCommand() {
        super("cdebug", ".cdebug <spawn [hp]|hp <hp>|remove|gun [ssg08|ak47]>", "Fake CherryPizza player and debug gun", "cherrydebug");
    }

    @Override
    public void run(String[] args) {
        String what = arg(args, 0);
        switch (what.toLowerCase(Locale.ROOT)) {
            case "spawn" -> {
                if (args.length > 1 && !setHealth(args[1])) return;
                CherryDebug.commandSpawn();
            }
            case "hp", "health" -> {
                if (args.length < 2) {
                    usage(".cdebug hp <hp>");
                    return;
                }
                if (setHealth(args[1])) {
                    ChatUtil.info("CherryDebug: hp " + args[1] + ", spawning the fake again with it");
                    CherryDebug.commandSpawn();
                }
            }
            case "remove" -> CherryDebug.commandRemove();
            case "gun" -> CherryDebug.commandGun(arg(args, 1));
            default -> usage(syntax);
        }
    }

    private boolean setHealth(String text) {
        double value;
        try {
            value = Double.parseDouble(text.replace(',', '.'));
        } catch (NumberFormatException e) {
            ChatUtil.error("CherryDebug: " + text + " is not a number");
            return false;
        }
        CherryDebug module = dev.boot.Ruhtles.MODULES.get(CherryDebug.class);
        for (Setting<?> setting : module.getSettings()) {
            if (setting instanceof NumberSetting number && setting.name.equalsIgnoreCase("Health")) {
                double clamped = Math.max(number.min, Math.min(number.max, value));
                number.set(clamped);
                if (clamped != value) ChatUtil.warn("CherryDebug: hp kept within " + (int) number.min + " to " + (int) number.max);
                return true;
            }
        }
        ChatUtil.error("CherryDebug: no Health setting found");
        return false;
    }

    @Override
    public java.util.List<String[]> suggestions(String[] words, int index) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        String first = index > 0 ? words[0].toLowerCase(java.util.Locale.ROOT) : "";
        if (index == 0) add(out, "spawn", "a fake CherryPizza player in front of you, then its hp", "remove", "take the fake away",
            "gun", "the test gun into your hand", "hp", "set the hp of the fake");
        else if (index == 1 && is(first, "spawn", "hp")) add(out, "100", "full", "50", "half", "200", "tanky", "1", "one hit");
        else if (index == 1 && first.equals("gun")) add(out, "ssg08", "the bolt-action sniper with a scope", "ak47", "the fully automatic rifle");
        return out;
    }
}
