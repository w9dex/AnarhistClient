package dev.features.misc;

import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.event.game.GameJoinedEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.features.visuals.screen.Notifications;
import dev.game.ChatUtil;
import dev.ui.kit.Lang;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.StringJoiner;

/**
 * Tells you when the server pulls you back (a setback, the usual sign an anticheat flagged your
 * movement) and when your hits stop landing although they should, so you know which module to turn off.
 */
public class FlagDetector extends Module {
    private final BooleanSetting setbacks = add(new BooleanSetting("Setbacks", "When the server pulls your position back", true));
    private final BooleanSetting hits = add(new BooleanSetting("Cancelled Hits", "When hits on a player do no damage several times in a row", true));
    private final BooleanSetting modules = add(new BooleanSetting("Show Modules", "Name the movement and combat modules that were on", true));
    private final BooleanSetting toast = add(new BooleanSetting("Notification", "Show it as a notification instead of a chat line", true));
    private final NumberSetting maxDistance = add(new NumberSetting("Max Distance", "Pulls farther than this are teleports, not flags", 12, 2, 60, 1));
    private final NumberSetting missed = add(new NumberSetting("Missed Hits", "How many hits in a row may do nothing", 4, 2, 10, 1));

    private final Deque<Long> recent = new ArrayDeque<>();
    private long quietUntil;
    private record Hit(int target, long at) {
    }

    private final List<Hit> pending = new ArrayList<>();
    private int cancelledInRow;

    public FlagDetector() {
        super("FlagDetector", "Warns when the server pulls you back or cancels your hits", Category.MISC);
    }

    private void quiet(long ms) {
        quietUntil = System.currentTimeMillis() + ms;
    }

    @EventHandler
    private void onJoin(GameJoinedEvent event) {
        quiet(4000);
        recent.clear();
    }

    @EventHandler
    private void onWorld(WorldChangeEvent event) {
        quiet(4000);
        pending.clear();
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (event.packet instanceof ClientboundRespawnPacket) {
            quiet(4000);
            return;
        }
        if (!setbacks.isEnabled() || !(event.packet instanceof ClientboundPlayerPositionPacket packet)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || System.currentTimeMillis() < quietUntil) return;
        Vec3 to = packet.change().position();
        Vec3 from = mc.player.position();
        double distance = to.distanceTo(from);
        if (packet.relatives().size() >= 3 || distance > maxDistance.get() || distance < 0.05) return;
        long now = System.currentTimeMillis();
        recent.addLast(now);
        while (!recent.isEmpty() && now - recent.peekFirst() > 10_000) recent.removeFirst();
        String text = Lang.format("Setback %.1f m (%d in 10 s)", distance, recent.size()) + activeModules();
        mc.execute(() -> report(Lang.tr("Flag"), text));
    }

    private String activeModules() {
        if (!modules.isEnabled()) return "";
        StringJoiner joiner = new StringJoiner(", ");
        for (Module module : Ruhtles.MODULES.getAll()) {
            if (!module.isEnabled() || module == this) continue;
            if (module.category == Category.MOVEMENT || module.category == Category.COMBAT
                || module.category == Category.LEGITBOT || module.category == Category.RAGEBOT) joiner.add(module.name);
        }
        String names = joiner.toString();
        return names.isEmpty() ? "" : ": " + names;
    }

    private void report(String title, String text) {
        if (toast.isEnabled()) Notifications.show(title, text, true);
        else ChatUtil.warn(text);
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (!hits.isEnabled() || !(event.entity instanceof LivingEntity living) || !(living instanceof net.minecraft.world.entity.player.Player)) return;
        // a target still flashing red from the last hit cannot be hurt again yet, so it proves nothing
        if (living.hurtTime > 0) return;
        pending.add(new Hit(living.getId(), System.currentTimeMillis()));
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || pending.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (Iterator<Hit> it = pending.iterator(); it.hasNext(); ) {
            Hit hit = it.next();
            if (!(mc.level.getEntity(hit.target) instanceof LivingEntity living) || !living.isAlive()) {
                it.remove();
                continue;
            }
            if (living.hurtTime > 0) {
                cancelledInRow = 0;
                it.remove();
            } else if (now - hit.at > 600) {
                it.remove();
                cancelledInRow++;
                if (cancelledInRow >= missed.getInt()) {
                    report(Lang.tr("Flag"), Lang.format("%d hits in a row did no damage", cancelledInRow) + activeModules());
                    cancelledInRow = 0;
                }
            }
        }
    }

    @Override
    protected void onDisable() {
        recent.clear();
        pending.clear();
        cancelledInRow = 0;
    }
}
