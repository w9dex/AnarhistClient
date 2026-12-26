package dev.features.autosell;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.ReceiveMessageEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.TextSetting;
import dev.game.ChatUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;

import java.util.List;
import java.util.Locale;

/**
 * Port of Britva's AutoSell in its bind mode: one press takes a snapshot of the chosen slots, looks each item up with
 * /ah search, reads the cheapest lot, applies the markup or discount and lists it with /ah sell, then switches off.
 */
public class AutoSell extends Module {
    final ModeSetting sellMode = add(new ModeSetting("Sell mode", "Auto- undercuts the cheapest lot, Auto+ adds to it, Fixed uses the price list", "Auto-", List.of("Auto-", "Auto+", "Fixed")));
    final ModeSetting adjustmentMode = add(new ModeSetting("Adjustment", "How the cheapest lot price is changed", "Percent", List.of("Percent", "Amount"))
            .visibleWhen(this::isAutomaticPriceMode));
    final TextSetting percentageAdjustment = add(new TextSetting("Percent (+/-)", "Percent added to or taken off the cheapest lot", "1")
            .visibleWhen(() -> adjustmentMode.is("Percent") && isAutomaticPriceMode()));
    final TextSetting amountAdjustment = add(new TextSetting("Amount (+/-)", "Sum added to or taken off the cheapest lot", "1000")
            .visibleWhen(() -> adjustmentMode.is("Amount") && isAutomaticPriceMode()));
    final TextSetting fixedPrices = add(new TextSetting("Fixed prices", "Price per item: name=price, name=price", "", 2048, "Сфера Ареса=1500000")
            .visibleWhen(this::isFixedPriceMode));
    final ModeSetting saleScope = add(new ModeSetting("Sell from", "Which slots are sold", "Hand", Rules.SCOPES));

    final dev.core.module.setting.BooleanSetting logs = add(new dev.core.module.setting.BooleanSetting("Logs", "Writes each step to chat: what is searched, how many lots, the cheapest price and what is listed", true));

    private AutoSellBindWorkflow workflow;
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("AutoSell");

    static void say(String message) {
        ChatUtil.send(ChatUtil.prefix("autosell").append(net.minecraft.network.chat.Component.literal(message).withStyle(net.minecraft.ChatFormatting.GRAY)));
    }

    static void log(String message) {
        LOGGER.info(message);
        AutoSell self = dev.boot.Ruhtles.MODULES == null ? null : dev.boot.Ruhtles.MODULES.get(AutoSell.class);
        if (self != null && self.logs.isEnabled()) AutoSell.say(message);
    }

    public AutoSell() {
        super("AutoSell", "Lists items on the auction at the cheapest lot price, adjusted, then turns off", Category.MISC);
    }

    boolean isAutomaticPriceMode() {
        return sellMode.is("Auto-") || sellMode.is("Auto+");
    }

    boolean isHigherAutoPriceMode() {
        return sellMode.is("Auto+");
    }

    boolean isFixedPriceMode() {
        return sellMode.is("Fixed");
    }

    /** Britva read sellprice_&lt;key&gt; from the AutoBuy config; here it is the "Fixed prices" list. */
    int getFixedSellUnitPrice(String itemKey) {
        if (itemKey == null) return 0;
        String wanted = itemKey.strip().toLowerCase(Locale.ROOT);
        for (String part : fixedPrices.get().split("[,;\n]")) {
            int eq = part.lastIndexOf('=');
            if (eq <= 0) continue;
            if (!part.substring(0, eq).strip().toLowerCase(Locale.ROOT).equals(wanted)) continue;
            String price = part.substring(eq + 1).strip().toLowerCase(Locale.ROOT).replace("_", "").replace(" ", "");
            long multiplier = 1;
            if (price.endsWith("kk") || price.endsWith("кк")) { multiplier = 1_000_000; price = price.substring(0, price.length() - 2); }
            else if (price.endsWith("k") || price.endsWith("к")) { multiplier = 1_000; price = price.substring(0, price.length() - 1); }
            try {
                long value = Math.round(Double.parseDouble(price.replace(',', '.')) * multiplier);
                return (int) Math.max(0, Math.min(Integer.MAX_VALUE, value));
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }

    @Override
    protected void onEnable() {
        cancelWorkflow();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            AutoSell.say("сначала зайди в мир");
            setEnabled(false);
            return;
        }
        workflow = new AutoSellBindWorkflow(this, saleScope.get(), mc.player.getInventory().getSelectedSlot());
    }

    @Override
    protected void onDisable() {
        cancelWorkflow();
    }

    private void cancelWorkflow() {
        AutoSellBindWorkflow current = workflow;
        workflow = null;
        if (current != null) current.cancel();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        if (isEnabled()) setEnabled(false);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        AutoSellBindWorkflow current = workflow;
        if (current != null) current.tick();
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        AutoSellBindWorkflow current = workflow;
        if (current != null && (event.packet instanceof ClientboundContainerSetContentPacket || event.packet instanceof ClientboundContainerSetSlotPacket)) {
            current.onPacket(event.packet);
        }
    }

    @EventHandler
    private void onMessage(ReceiveMessageEvent event) {
        AutoSellBindWorkflow current = workflow;
        if (current != null && event.message != null) current.onSystemChat(event.message.getString());
    }
}
