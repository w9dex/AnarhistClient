package dev.features.misc;

import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.packet.PacketEvent;
import dev.ui.kit.Lang;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.event.bus.EventHandler;
import dev.game.ChatUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;

public class TotemPops extends Module {
    private final BooleanSetting self = add(new BooleanSetting("Self", "Count your own totems too", false));

    private final Map<String, Integer> pops = new HashMap<>();

    public Map<String, Integer> counts() {
        return java.util.Collections.unmodifiableMap(pops);
    }

    public TotemPops() {
        super("Totem Pops", "Counts totems used by players around you", Category.MISC);
    }

    @Override
    protected void onDisable() {
        pops.clear();
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundEntityEventPacket packet)) return;
        byte id = packet.getEventId();
        if (id != EntityEvent.PROTECTED_FROM_DEATH && id != EntityEvent.DEATH) return;
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> handle(packet, id));
    }

    private void handle(ClientboundEntityEventPacket packet, byte id) {
        Minecraft mc = Minecraft.getInstance();
        if (!isEnabled() || mc.level == null || mc.player == null) return;
        Entity entity = packet.getEntity(mc.level);
        if (!(entity instanceof Player player)) return;
        if (player == mc.player && !self.isEnabled()) return;
        String name = player.getGameProfile().name();

        if (id == EntityEvent.PROTECTED_FROM_DEATH) {
            int count = pops.merge(name, 1, Integer::sum);
            ChatUtil.info(Lang.format("%s popped a totem (%d)", name, count));
        } else {
            Integer count = pops.remove(name);
            if (count != null && count > 0) ChatUtil.warn(Lang.format("%s died after %d pops", name, count));
        }
    }

    @EventHandler
    private void onWorld(WorldChangeEvent event) {
        pops.clear();
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        pops.clear();
    }
}
