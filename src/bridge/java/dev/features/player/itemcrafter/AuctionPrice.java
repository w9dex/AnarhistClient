package dev.features.player.itemcrafter;

import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.world.item.ItemStack;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** FunTime auction price parsing, ported from BritvaClient.parseAuctionPrice / getSlotComponentsText. */
public final class AuctionPrice {
    private static final String AUCTION_BUY_MARKER_REGEX = "literal\\{\\s*➥\\s*Нажмите\\s*\\}.*?literal\\{\\s*купить\\s*\\}";
    private static final String AUCTION_PRICE_REGEX = "Цен[аa]:\\s*\\}\\[style=\\{color=#FFFFE6[^\\]]*?siblings=\\[literal\\{\\s*\\$?\\s*([\\d,]+)\\s*\\}\\[style=\\{color=#00FF00";
    private static final Pattern auctionBuyMarkerPattern = Pattern.compile(AUCTION_BUY_MARKER_REGEX, Pattern.DOTALL);
    private static final Pattern auctionPricePattern = Pattern.compile(AUCTION_PRICE_REGEX, Pattern.DOTALL);
    private static final long FAILURE = Long.MAX_VALUE;

    private AuctionPrice() {
    }

    public static long parseAuctionPrice(String listingText) {
        if (listingText == null) return FAILURE;
        Matcher buyMarkerMatcher = auctionBuyMarkerPattern.matcher(listingText);
        if (!buyMarkerMatcher.find()) return FAILURE;
        Matcher priceMatcher = auctionPricePattern.matcher(listingText.substring(buyMarkerMatcher.end()));
        if (!priceMatcher.find()) return FAILURE;
        String priceDigits = priceMatcher.group(1).replace(",", "");
        if (priceDigits.isEmpty()) return FAILURE;
        try {
            return Long.parseLong(priceDigits);
        } catch (NumberFormatException invalidPrice) {
            return FAILURE;
        }
    }

    public static String getSlotComponentsText(int slotIndex) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.containerMenu != null && slotIndex >= 0 && slotIndex < mc.player.containerMenu.slots.size()) {
            ItemStack stack = mc.player.containerMenu.getSlot(slotIndex).getItem();
            DataComponentMap components = stack.getComponents();
            return components != null ? components.toString() : "";
        }
        return "";
    }

    /** Ported from SessionResourcePackState.isAccepted for the main player: true when a server/ pack is selected. */
    public static boolean serverResourcePackAccepted() {
        for (String packId : Minecraft.getInstance().getResourcePackRepository().getSelectedIds()) {
            if (packId.startsWith("server/")) return true;
        }
        return false;
    }
}
