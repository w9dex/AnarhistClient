package dev.features.misc;

import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.TextSetting;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.BrandPayload;

import java.util.List;

/** Tells the server the game is plain vanilla: the client brand is changed and the mod loader channels are not announced. */
public class ClientSpoof extends Module {
    private final ModeSetting brand = add(new ModeSetting("Brand", "What client the server is told you play on", "Vanilla", List.of("Vanilla", "Lunar", "Forge", "Custom")));
    private final TextSetting custom = add(new TextSetting("Custom brand", "The brand to send", "vanilla", 32, "vanilla"));
    private final BooleanSetting channels = add(new BooleanSetting("Hide channels", "Does not send the mod channels Fabric and mods register, only the brand goes out", true));

    public ClientSpoof() {
        super("ClientSpoof", "Makes the server see vanilla Minecraft instead of Fabric", Category.MISC);
        custom.visibleWhen(() -> brand.is("Custom"));
    }

    @Override
    public boolean enabledByDefault() {
        return false;
    }

    private static ClientSpoof active() {
        ClientSpoof self = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(ClientSpoof.class);
        return self != null && self.isEnabled() ? self : null;
    }

    /** The brand to report, or null to keep the real one. */
    public static String brand() {
        ClientSpoof self = active();
        if (self == null) return null;
        return switch (self.brand.get()) {
            case "Lunar" -> "lunarclient:v2.18.3-2451";
            case "Forge" -> "forge";
            case "Custom" -> self.custom.get().isBlank() ? "vanilla" : self.custom.get().strip();
            default -> "vanilla";
        };
    }

    @EventHandler
    private void onSend(PacketEvent.Send event) {
        if (!channels.isEnabled() || !(event.packet instanceof ServerboundCustomPayloadPacket payload)) return;
        if (payload.payload() instanceof BrandPayload) return;
        event.setCancelled(true);
    }
}
