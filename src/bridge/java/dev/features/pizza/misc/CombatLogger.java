package dev.features.pizza.misc;

import dev.boot.Ruhtles;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.game.ChatUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

public class CombatLogger extends Module {
    public enum Kind { SHOT, HIT, MISS, KILL, RAW }

    private final BooleanSetting shots = add(new BooleanSetting("Shots", "Every shot you fire", false));
    private final BooleanSetting hits = add(new BooleanSetting("Hits", "Every hit with where it landed", true));
    private final BooleanSetting misses = add(new BooleanSetting("Misses", "Every shot that hit nobody", true));
    private final BooleanSetting kills = add(new BooleanSetting("Kills", "Every kill with the weapon", true));
    private final BooleanSetting raw = add(new BooleanSetting("Raw", "Particles, models and sounds right after a shot", false));

    public CombatLogger() {
        super("Logger", "Writes shots, hits, misses and kills into the chat", Category.MISC);
    }

    public static void log(Kind kind, String message) {
        CombatLogger module = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(CombatLogger.class);
        if (module == null || !module.isEnabled()) return;
        BooleanSetting setting = switch (kind) {
            case SHOT -> module.shots;
            case HIT -> module.hits;
            case MISS -> module.misses;
            case KILL -> module.kills;
            case RAW -> module.raw;
        };
        if (!setting.isEnabled()) return;
        int color = switch (kind) {
            case SHOT -> 0xB8B8C8;
            case HIT -> 0x5AFF8A;
            case MISS -> 0xFFD25A;
            case KILL -> 0xFF5A5A;
            case RAW -> 0x7A7A86;
        };
        String label = switch (kind) {
            case SHOT -> "shot";
            case HIT -> "hit ";
            case MISS -> "miss";
            case KILL -> "kill";
            case RAW -> "raw";
        };
        net.minecraft.network.chat.MutableComponent text = Component.empty()
            .append(Component.literal(ChatUtil.smallCaps(label)).withStyle(style -> style.withColor(color)));
        if (!message.isEmpty()) {
            for (String part : message.toLowerCase(java.util.Locale.ROOT).split(" \\| ")) {
                text.append(Component.literal(" | ").withStyle(ChatFormatting.DARK_GRAY));
                text.append(Component.literal(part).withStyle(ChatFormatting.GRAY));
            }
        }
        ChatUtil.send(ChatUtil.prefix("log").append(text));
    }
}
