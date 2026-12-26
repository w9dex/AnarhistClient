package dev.features.player.itemcrafter;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

public final class AuctionLotSelector {
   private static final long INVALID_DIRECT_PRICE = Long.MAX_VALUE;
   private static final long INVALID_CACHED_PRICE = Long.MAX_VALUE;
   private static final long INVALID_STACK_PRICE = Long.MAX_VALUE;
   private static final long NO_LORE_PRICE = Long.MAX_VALUE;
   private static final long EMPTY_LORE_PRICE = Long.MAX_VALUE;
   private static final long INVALID_EXPLICIT_PRICE = Long.MIN_VALUE;
   private static final long INVALID_COINS_PRICE = Long.MIN_VALUE;
   private static final long NO_MATCHING_PRICE = Long.MAX_VALUE;
   private static final long INVALID_COLLECTED_PRICE = Long.MAX_VALUE;
   private static final double PERCENT_SCALE = 100.0;

   public static List<Lot> collectLots(
      AbstractContainerMenu menu,
      Predicate<ItemStack> itemFilter,
      int remainingCount,
      double maxUnitPrice,
      boolean preferSmallStacks,
      AutomationTimingConfig config
   ) {
      List<Lot> lots = new ArrayList<>();
      if (menu == null) {
         return lots;
      }

      List<String> blacklist = config.nameBlacklist();
      double tieEpsilon = config.tieEpsilon();
      boolean avoidOvershoot = config.avoidOvershoot() && remainingCount > 0;
      int auctionSlotCount = menu.slots.size() - 36;
      if (auctionSlotCount < 0) {
         auctionSlotCount = menu.slots.size();
      }

      boolean hasFittingStack = false;

      for (int slot = 0; slot < auctionSlotCount; slot++) {
         ItemStack stack = menu.getSlot(slot).getItem();
         if (!stack.isEmpty() && itemFilter.test(stack)) {
            String name = stack.getHoverName().getString();
            if (!isBlacklisted(name, blacklist)) {
               int count = stack.getCount();
               if (count > 0) {
                  long totalPrice = getLotPrice(stack, slot);
                  if (totalPrice > 0L && totalPrice != INVALID_COLLECTED_PRICE) {
                     Lot lot = new Lot(
                        slot, count, totalPrice, name
                     );
                     if (!(maxUnitPrice > 0.0) || !(lot.unitPrice > maxUnitPrice)) {
                        if (avoidOvershoot && count <= remainingCount) {
                           hasFittingStack = true;
                        }

                        lots.add(lot);
                     }
                  }
               }
            }
         }
      }

      if (avoidOvershoot && hasFittingStack) {
         lots.removeIf(lot -> lot.count > remainingCount);
      }

      lots.sort(
         (first, second) -> compareLots(
            first, second, tieEpsilon, preferSmallStacks
         )
      );
      return lots;
   }

   private static String afterColon(String text) {
      int colon = text.indexOf(58);
      return colon >= 0 && colon + 1 < text.length()
         ? text.substring(colon + 1)
         : text;
   }

   private AuctionLotSelector() {
   }

   public static Lot selectLot(
      AbstractContainerMenu menu,
      Predicate<ItemStack> itemFilter,
      int remainingCount,
      double maxUnitPrice,
      long balance,
      boolean preferSmallStacks,
      AutomationTimingConfig config
   ) {
      List<Lot> lots = collectLots(
         menu, itemFilter, remainingCount, maxUnitPrice, preferSmallStacks, config
      );
      if (lots.isEmpty()) {
         return null;
      }

      if (!config.humanizationEnabled()) {
         return lots.get(0);
      }

      List<Lot> candidates = lots;
      if (balance >= 0L) {
         List<Lot> affordableLots = new ArrayList<>();

         for (Lot lot : lots) {
            if (lot.totalPrice <= balance) {
               affordableLots.add(lot);
            }
         }

         if (affordableLots.isEmpty()) {
            return lots.get(0);
         }

         candidates = affordableLots;
      }

      Lot bestLot = candidates.get(0);
      double maxPremiumUnitPrice = bestLot.unitPrice * (1.0 + Math.max(0.0, config.maxPricePremiumPercent()) / PERCENT_SCALE);
      ThreadLocalRandom random = ThreadLocalRandom.current();
      if (random.nextDouble() < config.totalPriceBiasChance()) {
         Lot cheapestTotalLot = bestLot;

         for (Lot lot : candidates) {
            if (lot.totalPrice < cheapestTotalLot.totalPrice) {
               cheapestTotalLot = lot;
            }
         }

         if (cheapestTotalLot != bestLot && cheapestTotalLot.unitPrice <= maxPremiumUnitPrice) {
            return cheapestTotalLot;
         }
      }

      if (random.nextDouble() < config.bestSelectChance()) {
         return bestLot;
      }

      int topCount = Math.max(1, Math.min(config.randomTopLotCount(), candidates.size()));
      List<Lot> eligibleTopLots = new ArrayList<>(topCount);

      for (int index = 0; index < topCount; index++) {
         Lot lot = candidates.get(index);
         if (lot == bestLot || lot.unitPrice <= maxPremiumUnitPrice) {
            eligibleTopLots.add(lot);
         }
      }

      return eligibleTopLots.get(random.nextInt(eligibleTopLots.size()));
   }

