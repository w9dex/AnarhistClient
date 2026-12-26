package dev.features.misc;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameJoinedEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.module.setting.TextSetting;
import dev.game.combat.CombatMemory;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Writes to chat for you: a line after each kill and messages on a timer. */
public class AutoMessage extends Module {
    private final BooleanSetting onKill = add(new BooleanSetting("After Kill", "A message when a player you hit dies", true));
    private final TextSetting killText = add(new TextSetting("Kill Text", "Messages after a kill, split with |, {name} is the player",
        "gg {name}|ez {name}|{name} не повезло", 256, "gg {name}|ez")).visibleWhen(onKill::isEnabled);
    private final BooleanSetting timer = add(new BooleanSetting("Timer", "Messages every few minutes", false));
    private final TextSetting timerText = add(new TextSetting("Timer Text", "Messages on the timer, split with |", "", 256, "Привет|/ad text")).visibleWhen(timer::isEnabled);
    private final NumberSetting interval = add(new NumberSetting("Interval", "Seconds between timer messages", 120, 10, 1800, 5).visibleWhen(timer::isEnabled));
    private final BooleanSetting shuffle = add(new BooleanSetting("Random Order", "Pick messages at random instead of in turn", true));
    private final BooleanSetting onJoin = add(new BooleanSetting("On Join", "A message once after joining a server", false));
    private final TextSetting joinText = add(new TextSetting("Join Text", "Message after joining, split with |", "", 256, "/home")).visibleWhen(onJoin::isEnabled);
    private final BooleanSetting antiSpam = add(new BooleanSetting("Anti Spam", "Add a few random characters so the server does not block repeats", false));
    private final NumberSetting delay = add(new NumberSetting("Delay", "Seconds to wait before sending", 0.6, 0, 5, 0.1));

    private record Pending(long at, String text) {
    }

    private final List<Pending> queue = new ArrayList<>();
    private int nextIndex;
    private long nextTimer;
    private long lastSent;

    public AutoMessage() {
        super("AutoMessage", "Writes to chat after a kill, on a timer or after joining", Category.MISC);
    }

    @Override
    protected void onEnable() {
        nextTimer = System.currentTimeMillis() + (long) (interval.get() * 1000);
    }

    @Override
    protected void onDisable() {
        queue.clear();
    }

    private static List<String> split(String text) {
        List<String> out = new ArrayList<>();
        for (String part : text.split("\\|")) {
            String s = part.trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    private String pick(List<String> options) {
        if (options.isEmpty()) return null;
        if (shuffle.isEnabled()) return options.get(ThreadLocalRandom.current().nextInt(options.size()));
        String s = options.get(Math.floorMod(nextIndex, options.size()));
        nextIndex++;
        return s;
    }

    private void schedule(String text) {
        if (text == null) return;
        queue.add(new Pending(System.currentTimeMillis() + (long) (delay.get() * 1000), text));
    }

    @EventHandler
    private void onJoined(GameJoinedEvent event) {
        if (onJoin.isEnabled()) {
            String text = pick(split(joinText.get()));
            if (text != null) queue.add(new Pending(System.currentTimeMillis() + 3000, text));
        }
        nextTimer = System.currentTimeMillis() + (long) (interval.get() * 1000);
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!onKill.isEnabled() || !(event.packet instanceof ClientboundEntityEventPacket packet) || packet.getEventId() != EntityEvent.DEATH) return;
        Minecraft.getInstance().execute(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return;
            Entity entity = packet.getEntity(mc.level);
            if (!(entity instanceof Player player) || player == mc.player || !CombatMemory.get().wasHitRecently(player)) return;
            String text = pick(split(killText.get()));
            if (text != null) schedule(text.replace("{name}", player.getGameProfile().name()));
        });
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return;
        long now = System.currentTimeMillis();
        if (timer.isEnabled() && now >= nextTimer) {
            nextTimer = now + (long) (interval.get() * 1000);
            schedule(pick(split(timerText.get())));
        }
        if (queue.isEmpty() || now - lastSent < 1200) return;
        Pending first = queue.getFirst();
        if (first.at > now) return;
        queue.removeFirst();
        lastSent = now;
        String text = first.text;
        if (text.startsWith("/")) {
            mc.getConnection().sendCommand(text.substring(1));
            return;
        }
        if (antiSpam.isEnabled()) text = text + " " + Integer.toString(ThreadLocalRandom.current().nextInt(46656, 1679615), 36);
        mc.getConnection().sendChat(text.length() > 256 ? text.substring(0, 256) : text);
    }
}
