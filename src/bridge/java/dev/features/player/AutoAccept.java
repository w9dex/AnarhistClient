package dev.features.player;

import dev.core.event.game.ReceiveMessageEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;

import java.util.Locale;
import java.util.regex.Pattern;

public class AutoAccept extends Module {
    private static final Pattern REQUEST = Pattern.compile(
        "(has requested to teleport|has requested teleport|wants to teleport|requested to teleport to you|teleport request|/tpaccept|"
            + "хочет телепортироваться|запрос на телепортацию|просит телепортироваться|отправил вам запрос|tpaccept)");

    private final dev.core.module.setting.BooleanSetting friendsOnly = add(new dev.core.module.setting.BooleanSetting("Friends only", "Accept only requests that name a friend", false));
    private final NumberSetting delay = add(new NumberSetting("Delay", "Seconds before accepting", 1, 0, 5, 0.1));

    private long acceptAt;
    private long lastAccept;

    public AutoAccept() {
        super("AutoAccept", "Accepts teleport requests", Category.MISC);
    }

    @EventHandler
    private void onMessage(ReceiveMessageEvent event) {
        String text = event.message.getString().toLowerCase(Locale.ROOT);
        if (!REQUEST.matcher(text).find()) return;
        if (friendsOnly.isEnabled() && dev.game.entity.Friends.all().stream().noneMatch(friend -> text.contains(friend.toLowerCase(Locale.ROOT)))) return;
        acceptAt = System.currentTimeMillis() + (long) (delay.get() * 1000);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (acceptAt == 0 || System.currentTimeMillis() < acceptAt) return;
        acceptAt = 0;
        if (System.currentTimeMillis() - lastAccept < 2000) return;
        lastAccept = System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) mc.getConnection().sendCommand("tpaccept");
    }
}
