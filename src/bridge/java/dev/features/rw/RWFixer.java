package dev.features.rw;

import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.game.ChatUtil;
import dev.ui.kit.Lang;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.resources.server.PackReloadConfig;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class RWFixer extends Module {
    private static final Logger LOG = LoggerFactory.getLogger("ruhtles/RWFixer");
    private static final Path CACHE = FabricLoader.getInstance().getGameDir().resolve("ruhtles").resolve("rw-packs");

    private final BooleanSetting spoof = add(new BooleanSetting("Spoof Status", "Tell the server the pack is loaded right away so you are not held while it downloads", true));
    private final BooleanSetting notify = add(new BooleanSetting("Notifications", "Write to chat when the pack is fixed or fails", true));

    public RWFixer() {
        super("RWFixer", "Repairs the ReallyWorld resource pack so it loads correctly on this version", Category.MISC);
    }

    @Override
    public boolean enabledByDefault() {
        return true;
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!spoof.isEnabled() || !(event.packet instanceof ClientboundResourcePackPushPacket push)) return;
        if (!RwServer.connected()) return;
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) return;
        connection.send(new ServerboundResourcePackPacket(push.id(), ServerboundResourcePackPacket.Action.ACCEPTED));
        connection.send(new ServerboundResourcePackPacket(push.id(), ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
    }

    /** Called from the pack source mixin before server packs are opened. */
    public static List<PackReloadConfig.IdAndPath> process(List<PackReloadConfig.IdAndPath> packs) {
        RWFixer self = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(RWFixer.class);
        if (self == null || !self.isEnabled() || packs.isEmpty() || !RwServer.connected()) return packs;
        List<PackReloadConfig.IdAndPath> out = new ArrayList<>(packs.size());
        for (PackReloadConfig.IdAndPath pack : packs) {
            try {
                Path fixed = RwPackRewriter.fixedPath(CACHE, pack.path());
                out.add(new PackReloadConfig.IdAndPath(pack.id(), fixed));
                self.say(Lang.tr("Resource pack fixed and applied"), false);
            } catch (Exception e) {
                LOG.error("Could not fix ReallyWorld pack {}", pack.id(), e);
                self.say(Lang.format("Could not fix the resource pack: %s", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()), true);
                out.add(pack);
            }
        }
        return out;
    }

    private volatile String pending;
    private volatile boolean pendingError;

    private void say(String text, boolean error) {
        if (!notify.isEnabled()) return;
        pending = text;
        pendingError = error;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        String text = pending;
        if (text == null || Minecraft.getInstance().player == null) return;
        pending = null;
        if (pendingError) ChatUtil.warn("RWFixer: " + text);
        else ChatUtil.info("RWFixer: " + text);
    }
}