   private static int compareLots(
      Lot first, Lot second, double tieEpsilon, boolean preferSmallStacks
   ) {
      double scaledPriceDifference = (double)first.totalPrice * second.count
         - (double)second.totalPrice * first.count;
      double scaledTolerance = tieEpsilon * first.count * second.count;
      if (scaledPriceDifference < -scaledTolerance) {
         return -1;
      } else if (scaledPriceDifference > scaledTolerance) {
         return 1;
      } else {
         return preferSmallStacks && first.count != second.count
            ? Integer.compare(first.count, second.count)
            : Integer.compare(first.slot, second.slot);
      }
   }

   public static int countAuctionItems(AbstractContainerMenu menu) {
      if (menu == null) {
         return 0;
      }

      int auctionSlotCount = menu.slots.size() - 36;
      if (auctionSlotCount < 0) {
         auctionSlotCount = menu.slots.size();
      }

      if (auctionSlotCount > 9) {
         auctionSlotCount -= 9;
      }

      int count = 0;

      for (int slot = 0; slot < auctionSlotCount; slot++) {
         if (!menu.getSlot(slot).getItem().isEmpty()) {
            count++;
         }
      }

      return count;
   }

   private static boolean isUnitPriceLine(String text) {
      return text.contains("за шт")
         || text.contains("за 1")
         || text.contains("/шт")
         || text.contains("за единиц");
   }

   public static long getLotPrice(ItemStack stack, int slot) {
      long lorePrice = parseLorePrice(stack);
      if (lorePrice > 0L && lorePrice != INVALID_DIRECT_PRICE) {
         return lorePrice;
      }

      long cachedPrice = AuctionPrice.parseAuctionPrice(AuctionPrice.getSlotComponentsText(slot));
      return cachedPrice <= 0L ? INVALID_CACHED_PRICE : cachedPrice;
   }

   private static String lowercaseText(Component component) {
      String text = component == null ? "" : component.getString();
      return text == null ? "" : text.toLowerCase();
   }

   private static long parseLorePrice(ItemStack stack) {
      if (stack != null && !stack.isEmpty()) {
         ItemLore lore = stack.get(DataComponents.LORE);
         if (lore == null) {
            return NO_LORE_PRICE;
         }

         List<Component> lines = lore.lines();
         if (lines.isEmpty()) {
            return EMPTY_LORE_PRICE;
         }

         int firstPriceLine = 0;

         for (int index = 0; index < lines.size(); index++) {
            if (lowercaseText(lines.get(index)).contains("купить")) {
               firstPriceLine = index;
               break;
            }
         }

         for (int index = firstPriceLine;
            index < lines.size();
            index++
         ) {
            String text = lowercaseText(lines.get(index));
            if (text.contains("цена") && !isUnitPriceLine(text)) {
               long price = MagnitudeNumberParser.parseFirst(afterColon(text), INVALID_EXPLICIT_PRICE);
               if (price > 0L) {
                  return price;
               }
            }
         }

         for (int index = firstPriceLine;
            index < lines.size();
            index++
         ) {
            String text = lowercaseText(lines.get(index));
            if (text.indexOf(36) >= 0 || text.contains("монет")) {
               long price = MagnitudeNumberParser.parseFirst(afterColon(text), INVALID_COINS_PRICE);
               if (price > 0L) {
                  return price;
               }
            }
         }

         return NO_MATCHING_PRICE;
      } else {
         return INVALID_STACK_PRICE;
      }
   }

   public static boolean isBlacklisted(String name, List<String> blacklist) {
      if (name != null && !name.isEmpty() && !blacklist.isEmpty()) {
         String uppercaseName = name.toUpperCase();

         for (String blockedName : blacklist) {
            if (blockedName != null
               && !blockedName.isEmpty()
               && uppercaseName.contains(blockedName.toUpperCase())) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public static final class Lot {
      public final int slot;
      public final int count;
      public final long totalPrice;
      public final double unitPrice;
      public final String name;

      Lot(int slot, int count, long totalPrice, String name) {
         this.slot = slot;
         this.count = count;
         this.totalPrice = totalPrice;
         this.unitPrice = (double)totalPrice / count;
         this.name = name;
      }
   }
}
