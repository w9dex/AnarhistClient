package dev.features.player;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.TextSetting;
import dev.features.player.itemcrafter.AfkTurnController;
import dev.features.player.itemcrafter.AuctionLotSelector;
import dev.features.player.itemcrafter.AuctionPrice;
import dev.features.player.itemcrafter.AutomationTimingConfig;
import dev.features.player.itemcrafter.IdleCameraMotion;
import dev.features.player.itemcrafter.RandomizedInventoryClicks;
import dev.features.player.itemcrafter.Stopwatch;
import dev.features.player.itemcrafter.TraceLog;
import dev.game.ChatUtil;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.util.Mth;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

public class ItemCrafter extends Module {
   private int actionsSinceThoughtPause = 0;
   private int thoughtPauseActionThreshold = 0;
   private long thoughtPauseUntilMillis = 0L;
   private int emptyBalanceAttempts = 0;
   private int emptyBalanceAttemptLimit = 0;
   private long emptyBalanceCooldownUntilMillis = 0L;
   ModeSetting craftItemSetting;
   TextSetting fireworkSellPriceSetting;
   TextSetting gunpowderStackPriceSetting;
   TextSetting sugarCaneStackPriceSetting;
   TextSetting goldStackPriceSetting;
   TextSetting diamondStackPriceSetting;
   TextSetting appleStackPriceSetting;
   BooleanSetting useCraftCommandSetting;
   BooleanSetting sellTierItemsSetting;
   BooleanSetting autoInvisibilitySetting;
   TextSetting experienceSellPriceSetting;
   TextSetting goldenAppleSellPriceSetting;
   TextSetting enchantedAppleSellPriceSetting;
   TextSetting woodStackPriceSetting;
   TextSetting emeraldSwordSellPriceSetting;
   TextSetting dynamiteUnitPriceSetting;
   TextSetting redstoneStackPriceSetting;
   TextSetting tierWhiteSellPriceSetting;
   ModeSetting goldPurchaseModeSetting;
   TextSetting appleSellCountSetting;
   Stopwatch actionTimer;
   Stopwatch buyTimer;
   int auctionContainerId;
   Stopwatch auctionPageTimer;
   int suspiciousPriceContainerId;
   Stopwatch suspiciousPriceTimer;
   boolean soldNotificationPending;
   public static ItemCrafter.Phase phase = ItemCrafter.Phase.CheckInv;
   private ItemCrafter.Phase watchedPhase;
   private long watchedPhaseStartedMillis;
   private ItemCrafter.GbStep gbStep;
   private Stopwatch goldBlockConversionTimer;
   private ItemCrafter.TwBuy twBuy;
   private ItemCrafter.TwConvert twConvert;
   private ItemCrafter.TwConvStep twConvStep;
   private Stopwatch redstoneConversionTimer;
   private ItemCrafter.TwStep twStep;
   private Stopwatch tierWhiteCraftTimer;
   private static final int[] TIER_WHITE_DYNAMITE_SLOTS = new int[]{1, 2, 3, 4, 6, 7, 8, 9};
   private ItemCrafter.EsBuy esBuy;
   private ItemCrafter.EsShopStep esShopStep;
   private ItemCrafter.EsConvert esConvert;
   private ItemCrafter.EsConvStep esConvStep;
   private Stopwatch woodConversionTimer;
   private ItemCrafter.EsStep esStep;
   private Stopwatch emeraldSwordCraftTimer;
   private int emeraldSwordBatchCount;
   private ItemCrafter.ChBuy chBuy;
   private ItemCrafter.ChConvStep chConvStep;
   private Stopwatch enchantedAppleGoldConversionTimer;
   private ItemCrafter.ChStep enchantedAppleCraftStep;
   private Stopwatch enchantedAppleCraftTimer;
   private static final int[] SINGLE_INPUT_SLOTS = new int[]{1};
   private static final int[] FULL_GRID_INPUT_SLOTS = new int[]{1, 2, 3, 4, 5, 6, 7, 8, 9};
   private static final int[] APPLE_SURROUND_INPUT_SLOTS = new int[]{1, 2, 3, 4, 6, 7, 8, 9};
   private static final int[] CENTER_INPUT_SLOTS = new int[]{5};
   private static final int[] EMERALD_SWORD_EMERALD_SLOTS = new int[]{2, 5};
   private static final int[] EMERALD_SWORD_STICK_SLOTS = new int[]{8};
   private static final int[] STICK_RECIPE_PLANK_SLOTS = new int[]{2, 5};
   private Stopwatch missingRecipeTimer;
   private int auctionPagesFlipped;
   private Stopwatch auctionRefreshTimer;
   private int experienceMergeStep;
   private boolean aimingAtCraftingTable;
   private long craftAimStartedMillis;
   private long craftAimDurationMillis;
   private float craftAimStartYaw;
   private float craftAimStartPitch;
   private float craftAimTargetYaw;
   private float craftAimTargetPitch;
   private BlockPos craftingTablePosition;
   private ItemCrafter.ExpBuy expBuy;
   private ItemCrafter.ExpConvert expConvert;
   private ItemCrafter.ConvStep convStep;
   private Stopwatch goldNuggetConversionTimer;
   private ItemCrafter.DbStep dbStep;
   private boolean diamondConversionResultTaken;
   private Stopwatch diamondBlockConversionTimer;
   private boolean goldConversionResultTaken;
   private ItemCrafter.ExpStep expStep;
   private Stopwatch experienceCraftTimer;
   private int experienceCraftProgress;
   private static final int[] EXPERIENCE_NUGGET_SLOTS = new int[]{2, 4, 6, 8};
   private int experienceGoldProgress;
   private int experienceDiamondProgress;
   private ItemCrafter.GaBuy gaBuy;
   private ItemCrafter.GaStep gaStep;
   private Stopwatch goldenAppleCraftTimer;
   private final ItemCrafter.Signals pendingSignals = new ItemCrafter.Signals();
   private AfkTurnController afkTurnController;
   private ItemCrafter.SgStep sgStep;
   private Stopwatch sellTimer;
   private long sellTotalPrice;
   private int sellStackCount;
   private boolean sellResultPending;
   private int splitRemainingCount;
   private int splitContainerId;
   private int splitSourceSlot;
   private int splitTargetSlot;
   private Stopwatch splitClickTimer;
   private Predicate<ItemStack> sellItemMatcher;
   private static final Set<String> CRAFT_ACCESS_RANKS = Set.of(ItemCrafter.CRAFT_RANK_SQUID, ItemCrafter.CRAFT_RANK_HEAD, ItemCrafter.CRAFT_RANK_ELITE, ItemCrafter.CRAFT_RANK_TITAN, ItemCrafter.CRAFT_RANK_PRINCE, ItemCrafter.CRAFT_RANK_KNYAZ, ItemCrafter.CRAFT_RANK_DUKE);
   boolean fireworkCraftPending;
   private static final Set<String> FIREWORK_ACCESS_RANKS = Set.of(ItemCrafter.FIREWORK_RANK_ELITE, ItemCrafter.FIREWORK_RANK_TITAN, ItemCrafter.FIREWORK_RANK_PRINCE, ItemCrafter.FIREWORK_RANK_KNYAZ, ItemCrafter.FIREWORK_RANK_DUKE);
   public static int currentBalance = 0;
   boolean balanceKnown;
   boolean fireworkSellPending;
   Stopwatch fireworkActionTimer;
   private boolean drinkingInvisibility;
   private Stopwatch invisibilityUseTimer;
   private ItemCrafter.CraftStep craftStep;
   private Item fireworkIngredient;
   private int fireworkIngredientSlot;
   private boolean craftingPaper;
   private Stopwatch fireworkCraftTimer;
   private static final long NANOS_PER_MILLISECOND = 1000000L;
   private static final long LARGE_REMAINDER_PRICE_THRESHOLD = 10000L;
   private static final long PHASE_STALL_TIMEOUT_MILLIS = 300000L;
   private static final double SHOP_OPEN_DELAY_MILLIS = 1000.0;
   private static final double SHOP_SELECTION_DELAY_MILLIS = 800.0;
   private static final double SHOP_BUY_DELAY_MILLIS = 800.0;
   private static final int DEFAULT_MAX_INGREDIENT_COUNT = Integer.MAX_VALUE;
   private static final int INITIAL_MIN_GRID_COUNT = Integer.MAX_VALUE;
   private static final double MISSING_RECIPE_LOG_INTERVAL_MILLIS = 60000.0;
   private static final double INGOTS_PER_GOLD_BLOCK = 9.0;
   private static final long UNKNOWN_AVAILABLE_BALANCE = -1L;
   private static final long MILLIS_PER_COOLDOWN_SECOND = 1000L;
   private static final double COST_GOLD_STACK_SIZE = 64.0;
   private static final double COST_INGOTS_PER_BLOCK = 9.0;
   private static final double COST_INGOT_STACK_SIZE = 64.0;
   private static final double COST_DIAMOND_STACK_SIZE = 64.0;
   private static final double COST_APPLE_STACK_SIZE = 64.0;
   private static final double UNKNOWN_RECIPE_COST = -1.0;
   private static final double EXPERIENCE_GOLD_COST_PER_OUTPUT = 0.4444444444444444;
   private static final double GOLDEN_APPLE_INGOT_COUNT = 8.0;
   private static final double ENCHANTED_APPLE_INGOT_COUNT = 72.0;
   private static final double DEFAULT_COST_MARKUP_MULTIPLIER = 1.1;
   private static final double COST_MARKUP_MULTIPLIER = 1.1;
   private static final long COST_ROUNDING_OFFSET = 99L;
   private static final long COST_ROUNDING_DIVISOR = 100L;
   private static final long COST_ROUNDING_MULTIPLIER = 100L;
   private static final double PROFIT_PERCENT_SCALE = 100.0;
   private static final double INITIAL_CRAFT_TABLE_DISTANCE_SQUARED = Double.MAX_VALUE;
   private static final double TABLE_SEARCH_CENTER_X = 0.5;
   private static final double TABLE_SEARCH_CENTER_Y = 0.5;
   private static final double TABLE_SEARCH_CENTER_Z = 0.5;
   private static final double TABLE_AIM_CENTER_X = 0.5;
   private static final double TABLE_AIM_CENTER_Y = 0.5;
   private static final double TABLE_AIM_CENTER_Z = 0.5;
   private static final double TABLE_YAW_OFFSET_DEGREES = 90.0;
   private static final float AIM_SMOOTHSTEP_COEFFICIENT = 3.0F;
   private static final double TABLE_CLICK_CENTER_X = 0.5;
   private static final double TABLE_CLICK_CENTER_Y = 0.5;
   private static final double TABLE_CLICK_CENTER_Z = 0.5;
   private static final double FIREWORK_HAND_SWAP_DELAY_MILLIS = 500.0;
   private static final double FIREWORK_BOOST_DELAY_MILLIS = 500.0;
   private static final double INVISIBILITY_ACTION_DELAY_MILLIS = 150.0;
   private static final String CRAFT_RANK_SQUID = "Сквид";
   private static final String CRAFT_RANK_HEAD = "Глава";
   private static final String CRAFT_RANK_ELITE = "Элита";
   private static final String CRAFT_RANK_TITAN = "Титан";
   private static final String CRAFT_RANK_PRINCE = "Принц";
   private static final String CRAFT_RANK_KNYAZ = "Князь";
   private static final String CRAFT_RANK_DUKE = "Герцог";
   private static final String FIREWORK_RANK_ELITE = "Элита";
   private static final String FIREWORK_RANK_TITAN = "Титан";
   private static final String FIREWORK_RANK_PRINCE = "Принц";
   private static final String FIREWORK_RANK_KNYAZ = "Князь";
   private static final String FIREWORK_RANK_DUKE = "Герцог";


   private int countCarriedItem(Item item) {
      ItemStack carriedStack = this.getCarriedStack();
      return !carriedStack.isEmpty() && carriedStack.getItem() == item
         ? carriedStack.getCount()
         : 0;
   }


   private int findEmptyInventoryMenuSlot(AbstractContainerMenu menu) {
      for (int slotIndex = 0; slotIndex < menu.slots.size(); slotIndex++) {
         Slot slot = menu.slots.get(slotIndex);
         if (slot != null && slot.container == mc.player.getInventory() && !slot.hasItem()) {
            return slotIndex;
         }
      }

      return -1;
   }


   private int toInventoryMenuSlot(int inventoryIndex) {
      if (inventoryIndex >= 9 && inventoryIndex <= 35) {
         return inventoryIndex;
      } else {
         return inventoryIndex >= 0 && inventoryIndex <= 8 ? inventoryIndex + 36 : -1;
      }
   }

   private RecipeDisplayId findExperienceRecipe() {
      return this.findRecipeForOutput(Items.EXPERIENCE_BOTTLE);
   }

   private void distributeCarriedStack(CraftingMenu menu, int[] inputSlots) {
      int containerId = menu.containerId;
      mc.gameMode.handleContainerInput(containerId, -999, AbstractContainerMenu.getQuickcraftMask(0, 0), ContainerInput.QUICK_CRAFT, mc.player);

      for (int slotIndex : inputSlots) {
         if (menu.getSlot(slotIndex).mayPlace(menu.getCarried())) {
            mc.gameMode
               .handleContainerInput(
                  containerId, slotIndex, AbstractContainerMenu.getQuickcraftMask(1, 0), ContainerInput.QUICK_CRAFT, mc.player
               );
         }
      }

      mc.gameMode.handleContainerInput(containerId, -999, AbstractContainerMenu.getQuickcraftMask(2, 0), ContainerInput.QUICK_CRAFT, mc.player);
   }

   private boolean tickEnchantedAppleCraft(CraftingMenu menu) {
      if (!this.enchantedAppleCraftTimer.hasElapsed(getTimingConfig().craftStepDelayMillis(), false)) {
         return false;
      }

      switch (this.enchantedAppleCraftStep) {
         case CHECK:
            if (this.countInventoryItem(Items.GOLD_BLOCK) >= 8 && this.countInventoryItem(Items.APPLE) >= 1) {
               this.enchantedAppleCraftStep = ItemCrafter.ChStep.PLACE_RECIPE;
               this.enchantedAppleCraftTimer.reset();
               return false;
            }

            return true;
         case PLACE_RECIPE:
            RecipeDisplayId recipe = this.findRecipeForOutput(Items.ENCHANTED_GOLDEN_APPLE);
            if (recipe == null) {
               this.reportMissingRecipe("зачарованное яблоко");
               if (this.fillIngredientSlots(menu, APPLE_SURROUND_INPUT_SLOTS, Items.GOLD_BLOCK) && this.fillIngredientSlots(menu, CENTER_INPUT_SLOTS, Items.APPLE)) {
                  this.enchantedAppleCraftStep = ItemCrafter.ChStep.TAKE_RESULT;
                  this.enchantedAppleCraftTimer.reset();
                  return false;
               }

               this.enchantedAppleCraftTimer.reset();
               return false;
            }

            mc.gameMode.handlePlaceRecipe(menu.containerId, recipe, true);
            this.enchantedAppleCraftStep = ItemCrafter.ChStep.TAKE_RESULT;
            this.enchantedAppleCraftTimer.reset();
            return false;
         case TAKE_RESULT:
            ItemStack carriedStack = this.getCarriedStack();
            if (!carriedStack.isEmpty()) {
               int emptyInventorySlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (emptyInventorySlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, emptyInventorySlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.enchantedAppleCraftTimer.reset();
               return false;
            } else {
               if (menu.getSlot(0).getItem().getItem() == Items.ENCHANTED_GOLDEN_APPLE) {
                  mc.gameMode.handleContainerInput(menu.containerId, 0, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.enchantedAppleCraftTimer.reset();
                  return false;
               }

               this.enchantedAppleCraftStep = ItemCrafter.ChStep.CLEAR;
               this.enchantedAppleCraftTimer.reset();
               return false;
            }
         case CLEAR:
            for (int clearSlot = 1; clearSlot <= 9; clearSlot++) {
               if (!menu.getSlot(clearSlot).getItem().isEmpty()) {
                  mc.gameMode.handleContainerInput(menu.containerId, clearSlot, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.enchantedAppleCraftTimer.reset();
                  return false;
               }
            }

            if (this.countInventoryItem(Items.GOLD_BLOCK) >= 8 && this.countInventoryItem(Items.APPLE) >= 1) {
               this.enchantedAppleCraftStep = ItemCrafter.ChStep.CHECK;
               this.enchantedAppleCraftTimer.reset();
               return false;
            }

            this.enchantedAppleCraftStep = ItemCrafter.ChStep.CHECK;
            return true;
         default:
            return false;
      }
   }

   private boolean isThoughtPauseActive() {
      return this.thoughtPauseUntilMillis > monotonicMillis();
   }

   private RecipeDisplayId findRecipeForOutput(Item outputItem) {
      try {
         ClientRecipeBook recipeBook = mc.player.getRecipeBook();
         ContextMap displayContext = SlotDisplayContext.fromLevel(mc.level);
         List<RecipeCollection> collections = recipeBook.getCollections();

         for (int collectionIndex = collections.size() - 1; collectionIndex >= 0; collectionIndex--) {
            List<RecipeDisplayEntry> recipes = collections.get(collectionIndex).getRecipes();

            for (int recipeIndex = recipes.size() - 1; recipeIndex >= 0; recipeIndex--) {
               RecipeDisplayEntry recipe = recipes.get(recipeIndex);

               for (ItemStack resultStack : recipe.resultItems(displayContext)) {
                  if (!resultStack.isEmpty() && resultStack.getItem() == outputItem) {
                     return recipe.id();
                  }
               }
            }
         }
      } catch (Throwable recipeLookupFailure) {
         recipeLookupFailure.printStackTrace();
      }

      return null;
   }

   private boolean flipAuctionPage(ChestMenu menu) {
      boolean serverPackAccepted = AuctionPrice.serverResourcePackAccepted();
      int nextPageSlot = serverPackAccepted ? getTimingConfig().serverPackNextPageSlot() : getTimingConfig().nextPageSlot();
      if (nextPageSlot >= 0 && nextPageSlot < menu.slots.size()) {
         ItemStack nextPageStack = menu.getSlot(nextPageSlot).getItem();
         if (nextPageStack.isEmpty()) {
            return false;
         }

         RandomizedInventoryClicks.clickRandomized(menu.containerId, nextPageSlot);
         return true;
      } else {
         return false;
      }
   }

   public boolean hasCraftAccessRank() {
      if (mc.level == null) {
         return false;
      }

      Scoreboard scoreboard = mc.level.getScoreboard();
      Objective sidebar = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
      if (sidebar == null) {
         return false;
      }

      for (PlayerScoreEntry scoreEntry : scoreboard.listPlayerScores(sidebar)) {
         if (!scoreEntry.owner().startsWith("#")) {
            PlayerTeam team = scoreboard.getPlayersTeam(scoreEntry.owner());
            if (team != null) {
               String scoreText = PlayerTeam.formatNameForTeam(
                     team, Component.literal(scoreEntry.owner())
                  )
                  .getString();
               if (scoreText.contains("Ранг: ")) {
                  String rankName = scoreText.substring(scoreText.indexOf("Ранг: ") + 6)
                     .replaceAll("[^а-яёА-ЯЁ]+$", "")
                     .trim();
                  if (!rankName.isEmpty()) {
                     return CRAFT_ACCESS_RANKS.contains(rankName);
                  }
               }
            }
         }
      }

      return false;
   }

   private boolean hasCraftingGridItem(CraftingMenu menu, Item item) {
      for (int gridSlot = 1; gridSlot <= 9; gridSlot++) {
         if (menu.getSlot(gridSlot).getItem().getItem() == item) {
            return true;
         }
      }

      return false;
   }

   private void tickPhaseTimeout() {
      if (phase != this.watchedPhase) {
         this.watchedPhase = phase;
         this.watchedPhaseStartedMillis = System.currentTimeMillis();
      } else if (this.watchedPhaseStartedMillis == 0L) {
         this.watchedPhaseStartedMillis = System.currentTimeMillis();
      } else if (System.currentTimeMillis() - this.watchedPhaseStartedMillis >= PHASE_STALL_TIMEOUT_MILLIS) {
         TraceLog.log("crafter", "фаза " + phase + " не менялась 5 мин — сброс на CheckInv");
         if (mc.gui.screen() != null) {
            mc.player.closeContainer();
         }

         this.setUsingMainHandItem(false);
         this.drinkingInvisibility = false;
         phase = ItemCrafter.Phase.CheckInv;
         this.watchedPhase = phase;
         this.watchedPhaseStartedMillis = System.currentTimeMillis();
      }
   }

   private int countOrdinaryDynamite() {
      int count = 0;

      for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
         if (this.isOrdinaryDynamite(stack)) {
            count += stack.getCount();
         }
      }

      return count;
   }

   private int findEmptyChestSlot() {
      if (mc.player.containerMenu instanceof ChestMenu menu) {
         int chestSlotCount = menu.slots.size() - 36;
         if (chestSlotCount < 0) {
            chestSlotCount = 0;
         }

         for (int slotIndex = 0; slotIndex < chestSlotCount; slotIndex++) {
            if (menu.getSlot(slotIndex).getItem().isEmpty()) {
               return slotIndex;
            }
         }

         return -1;
      } else {
         return -1;
      }
   }

   private void tickGoldenAppleWorkflow() {
      switch (phase) {
         case CheckInv:
            int goldenAppleCount = this.countInventoryItem(Items.GOLDEN_APPLE);
            int goldIngotCount = this.countInventoryItem(Items.GOLD_INGOT);
            int appleCount = this.countInventoryItem(Items.APPLE);
            if (goldenAppleCount >= 1) {
               phase = ItemCrafter.Phase.Sell;
               return;
            }

            if (goldIngotCount >= 8 && appleCount >= 1) {
               phase = ItemCrafter.Phase.Craft;
               return;
            }

            if (goldIngotCount < 8) {
               if (this.countInventoryItem(Items.GOLD_BLOCK) >= 1) {
                  this.gbStep = ItemCrafter.GbStep.CHECK;
                  phase = ItemCrafter.Phase.ConvertGold;
                  return;
               }

               this.gaBuy = this.goldPurchaseModeSetting.is("Blocks") ? ItemCrafter.GaBuy.GOLD_BLOCK : ItemCrafter.GaBuy.GOLD_INGOT;
               phase = ItemCrafter.Phase.BuyItems;
               return;
            }

            if (appleCount < 1) {
               this.gaBuy = ItemCrafter.GaBuy.APPLE;
               phase = ItemCrafter.Phase.BuyItems;
               return;
            }

            phase = ItemCrafter.Phase.CheckInv;
            break;
         case BuyItems:
            this.buyGoldenAppleIngredients();
            break;
         case Craft:
            if (!(mc.gui.screen() instanceof CraftingScreen)) {
               this.gaStep = ItemCrafter.GaStep.CHECK;
               if (this.aimingAtCraftingTable || this.actionTimer.hasElapsed(getTimingConfig().openCraftingTableDelayMillis(), true)) {
                  this.openCraftingTable();
               }

               return;
            }

            CraftingMenu craftMenu = ((CraftingScreen)mc.gui.screen()).getMenu();
            if (this.tickGoldenAppleCraft(craftMenu)) {
               mc.player.closeContainer();
               this.gaStep = ItemCrafter.GaStep.CHECK;
               phase = ItemCrafter.Phase.Sell;
            }
            break;
         case ConvertGold:
            if (!(mc.gui.screen() instanceof CraftingScreen)) {
               this.gbStep = ItemCrafter.GbStep.CHECK;
               if (this.aimingAtCraftingTable || this.actionTimer.hasElapsed(getTimingConfig().openCraftingTableDelayMillis(), true)) {
                  this.openCraftingTable();
               }

               return;
            }

            CraftingMenu convertMenu = ((CraftingScreen)mc.gui.screen()).getMenu();
            if (this.tickGoldBlockConversion(convertMenu)) {
               this.gbStep = ItemCrafter.GbStep.CHECK;
               mc.player.closeContainer();
               phase = ItemCrafter.Phase.CheckInv;
            }
            break;
         case FireWorkBoost:
         default:
            phase = ItemCrafter.Phase.CheckInv;
            break;
         case Sell:
            long sellUnitPrice = this.getConfiguredSellUnitPrice(this.goldenAppleSellPriceSetting);
            int sellCount = this.getConfiguredSellCount();
            boolean sellComplete = this.tickSellItem(Items.GOLDEN_APPLE, sellUnitPrice, sellCount, false);
            if (sellComplete && this.sgStep == ItemCrafter.SgStep.OPEN) {
               phase = ItemCrafter.Phase.CheckInv;
            }
            break;
         case Perevist:
            this.tickStorageRelist();
            break;
         case OZhid:
            this.tickStorageWait();
      }
   }

   private static final Minecraft mc = Minecraft.getInstance();
   private static final String FIREWORK = "Firework";
   private static final String EXPERIENCE = "Experience";
   private static final String GOLDEN_APPLE = "Golden Apple";
   private static final String ENCHANTED_APPLE = "Enchanted Apple";
   private static final String EMERALD_SWORD = "Emerald Sword";
   private static final String TIER_WHITE = "Tier White";
   private boolean disableRequested;

   /** The workflow compares Britva's Russian craft keys; the setting shows English names. */
   private static String craftItemKey(String mode) {
      return switch (mode) {
         case FIREWORK -> "Фейерверк";
         case EXPERIENCE -> "Опыт";
         case GOLDEN_APPLE -> "Золотое яблоко";
         case ENCHANTED_APPLE -> "Чарка";
         case EMERALD_SWORD -> "Изумрудный меч";
         case TIER_WHITE -> "Таер вайт";
         default -> mode;
      };
   }

   private static void chat(String message) {
      ChatUtil.send(ChatUtil.prefix().append(Component.literal(message)));
   }

   private void sendNotification(String telegramMessage, String chatMessage) {
      chat(chatMessage);
   }

   /** Main-player branch of Britva's Module.setUsingItem: hold or release the use key. */
   private void setUsingMainHandItem(boolean usingItem) {
      if (usingItem && mc.player != null && mc.player.getItemInHand(InteractionHand.MAIN_HAND).has(DataComponents.EQUIPPABLE)) {
         usingItem = false;
      }
      if (mc.options != null && mc.options.keyUse.isDown() != usingItem) {
         mc.options.keyUse.setDown(usingItem);
      }
   }

   private TextSetting price(String name, String description, String defaultValue, java.util.function.BooleanSupplier visible) {
      return this.add(new TextSetting(name, description, defaultValue, 12, "0").visibleWhen(visible));
   }

   public ItemCrafter() {
      super("ItemCrafter", "Buys resources on the auction, crafts items and sells them back (FunTime)", Category.PLAYER);
      this.craftItemSetting = this.add(new ModeSetting("Craft", "What to craft and sell", FIREWORK,
         List.of(FIREWORK, EXPERIENCE, GOLDEN_APPLE, ENCHANTED_APPLE, EMERALD_SWORD, TIER_WHITE)));
      this.useCraftCommandSetting = this.add(new BooleanSetting("Use /craft", "Open the crafting grid with /craft instead of a nearby crafting table", false));
      this.sellTierItemsSetting = this.add(new BooleanSetting("Sell Crafted", "Sell the crafted Tier White instead of keeping it", true)
         .visibleWhen(() -> this.craftItemSetting.is(TIER_WHITE)));
      this.autoInvisibilitySetting = this.add(new BooleanSetting("Auto Invisibility", "Keep an invisibility potion effect up", false));
      this.fireworkSellPriceSetting = this.price("Firework Price", "Sell price of one firework", "2499", () -> this.craftItemSetting.is(FIREWORK));
      this.experienceSellPriceSetting = this.price("Experience Price", "Sell price of one experience bottle", "1000", () -> this.craftItemSetting.is(EXPERIENCE));
      this.goldenAppleSellPriceSetting = this.price("Golden Apple Price", "Sell price of one golden apple", "50000", () -> this.craftItemSetting.is(GOLDEN_APPLE));
      this.enchantedAppleSellPriceSetting = this.price("Enchanted Apple Price", "Sell price of one enchanted golden apple", "150000", () -> this.craftItemSetting.is(ENCHANTED_APPLE));
      this.emeraldSwordSellPriceSetting = this.price("Sword Price", "Sell price of one emerald sword", "15000", () -> this.craftItemSetting.is(EMERALD_SWORD));
      this.tierWhiteSellPriceSetting = this.price("Tier White Price", "Sell price of one Tier White", "150000", () -> this.craftItemSetting.is(TIER_WHITE));
      this.gunpowderStackPriceSetting = this.price("Gunpowder Price", "Max price for 64 gunpowder", "100000", () -> this.craftItemSetting.is(FIREWORK));
      this.sugarCaneStackPriceSetting = this.price("Sugar Cane Price", "Max price for 64 sugar cane", "30000", () -> this.craftItemSetting.is(FIREWORK));
      this.goldPurchaseModeSetting = this.add(new ModeSetting("Buy Gold As", "Buy gold as ingots or as blocks", "Ingots", List.of("Ingots", "Blocks"))
         .visibleWhen(() -> this.craftItemSetting.is(EXPERIENCE) || this.craftItemSetting.is(ENCHANTED_APPLE) || this.craftItemSetting.is(GOLDEN_APPLE)));
      this.goldStackPriceSetting = this.price("Gold Price", "Max price for 64 gold", "65000",
         () -> this.craftItemSetting.is(EXPERIENCE) || this.craftItemSetting.is(ENCHANTED_APPLE) || this.craftItemSetting.is(GOLDEN_APPLE));
      this.diamondStackPriceSetting = this.price("Diamond Price", "Max price for 64 diamonds", "250000", () -> this.craftItemSetting.is(EXPERIENCE));
      this.appleStackPriceSetting = this.price("Apple Price", "Max price for 64 apples", "300000",
         () -> this.craftItemSetting.is(ENCHANTED_APPLE) || this.craftItemSetting.is(GOLDEN_APPLE));
      this.woodStackPriceSetting = this.price("Wood Price", "Max price for 64 logs", "20000", () -> this.craftItemSetting.is(EMERALD_SWORD));
      this.dynamiteUnitPriceSetting = this.price("Dynamite Price", "Max price for one TNT", "5000", () -> this.craftItemSetting.is(TIER_WHITE));
      this.redstoneStackPriceSetting = this.price("Redstone Price", "Max price for 64 redstone dust", "30000", () -> this.craftItemSetting.is(TIER_WHITE));
      this.appleSellCountSetting = this.price("Apple Sell Count", "How many golden / enchanted apples go into one lot", "1",
         () -> this.craftItemSetting.is(ENCHANTED_APPLE) || this.craftItemSetting.is(GOLDEN_APPLE));
      this.actionTimer = new Stopwatch();
      this.buyTimer = new Stopwatch();
      this.auctionContainerId = -1;
      this.auctionPageTimer = new Stopwatch();
      this.suspiciousPriceContainerId = -1;
      this.suspiciousPriceTimer = new Stopwatch();
      this.soldNotificationPending = false;
      this.watchedPhase = null;
      this.watchedPhaseStartedMillis = 0L;
      this.gbStep = ItemCrafter.GbStep.CHECK;
      this.goldBlockConversionTimer = new Stopwatch();
      this.twBuy = ItemCrafter.TwBuy.DYNAMITE;
      this.twConvert = ItemCrafter.TwConvert.DUST_TO_BLOCK;
      this.twConvStep = ItemCrafter.TwConvStep.CHECK;
      this.redstoneConversionTimer = new Stopwatch();
      this.twStep = ItemCrafter.TwStep.CHECK;
      this.tierWhiteCraftTimer = new Stopwatch();
      this.esBuy = ItemCrafter.EsBuy.WOOD;
      this.esShopStep = ItemCrafter.EsShopStep.OPEN;
      this.esConvert = ItemCrafter.EsConvert.LOGS_TO_PLANKS;
      this.esConvStep = ItemCrafter.EsConvStep.CHECK;
      this.woodConversionTimer = new Stopwatch();
      this.esStep = ItemCrafter.EsStep.CHECK;
      this.emeraldSwordCraftTimer = new Stopwatch();
      this.emeraldSwordBatchCount = 0;
      this.chBuy = ItemCrafter.ChBuy.GOLD_INGOT;
      this.chConvStep = ItemCrafter.ChConvStep.CHECK;
      this.enchantedAppleGoldConversionTimer = new Stopwatch();
      this.enchantedAppleCraftStep = ItemCrafter.ChStep.CHECK;
      this.enchantedAppleCraftTimer = new Stopwatch();
      this.missingRecipeTimer = new Stopwatch();
      this.auctionPagesFlipped = 0;
      this.auctionRefreshTimer = new Stopwatch();
      this.experienceMergeStep = 0;
      this.aimingAtCraftingTable = false;
      this.craftAimStartedMillis = 0L;
      this.craftAimDurationMillis = 0L;
      this.craftingTablePosition = null;
      this.expBuy = ItemCrafter.ExpBuy.DIAMOND;
      this.expConvert = ItemCrafter.ExpConvert.INGOT_TO_NUGGET;
      this.convStep = ItemCrafter.ConvStep.CHECK;
      this.goldNuggetConversionTimer = new Stopwatch();
      this.dbStep = ItemCrafter.DbStep.CHECK;
      this.diamondConversionResultTaken = false;
      this.diamondBlockConversionTimer = new Stopwatch();
      this.goldConversionResultTaken = false;
      this.expStep = ItemCrafter.ExpStep.CHECK;
      this.experienceCraftTimer = new Stopwatch();
      this.experienceCraftProgress = 0;
      this.experienceGoldProgress = 0;
      this.experienceDiamondProgress = 0;
      this.gaBuy = ItemCrafter.GaBuy.GOLD_INGOT;
      this.gaStep = ItemCrafter.GaStep.CHECK;
      this.goldenAppleCraftTimer = new Stopwatch();
      this.afkTurnController = new AfkTurnController();
      this.sgStep = ItemCrafter.SgStep.OPEN;
      this.sellTimer = new Stopwatch();
      this.sellTotalPrice = 0L;
      this.sellStackCount = 64;
      this.sellResultPending = false;
      this.splitRemainingCount = 0;
      this.splitContainerId = -1;
      this.splitSourceSlot = -1;
      this.splitTargetSlot = -1;
      this.splitClickTimer = new Stopwatch();
      this.sellItemMatcher = null;
      this.fireworkCraftPending = false;
      this.balanceKnown = false;
      this.fireworkSellPending = false;
      this.fireworkActionTimer = new Stopwatch();
      this.drinkingInvisibility = false;
      this.invisibilityUseTimer = new Stopwatch();
      this.craftStep = ItemCrafter.CraftStep.CHECK;
      this.fireworkIngredient = null;
      this.fireworkIngredientSlot = -1;
      this.craftingPaper = false;
      this.fireworkCraftTimer = new Stopwatch();
   }

   public int findUnboostedFireworkSlot(Player player) {
      AbstractContainerMenu menu = player.containerMenu;

      for (int slotIndex = menu.slots.size() - 1; slotIndex >= 0; slotIndex--) {
         ItemStack stack = menu.slots.get(slotIndex).getItem();
         if (!stack.isEmpty() && stack.getItem() == Items.FIREWORK_ROCKET && getFireworkPower(stack) != 4) {
            return slotIndex;
         }
      }

      return -1;
   }

   private boolean hasPendingCraftingItems(CraftingMenu menu) {
      if (!this.getCarriedStack().isEmpty()) {
         return true;
      }

      for (int gridSlot = 1; gridSlot <= 9; gridSlot++) {
         if (!menu.getSlot(gridSlot).getItem().isEmpty()) {
            return true;
         }
      }

      return false;
   }

   private void reportMissingRecipe(String recipeDescription) {
      if (this.missingRecipeTimer.hasElapsed(MISSING_RECIPE_LOG_INTERVAL_MILLIS, true)) {
         TraceLog.log("crafter", "нет рецепта в книге: " + recipeDescription + " — сервер его не открыл, руками разложить нечем");
         chat("§c[Крафтер] сервер не открыл рецепт: " + recipeDescription);
      }
   }

   private int findInventoryIngredientSlot(CraftingMenu menu, Item item, int minCount) {
      for (int slotIndex = 0; slotIndex < menu.slots.size(); slotIndex++) {
         Slot slot = menu.slots.get(slotIndex);
         if (slot.container instanceof Inventory) {
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty()
               && stack.getItem() == item
               && stack.getCount() >= minCount) {
               return slotIndex;
            }
         }
      }

      return -1;
   }

   private int countTierWhiteDynamite() {
      int count = 0;

      for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
         if (this.isTierWhiteDynamite(stack)) {
            count += stack.getCount();
         }
      }

      return count;
   }

   private int countInventoryItem(Item item) {
      int count = 0;

      for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
         if (!stack.isEmpty() && stack.getItem() == item) {
            count += stack.getCount();
         }
      }

      return count;
   }

   private int findFirstInventoryIngredientSlot(CraftingMenu menu, Item item) {
      for (int slotIndex = 0; slotIndex < menu.slots.size(); slotIndex++) {
         Slot slot = menu.slots.get(slotIndex);
         if (slot.container instanceof Inventory) {
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty() && stack.getItem() == item) {
               return slotIndex;
            }
         }
      }

      return -1;
   }

   private void refreshAuctionSearch(ChestMenu menu) {
      AutomationTimingConfig timing = getTimingConfig();
      int maxPageFlips = timing.maxPageFlips();
      if (this.auctionPagesFlipped < maxPageFlips && this.hasNextAuctionPage()) {
         if (this.auctionRefreshTimer.hasElapsed(timing.pageFlipDelayMillis(this.auctionRefreshTimer), true)) {
            if (this.flipAuctionPage(menu)) {
               this.auctionPagesFlipped++;
               this.buyTimer.reset();
               return;
            }

            this.auctionPagesFlipped = maxPageFlips;
         }
      } else {
         if (this.auctionRefreshTimer.hasElapsed(timing.refreshDelayMillis(this.auctionRefreshTimer), true)) {
            RandomizedInventoryClicks.clickRandomized(menu.containerId, timing.refreshSlot());
            this.buyTimer.reset();
         }
      }
   }


   private void returnCarriedStack(CraftingMenu menu, ItemStack carriedStack) {
      int emptySlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
      int returnSlot = emptySlot != -1
         ? emptySlot
         : this.findInventoryIngredientSlot(menu, carriedStack.getItem(), 1);
      if (returnSlot != -1) {
         mc.gameMode.handleContainerInput(menu.containerId, returnSlot, 0, ContainerInput.PICKUP, mc.player);
      }
   }

   private boolean tickGoldBlockConversion(CraftingMenu menu) {
      if (!this.goldBlockConversionTimer.hasElapsed(getTimingConfig().craftStepDelayMillis(), false)) {
         return false;
      }

      switch (this.gbStep) {
         case CHECK:
            if (this.goldConversionResultTaken && this.countInventoryItem(Items.GOLD_INGOT) >= 1) {
               this.goldConversionResultTaken = false;
               return true;
            } else {
               int goldBlockCount = this.countAvailableCraftIngredient(menu, Items.GOLD_BLOCK);
               if (goldBlockCount < 1) {
                  if (this.hasPendingCraftingItems(menu)) {
                     this.gbStep = ItemCrafter.GbStep.CLEAR;
                     this.goldBlockConversionTimer.reset();
                     return false;
                  }

                  this.gbStep = ItemCrafter.GbStep.CHECK;
                  this.goldConversionResultTaken = false;
                  return true;
               }

               this.gbStep = ItemCrafter.GbStep.PLACE_RECIPE;
               this.goldBlockConversionTimer.reset();
               return false;
            }
         case PLACE_RECIPE:
            RecipeDisplayId recipe = this.findRecipeWithIngredient(Items.GOLD_INGOT, Items.GOLD_BLOCK);
            if (recipe == null) {
               this.reportMissingRecipe("слитки из золотого блока");
               if (!this.fillIngredientSlots(menu, SINGLE_INPUT_SLOTS, Items.GOLD_BLOCK)) {
                  this.goldBlockConversionTimer.reset();
                  return false;
               }

               this.gbStep = ItemCrafter.GbStep.TAKE_RESULT;
               this.goldBlockConversionTimer.reset();
               return false;
            }

            mc.gameMode.handlePlaceRecipe(menu.containerId, recipe, true);
            this.gbStep = ItemCrafter.GbStep.TAKE_RESULT;
            this.goldBlockConversionTimer.reset();
            return false;
         case TAKE_RESULT:
            ItemStack carriedStack = this.getCarriedStack();
            ItemStack resultStack = menu.getSlot(0).getItem();
            if (!carriedStack.isEmpty()) {
               int emptySlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (emptySlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, emptySlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.goldBlockConversionTimer.reset();
               return false;
            } else {
               if (resultStack.getItem() == Items.GOLD_INGOT) {
                  mc.gameMode.handleContainerInput(menu.containerId, 0, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.goldConversionResultTaken = true;
                  this.goldBlockConversionTimer.reset();
                  return false;
               }

               this.gbStep = ItemCrafter.GbStep.CLEAR;
               this.goldBlockConversionTimer.reset();
               return false;
            }
         case CLEAR:
            ItemStack clearCarriedStack = this.getCarriedStack();
            if (!clearCarriedStack.isEmpty()) {
               int clearEmptySlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (clearEmptySlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, clearEmptySlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.goldBlockConversionTimer.reset();
               return false;
            } else {
               for (int clearGridSlot = 1; clearGridSlot <= 9; clearGridSlot++) {
                  if (!menu.getSlot(clearGridSlot).getItem().isEmpty()) {
                     mc.gameMode.handleContainerInput(menu.containerId, clearGridSlot, 0, ContainerInput.QUICK_MOVE, mc.player);
                     this.goldBlockConversionTimer.reset();
                     return false;
                  }
               }

               this.gbStep = ItemCrafter.GbStep.CHECK;
               this.goldConversionResultTaken = false;
               return true;
            }
         default:
            return false;
      }
   }

   private int getTargetAppleGoldBlockCount() {
      int appleCount = Math.min(this.countInventoryItem(Items.APPLE), 64);
      return appleCount * 8;
   }

   private void consumePendingSignals() {
      ItemCrafter.Signals signals = this.pendingSignals;
      if (signals.storageFull) {
         signals.storageFull = false;
         phase = ItemCrafter.Phase.Perevist;
         this.actionTimer.reset();
      }

      if (signals.itemSold) {
         signals.itemSold = false;
         if (getTimingConfig().humanizationEnabled() && ThreadLocalRandom.current().nextDouble() < getTimingConfig().ignoreSoldChance()) {
            TraceLog.log("crafter", "«У Вас купили» — доделываем начатое");
         } else {
            if (mc.gui.screen() != null) {
               mc.player.closeContainer();
            }

            this.fireworkCraftPending = false;
            this.fireworkSellPending = false;
            this.resetSellWorkflow();
            this.soldNotificationPending = true;
            this.sellTimer.reset();
            phase = ItemCrafter.Phase.Sell;
         }
      }

      if (signals.fireworkMissingFromHand) {
         signals.fireworkMissingFromHand = false;
         this.recoverMissingFireworkHand();
      }

      if (signals.afkRejected) {
         signals.afkRejected = false;
         this.afkTurnController.start();
         this.actionTimer.reset();
      }
   }

   private void buyGoldenAppleIngredients() {
      AutomationTimingConfig timing = getTimingConfig();
      ItemCrafter.BuyPlan buyPlan;
      switch (this.gaBuy) {
         case APPLE:
            String appleSearchText = timing.searchText("apple", "Яблоко");
            int appleTargetCount = timing.targetCount("goldapple_apple", 1);
            int appleCount = this.countInventoryItem(Items.APPLE);
            buyPlan = new ItemCrafter.BuyPlan(
               "apple",
               appleSearchText,
               appleSearchText,
               appleStack -> appleStack.getItem() == Items.APPLE,
               this.getConfiguredUnitPriceLimit("apple", this.appleStackPriceSetting, 64),
               appleCount >= appleTargetCount,
               appleTargetCount - appleCount
            );
            break;
         case GOLD_BLOCK:
            String goldBlockSearchText = timing.searchText("gold_block", "Золотой блок");
            int goldBlockCount = this.countInventoryItem(Items.GOLD_BLOCK);
            buyPlan = new ItemCrafter.BuyPlan(
               "gold_block",
               goldBlockSearchText,
               goldBlockSearchText,
               goldBlockStack -> goldBlockStack.getItem() == Items.GOLD_BLOCK,
               this.getGoldBlockUnitPriceLimit(),
               goldBlockCount >= 1,
               1 - goldBlockCount
            );
            break;
         default:
            String goldIngotSearchText = timing.searchText("gold_ingot", "Золотой слиток");
            int goldIngotTargetCount = timing.targetCount("goldapple_gold_ingot", 8);
            int goldIngotCount = this.countInventoryItem(Items.GOLD_INGOT);
            buyPlan = new ItemCrafter.BuyPlan(
               "gold_ingot",
               goldIngotSearchText,
               goldIngotSearchText,
               goldIngotStack -> goldIngotStack.getItem() == Items.GOLD_INGOT,
               this.getConfiguredUnitPriceLimit("gold_ingot", this.goldStackPriceSetting, 64),
               goldIngotCount >= goldIngotTargetCount,
               goldIngotTargetCount - goldIngotCount
            );
      }

      if (this.tickBuyPlan(buyPlan)) {
         phase = ItemCrafter.Phase.CheckInv;
      }
   }

   private boolean isHoldingUnboostedFirework() {
      ItemStack stack = mc.player.getMainHandItem();
      return !stack.isEmpty() && stack.getItem() == Items.FIREWORK_ROCKET
         ? getFireworkPower(stack) != 4
         : false;
   }

   private boolean hasInventoryStackAtLeast(Predicate<ItemStack> itemMatcher, int minCount) {
      for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
         if (!stack.isEmpty()
            && itemMatcher.test(stack)
            && stack.getCount() >= minCount) {
            return true;
         }
      }

      return false;
   }

   private boolean tickTierWhiteCraft(CraftingMenu menu) {
      if (!this.tierWhiteCraftTimer.hasElapsed(getTimingConfig().craftStepDelayMillis(), false)) {
         return false;
      }

      switch (this.twStep) {
         case CHECK:
            if (this.countOrdinaryDynamite() >= 8 && this.countInventoryItem(Items.REDSTONE_BLOCK) >= 1) {
               this.twStep = ItemCrafter.TwStep.PLACE_DYNAMITE;
               this.tierWhiteCraftTimer.reset();
               return false;
            }

            return true;
         case PLACE_DYNAMITE:
            ItemStack dynamiteCarriedStack = this.getCarriedStack();
            if (!dynamiteCarriedStack.isEmpty()) {
               for (int dynamiteSlot : TIER_WHITE_DYNAMITE_SLOTS) {
                  if (menu.getSlot(dynamiteSlot).getItem().isEmpty()) {
                     mc.gameMode.handleContainerInput(menu.containerId, dynamiteSlot, 1, ContainerInput.PICKUP, mc.player);
                     this.tierWhiteCraftTimer.reset();
                     return false;
                  }
               }

               int dynamiteReturnSlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (dynamiteReturnSlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, dynamiteReturnSlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.twStep = ItemCrafter.TwStep.PLACE_REDSTONE;
               this.tierWhiteCraftTimer.reset();
               return false;
            } else {
               int inventoryDynamiteSlot = this.findOrdinaryDynamiteIngredientSlot(menu);
               if (inventoryDynamiteSlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, inventoryDynamiteSlot, 0, ContainerInput.PICKUP, mc.player);
                  this.tierWhiteCraftTimer.reset();
                  return false;
               }

               boolean dynamiteGridComplete = true;

               for (int dynamiteGridSlot : TIER_WHITE_DYNAMITE_SLOTS) {
                  if (!this.isOrdinaryDynamite(menu.getSlot(dynamiteGridSlot).getItem())) {
                     dynamiteGridComplete = false;
                     break;
                  }
               }

               this.twStep = dynamiteGridComplete ? ItemCrafter.TwStep.PLACE_REDSTONE : ItemCrafter.TwStep.CLEAR;
               this.tierWhiteCraftTimer.reset();
               return false;
            }
         case PLACE_REDSTONE:
            ItemStack redstoneCarriedStack = this.getCarriedStack();
            if (redstoneCarriedStack.isEmpty()) {
               int redstoneInventorySlot = this.findFirstInventoryIngredientSlot(menu, Items.REDSTONE_BLOCK);
               if (redstoneInventorySlot == -1) {
                  this.twStep = ItemCrafter.TwStep.CLEAR;
                  this.tierWhiteCraftTimer.reset();
                  return false;
               }

               mc.gameMode.handleContainerInput(menu.containerId, redstoneInventorySlot, 0, ContainerInput.PICKUP, mc.player);
               this.tierWhiteCraftTimer.reset();
               return false;
            } else {
               if (redstoneCarriedStack.getItem() != Items.REDSTONE_BLOCK) {
                  this.returnCarriedStack(menu, redstoneCarriedStack);
                  this.tierWhiteCraftTimer.reset();
                  return false;
               }

               mc.gameMode.handleContainerInput(menu.containerId, 5, 1, ContainerInput.PICKUP, mc.player);
               int redstoneReturnSlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (redstoneReturnSlot != -1 && !this.getCarriedStack().isEmpty()) {
                  mc.gameMode.handleContainerInput(menu.containerId, redstoneReturnSlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.twStep = ItemCrafter.TwStep.TAKE_RESULT;
               this.tierWhiteCraftTimer.reset();
               return false;
            }
         case TAKE_RESULT:
            ItemStack resultCarriedStack = this.getCarriedStack();
            if (!resultCarriedStack.isEmpty()) {
               int resultReturnSlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (resultReturnSlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, resultReturnSlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.tierWhiteCraftTimer.reset();
               return false;
            } else {
               if (this.isTierWhiteDynamite(menu.getSlot(0).getItem())) {
                  mc.gameMode.handleContainerInput(menu.containerId, 0, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.tierWhiteCraftTimer.reset();
                  return false;
               }

               this.twStep = ItemCrafter.TwStep.CLEAR;
               this.tierWhiteCraftTimer.reset();
               return false;
            }
         case CLEAR:
            for (int clearGridSlot = 1; clearGridSlot <= 9; clearGridSlot++) {
               if (!menu.getSlot(clearGridSlot).getItem().isEmpty()) {
                  mc.gameMode.handleContainerInput(menu.containerId, clearGridSlot, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.tierWhiteCraftTimer.reset();
                  return false;
               }
            }

            if (this.countOrdinaryDynamite() >= 8 && this.countInventoryItem(Items.REDSTONE_BLOCK) >= 1) {
               this.twStep = ItemCrafter.TwStep.CHECK;
               this.tierWhiteCraftTimer.reset();
               return false;
            }

            this.twStep = ItemCrafter.TwStep.CHECK;
            return true;
         default:
            return false;
      }
   }

   public static int getFireworkPower(ItemStack stack) {
      if (!stack.isEmpty() && stack.getItem() == Items.FIREWORK_ROCKET) {
         Fireworks fireworks = stack.get(DataComponents.FIREWORKS);
         return fireworks == null ? 0 : fireworks.flightDuration();
      } else {
         return -1;
      }
   }

   private int parseDigitsOrZero(String text) {
      String digits = text == null ? "" : text.replaceAll("\\D", "");
      if (digits.isEmpty()) {
         return 0;
      }

      try {
         return Integer.parseInt(digits);
      } catch (Exception parseFailure) {
         return 0;
      }
   }

   private boolean tickWoodConversion(CraftingMenu menu) {
      if (!this.woodConversionTimer.hasElapsed(getTimingConfig().craftStepDelayMillis(), false)) {
         return false;
      }

      Item conversionOutputItem = this.esConvert == ItemCrafter.EsConvert.LOGS_TO_PLANKS ? null : Items.STICK;
      switch (this.esConvStep) {
         case CHECK:
            if (this.esConvert == ItemCrafter.EsConvert.LOGS_TO_PLANKS) {
               if (this.countSelectedWoodType(true) >= 2) {
                  return true;
               }

               if (this.countAllLogs() < 1) {
                  return true;
               }
            } else {
               if (this.countInventoryItem(Items.STICK) >= 1) {
                  return true;
               }

               if (this.countSelectedWoodType(true) < 2) {
                  return true;
               }
            }

            this.esConvStep = ItemCrafter.EsConvStep.PLACE_RECIPE;
            this.woodConversionTimer.reset();
            return false;
         case PLACE_RECIPE:
            boolean convertingLogs = this.esConvert == ItemCrafter.EsConvert.LOGS_TO_PLANKS;
            RecipeDisplayId recipe = convertingLogs
               ? this.findPlankRecipe()
               : this.findStickRecipe();
            if (recipe == null) {
               this.reportMissingRecipe(convertingLogs ? "доски из брёвен" : "палки из досок");
               Item inputItem = this.selectMostAbundantWoodType(!convertingLogs);
               if (inputItem == null) {
                  return true;
               }

               if (!this.fillIngredientSlots(menu, convertingLogs ? SINGLE_INPUT_SLOTS : STICK_RECIPE_PLANK_SLOTS, inputItem)) {
                  this.woodConversionTimer.reset();
                  return false;
               }

               this.esConvStep = ItemCrafter.EsConvStep.TAKE_RESULT;
               this.woodConversionTimer.reset();
               return false;
            }

            mc.gameMode.handlePlaceRecipe(menu.containerId, recipe, true);
            this.esConvStep = ItemCrafter.EsConvStep.TAKE_RESULT;
            this.woodConversionTimer.reset();
            return false;
         case TAKE_RESULT:
            ItemStack carriedStack = this.getCarriedStack();
            if (!carriedStack.isEmpty()) {
               int emptyInventorySlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (emptyInventorySlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, emptyInventorySlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.woodConversionTimer.reset();
               return false;
            } else {
               ItemStack resultStack = menu.getSlot(0).getItem();
               boolean resultMatches = this.esConvert == ItemCrafter.EsConvert.LOGS_TO_PLANKS
                  ? this.isPlank(resultStack.getItem())
                  : resultStack.getItem() == Items.STICK;
               if (resultMatches && !resultStack.isEmpty()) {
                  mc.gameMode.handleContainerInput(menu.containerId, 0, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.woodConversionTimer.reset();
                  return false;
               }

               this.esConvStep = ItemCrafter.EsConvStep.CLEAR;
               this.woodConversionTimer.reset();
               return false;
            }
         case CLEAR:
            for (int clearGridSlot = 1; clearGridSlot <= 9; clearGridSlot++) {
               if (!menu.getSlot(clearGridSlot).getItem().isEmpty()) {
                  mc.gameMode.handleContainerInput(menu.containerId, clearGridSlot, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.woodConversionTimer.reset();
                  return false;
               }
            }

            boolean conversionComplete = this.esConvert == ItemCrafter.EsConvert.LOGS_TO_PLANKS
               ? this.countSelectedWoodType(true) >= 2 || this.countAllLogs() < 1
               : this.countInventoryItem(Items.STICK) >= 1 || this.countSelectedWoodType(true) < 2;
            this.esConvStep = ItemCrafter.EsConvStep.CHECK;
            if (conversionComplete) {
               return true;
            } else {
               this.woodConversionTimer.reset();
               return false;
            }
         default:
            return false;
      }
   }

   private void reportCraftCostEstimate() {
      double ingotUnitCost;
      if (this.goldPurchaseModeSetting.is("Blocks")) {
         double goldBlockUnitCost = this.parseDigitsOrZero(this.goldStackPriceSetting.get()) / COST_GOLD_STACK_SIZE;
         ingotUnitCost = goldBlockUnitCost / COST_INGOTS_PER_BLOCK;
      } else {
         ingotUnitCost = this.parseDigitsOrZero(this.goldStackPriceSetting.get()) / COST_INGOT_STACK_SIZE;
      }

      double diamondUnitCost = this.parseDigitsOrZero(this.diamondStackPriceSetting.get()) / COST_DIAMOND_STACK_SIZE;
      double appleUnitCost = this.parseDigitsOrZero(this.appleStackPriceSetting.get()) / COST_APPLE_STACK_SIZE;
      double recipeCost = UNKNOWN_RECIPE_COST;
      int defaultOutputCount = 1;
      String itemLabel = "";
      String recipeDescription = "";
      byte recipeOutputCount;
      if (this.isCraftItemSelected("Опыт")) {
         recipeCost = EXPERIENCE_GOLD_COST_PER_OUTPUT * ingotUnitCost + diamondUnitCost;
         recipeOutputCount = 5;
         itemLabel = "опыт";
         recipeDescription = "4 куска + 1 алмаз = 5 опыта";
      } else if (this.isCraftItemSelected("Золотое яблоко")) {
         recipeCost = GOLDEN_APPLE_INGOT_COUNT * ingotUnitCost + appleUnitCost;
         recipeOutputCount = 1;
         itemLabel = "золотое яблоко";
         recipeDescription = "8 слитков + 1 яблоко = 1 шт";
      } else {
         if (!this.isCraftItemSelected("Чарка")) {
            return;
         }

         recipeCost = ENCHANTED_APPLE_INGOT_COUNT * ingotUnitCost + appleUnitCost;
         recipeOutputCount = 1;
         itemLabel = "чарку";
         recipeDescription = "8 блоков + 1 яблоко = 1 шт";
      }

      if (recipeCost <= 0.0) {
         chat("§cЗаполните цены золота/алмазов/яблок для расчёта себестоимости");
      } else {
         double defaultMarkupMultiplier = DEFAULT_COST_MARKUP_MULTIPLIER;
         double unitCost = recipeCost / recipeOutputCount;
         long roundedUnitCost = Math.round(unitCost);
         long markedUpPrice = (long)Math.ceil(unitCost * COST_MARKUP_MULTIPLIER);
         long roundedSellPrice = (markedUpPrice + COST_ROUNDING_OFFSET) / COST_ROUNDING_DIVISOR * COST_ROUNDING_MULTIPLIER;
         long unitProfit = roundedSellPrice - roundedUnitCost;
         double profitPercent = (double)unitProfit / roundedUnitCost * PROFIT_PERCENT_SCALE;
         chat("§e[ItemCrafter] §fРасчёт для: §a" + itemLabel);
         chat(
            "§f1 слиток = §c"
               + Math.round(ingotUnitCost)
               + " §f| себестоимость 1 шт: §c"
               + roundedUnitCost
               + " §f| продавать от: §a"
               + roundedSellPrice
               + " §7(+"
               + String.format("%.1f", profitPercent)
               + "%)"
         );
      }
   }

   private boolean isInvisibilityPotion(ItemStack stack) {
      if (!stack.isEmpty() && stack.getItem() == Items.POTION) {
         PotionContents potionContents = stack.get(DataComponents.POTION_CONTENTS);
         if (potionContents == null) {
            return false;
         }

         for (MobEffectInstance effect : potionContents.getAllEffects()) {
            if (effect.getEffect().value() == MobEffects.INVISIBILITY.value()) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private String getConfiguredCraftItem() {
      return craftItemKey(this.craftItemSetting.get());
   }


   private boolean tickBuyPlan(ItemCrafter.BuyPlan buyPlan) {
      AutomationTimingConfig timing = getTimingConfig();
      this.confirmSuspiciousPrice(timing);
      if (buyPlan.complete) {
         this.emptyBalanceAttempts = 0;
         this.emptyBalanceAttemptLimit = 0;
         this.emptyBalanceCooldownUntilMillis = 0L;
         if (mc.gui.screen() != null && this.actionTimer.hasElapsed(timing.closeWrongScreenDelayMillis(), false)) {
            mc.player.closeContainer();
         }

         return true;
      } else {
         Screen screen = mc.gui.screen();
         String screenTitle = screen != null ? screen.getTitle().getString() : "";
         if (!(screen instanceof ContainerScreen)) {
            if (this.actionTimer.hasElapsed(timing.searchOpenDelayMillis(this.actionTimer), true)) {
               this.buyTimer.reset();
               this.auctionPagesFlipped = 0;
               this.auctionContainerId = -1;
               this.sendSessionChatOrCommand("/ah search " + this.chooseHumanizedSearchText(buyPlan.searchKey, buyPlan.searchText));
            }

            return false;
         } else if (screenTitle.contains("Подтверждение покупки")) {
            if (this.actionTimer.hasElapsed(timing.buyConfirmDelayMillis(this.actionTimer), true)) {
               mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, 0, 0, ContainerInput.QUICK_MOVE, mc.player);
            }

            return false;
         } else {
            if (screenTitle.contains("Подозрительная цена")) {
               return false;
            }

            if (!screenTitle.contains(buyPlan.expectedTitle)) {
               if (this.actionTimer.hasElapsed(timing.closeWrongScreenDelayMillis(), false)) {
                  mc.player.closeContainer();
               }

               return false;
            } else if (mc.player.containerMenu instanceof ChestMenu menu) {
               if (menu.containerId != this.auctionContainerId) {
                  this.auctionContainerId = menu.containerId;
                  this.auctionPageTimer.reset();
               }

               if (buyPlan.maxUnitPrice <= 0.0) {
                  this.refreshAuctionSearch(menu);
                  return false;
               }

               AuctionLotSelector.Lot lot = AuctionLotSelector.selectLot(
                  menu,
                  buyPlan.itemMatcher,
                  buyPlan.remainingCount,
                  buyPlan.maxUnitPrice,
                  this.balanceKnown ? currentBalance : UNKNOWN_AVAILABLE_BALANCE,
                  timing.preferSmallStacks(),
                  timing
               );
               if (lot == null) {
                  this.refreshAuctionSearch(menu);
                  return false;
               }

               if (!this.auctionPageTimer.hasElapsed(timing.pageToClickDelayMillis(this.auctionPageTimer, AuctionLotSelector.countAuctionItems(menu)), false)) {
                  return false;
               }

               if (this.balanceKnown && lot.totalPrice > currentBalance) {
                  if (this.emptyBalanceCooldownUntilMillis > monotonicMillis()) {
                     return false;
                  }

                  if (!this.buyTimer.hasElapsed(timing.zeroMoneyRetryDelayMillis(this.buyTimer), true)) {
                     return false;
                  }

                  if (this.emptyBalanceAttemptLimit <= 0) {
                     this.emptyBalanceAttemptLimit = Math.max(1, timing.emptyBalanceMaxAttempts());
                  }

                  if (timing.humanizationEnabled() && ++this.emptyBalanceAttempts >= this.emptyBalanceAttemptLimit) {
                     long cooldownMillis = timing.emptyBalanceCooldownMillis();
                     this.emptyBalanceAttempts = 0;
                     this.emptyBalanceAttemptLimit = 0;
                     this.emptyBalanceCooldownUntilMillis = monotonicMillis() + cooldownMillis;
                     TraceLog.log("crafter", "не хватает денег на «" + buyPlan.searchText + "» — пауза " + cooldownMillis / MILLIS_PER_COOLDOWN_SECOND + " сек");
                     return false;
                  } else {
                     RandomizedInventoryClicks.clickRandomized(menu.containerId, timing.refreshSlot());
                     return false;
                  }
               } else {
                  this.emptyBalanceAttempts = 0;
                  this.emptyBalanceAttemptLimit = 0;
                  this.emptyBalanceCooldownUntilMillis = 0L;
                  if (this.isThoughtPauseActive()) {
                     return false;
                  }

                  if (this.buyTimer.hasElapsed(timing.betweenBuysDelayMillis(this.buyTimer), true)) {
                     mc.gameMode
                        .handleContainerInput(menu.containerId, lot.slot, 0, ContainerInput.QUICK_MOVE, mc.player);
                     this.auctionPagesFlipped = 0;
                     this.recordHumanizedAction();
                  }

                  return false;
               }
            } else {
               return false;
            }
         }
      }
   }

   private void buyEmeraldsFromShop() {
      if (this.countInventoryItem(Items.EMERALD) >= 2) {
         if (mc.gui.screen() != null && this.actionTimer.hasElapsed(getTimingConfig().closeWrongScreenDelayMillis(), false)) {
            mc.player.closeContainer();
         }

         this.esShopStep = ItemCrafter.EsShopStep.OPEN;
         phase = ItemCrafter.Phase.CheckInv;
      } else {
         Screen screen = mc.gui.screen();
         String screenTitle = screen != null ? screen.getTitle().getString() : "";
         if (!(screen instanceof AbstractContainerScreen)) {
            if (this.actionTimer.hasElapsed(SHOP_OPEN_DELAY_MILLIS, true)) {
               this.sendSessionChatOrCommand("/shop");
               this.esShopStep = ItemCrafter.EsShopStep.SELECT_SHOP;
            }
         } else if (screenTitle.contains("Выберите магазин")) {
            if (this.actionTimer.hasElapsed(SHOP_SELECTION_DELAY_MILLIS, true)) {
               ItemStack shopSelectorStack = mc.player.containerMenu.getSlot(21).getItem();
               if (!shopSelectorStack.isEmpty() && shopSelectorStack.getItem() == Items.GOLD_INGOT) {
                  mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, 21, 0, ContainerInput.PICKUP, mc.player);
                  this.esShopStep = ItemCrafter.EsShopStep.BUY_EMERALD;
               }
            }
         } else {
            boolean serverPackAccepted = AuctionPrice.serverResourcePackAccepted();
            if (screenTitle.contains(serverPackAccepted ? "0C1H2z2I" : "Магазин")) {
               if (this.actionTimer.hasElapsed(SHOP_BUY_DELAY_MILLIS, true)) {
                  ItemStack emeraldShopStack = mc.player.containerMenu.getSlot(serverPackAccepted ? 14 : 23).getItem();
                  if (!emeraldShopStack.isEmpty()
                     && emeraldShopStack.getItem() == (serverPackAccepted ? Items.PAPER : Items.EMERALD)) {
                     mc.gameMode
                        .handleContainerInput(
                           mc.player.containerMenu.containerId, serverPackAccepted ? 14 : 23, 1, ContainerInput.QUICK_MOVE, mc.player
                        );
                  }
               }
            }
         }
      }
   }

   private boolean fillIngredientSlots(CraftingMenu menu, int[] inputSlots, Item item, int maxPerSlot) {
      ItemStack carriedStack = this.getCarriedStack();
      boolean carryingIngredient = !carriedStack.isEmpty() && carriedStack.getItem() == item;
      int minCountSlot = -1;
      int minSlotCount = INITIAL_MIN_GRID_COUNT;

      for (int inputSlot : inputSlots) {
         ItemStack gridStack = menu.getSlot(inputSlot).getItem();
         if (!gridStack.isEmpty() && gridStack.getItem() != item) {
            return true;
         }

         if (gridStack.getCount() < minSlotCount) {
            minSlotCount = gridStack.getCount();
            minCountSlot = inputSlot;
         }
      }

      int targetPerSlot = Math.min(item.getDefaultInstance().getMaxStackSize(), maxPerSlot);
      targetPerSlot = Math.max(
         1, Math.min(targetPerSlot, this.countAvailableCraftIngredient(menu, item) / inputSlots.length)
      );
      if (minSlotCount >= targetPerSlot) {
         if (carryingIngredient) {
            this.returnCarriedStack(menu, carriedStack);
            return false;
         } else {
            return true;
         }
      } else if (!carryingIngredient) {
         if (!carriedStack.isEmpty()) {
            this.returnCarriedStack(menu, carriedStack);
            return false;
         }

         int inventorySlot = this.findLargestInventoryIngredientSlot(menu, item);
         if (inventorySlot == -1) {
            return true;
         }

         mc.gameMode.handleContainerInput(menu.containerId, inventorySlot, 0, ContainerInput.PICKUP, mc.player);
         return false;
      } else if (inputSlots.length == 1) {
         mc.gameMode.handleContainerInput(menu.containerId, minCountSlot, 0, ContainerInput.PICKUP, mc.player);
         return false;
      } else if (carriedStack.getCount() < inputSlots.length) {
         mc.gameMode.handleContainerInput(menu.containerId, minCountSlot, 1, ContainerInput.PICKUP, mc.player);
         return false;
      } else {
         this.distributeCarriedStack(menu, inputSlots);
         return false;
      }
   }

   private void resetSellWorkflow() {
      this.sgStep = ItemCrafter.SgStep.OPEN;
      this.sellTotalPrice = 0L;
      this.sellStackCount = 64;
      this.sellResultPending = false;
      this.soldNotificationPending = false;
      this.sellTimer.reset();
      if (this.splitRemainingCount > 0) {
         this.returnSplitCarriedStack();
      }

      this.splitRemainingCount = 0;
      this.splitContainerId = -1;
      this.splitSourceSlot = -1;
      this.splitTargetSlot = -1;
   }

   private boolean tickGoldenAppleCraft(CraftingMenu menu) {
      if (!this.goldenAppleCraftTimer.hasElapsed(getTimingConfig().craftStepDelayMillis(), false)) {
         return false;
      }

      switch (this.gaStep) {
         case CHECK:
            if (this.countInventoryItem(Items.GOLD_INGOT) >= 8 && this.countInventoryItem(Items.APPLE) >= 1) {
               this.gaStep = ItemCrafter.GaStep.PLACE_RECIPE;
               this.goldenAppleCraftTimer.reset();
               return false;
            }

            return true;
         case PLACE_RECIPE:
            RecipeDisplayId recipe = this.findRecipeForOutput(Items.GOLDEN_APPLE);
            if (recipe == null) {
               this.reportMissingRecipe("золотое яблоко");
               if (this.fillIngredientSlots(menu, APPLE_SURROUND_INPUT_SLOTS, Items.GOLD_INGOT) && this.fillIngredientSlots(menu, CENTER_INPUT_SLOTS, Items.APPLE)) {
                  this.gaStep = ItemCrafter.GaStep.TAKE_RESULT;
                  this.goldenAppleCraftTimer.reset();
                  return false;
               }

               this.goldenAppleCraftTimer.reset();
               return false;
            }

            mc.gameMode.handlePlaceRecipe(menu.containerId, recipe, true);
            this.gaStep = ItemCrafter.GaStep.TAKE_RESULT;
            this.goldenAppleCraftTimer.reset();
            return false;
         case TAKE_RESULT:
            ItemStack carriedStack = this.getCarriedStack();
            if (!carriedStack.isEmpty()) {
               int emptyInventorySlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (emptyInventorySlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, emptyInventorySlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.goldenAppleCraftTimer.reset();
               return false;
            } else {
               if (menu.getSlot(0).getItem().getItem() == Items.GOLDEN_APPLE) {
                  mc.gameMode.handleContainerInput(menu.containerId, 0, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.goldenAppleCraftTimer.reset();
                  return false;
               }

               this.gaStep = ItemCrafter.GaStep.CLEAR;
               this.goldenAppleCraftTimer.reset();
               return false;
            }
         case CLEAR:
            for (int clearGridSlot = 1; clearGridSlot <= 9; clearGridSlot++) {
               if (!menu.getSlot(clearGridSlot).getItem().isEmpty()) {
                  mc.gameMode.handleContainerInput(menu.containerId, clearGridSlot, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.goldenAppleCraftTimer.reset();
                  return false;
               }
            }

            if (this.countInventoryItem(Items.GOLD_INGOT) >= 8 && this.countInventoryItem(Items.APPLE) >= 1) {
               this.gaStep = ItemCrafter.GaStep.CHECK;
               this.goldenAppleCraftTimer.reset();
               return false;
            }

            this.gaStep = ItemCrafter.GaStep.CHECK;
            return true;
         default:
            return false;
      }
   }

   private int findLargestInventoryIngredientSlot(CraftingMenu menu, Item item) {
      int bestSlot = -1;
      int bestCount = 0;

      for (int slotIndex = 0; slotIndex < menu.slots.size(); slotIndex++) {
         Slot slot = menu.slots.get(slotIndex);
         if (slot.container instanceof Inventory) {
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty()
               && stack.getItem() == item
               && stack.getCount() > bestCount) {
               bestCount = stack.getCount();
               bestSlot = slotIndex;
            }
         }
      }

      return bestSlot;
   }

   private boolean hasSugarCaneStackForPaper() {
      for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
         if (!stack.isEmpty() && stack.getItem() == Items.SUGAR_CANE && stack.getCount() >= 3) {
            return true;
         }
      }

      return false;
   }

   private void buySwordWood() {
      String searchText = getTimingConfig().searchText("wood", "Дерево");
      boolean ingredientsAvailable = this.countAllLogs() >= 1 || this.countSelectedWoodType(true) >= 2 || this.countInventoryItem(Items.STICK) >= 1;
      ItemCrafter.BuyPlan buyPlan = new ItemCrafter.BuyPlan(
         "wood",
         searchText,
         searchText,
         woodStack -> this.isLogOrWood(woodStack.getItem()),
         this.getConfiguredUnitPriceLimit("wood", this.woodStackPriceSetting, 64),
         ingredientsAvailable,
         1
      );
      if (this.tickBuyPlan(buyPlan)) {
         phase = ItemCrafter.Phase.CheckInv;
      }
   }

   private boolean isCraftItemSelected(String craftItem) {
      return craftItem.equals(this.getConfiguredCraftItem());
   }

   private boolean placeSellStack(Predicate<ItemStack> itemMatcher, int sellCount) {
      this.splitRemainingCount = 0;
      if (!(mc.player.containerMenu instanceof ChestMenu menu)) {
         return false;
      } else {
         if (!mc.player.containerMenu.getCarried().isEmpty()) {
            return false;
         }

         Inventory inventory = mc.player.getInventory();
         int containerId = menu.containerId;
         int chestEmptySlot = this.findEmptyChestSlot();
         if (chestEmptySlot == -1) {
            return false;
         }

         int inventoryEmptySlots = 0;

         for (int inventorySlot = 0; inventorySlot < 36; inventorySlot++) {
            if (inventory.getItem(inventorySlot).isEmpty()) {
               inventoryEmptySlots++;
            }
         }

         int sourceInventoryIndex = -1;

         for (int sourceIndex = 0; sourceIndex < 36; sourceIndex++) {
            ItemStack sourceStack = inventory.getItem(sourceIndex);
            if (!sourceStack.isEmpty()
               && itemMatcher.test(sourceStack)
               && sourceStack.getCount() >= sellCount) {
               sourceInventoryIndex = sourceIndex;
               break;
            }
         }

         if (sourceInventoryIndex == -1) {
            return false;
         }

         int sourceCount = inventory.getItem(sourceInventoryIndex).getCount();
         int countToPlace = sellCount;
         int sourceMenuSlot = this.toChestInventorySlot(menu, sourceInventoryIndex);
         if (sourceMenuSlot == -1) {
            return false;
         }

         if (countToPlace >= sourceCount) {
            mc.gameMode.handleContainerInput(containerId, sourceMenuSlot, 0, ContainerInput.PICKUP, mc.player);
            mc.gameMode.handleContainerInput(containerId, chestEmptySlot, 0, ContainerInput.PICKUP, mc.player);
            if (!mc.player.containerMenu.getCarried().isEmpty()) {
               mc.gameMode.handleContainerInput(containerId, sourceMenuSlot, 0, ContainerInput.PICKUP, mc.player);
            }

            return false;
         } else {
            if (inventoryEmptySlots < 1) {
               return false;
            }

            mc.gameMode.handleContainerInput(containerId, sourceMenuSlot, 0, ContainerInput.PICKUP, mc.player);
            if (mc.player.containerMenu.getCarried().isEmpty()) {
               return false;
            }

            if (getTimingConfig().humanizationEnabled()) {
               this.splitRemainingCount = countToPlace;
               this.splitContainerId = containerId;
               this.splitSourceSlot = sourceMenuSlot;
               this.splitTargetSlot = chestEmptySlot;
               return true;
            }

            for (int splitIndex = 0; splitIndex < countToPlace; splitIndex++) {
               mc.gameMode.handleContainerInput(containerId, chestEmptySlot, 1, ContainerInput.PICKUP, mc.player);
            }

            mc.gameMode.handleContainerInput(containerId, sourceMenuSlot, 0, ContainerInput.PICKUP, mc.player);
            return false;
         }
      }
   }

   private RecipeDisplayId findStickRecipe() {
      for (ItemStack plankStack : mc.player.getInventory().getNonEquipmentItems()) {
         if (!plankStack.isEmpty() && this.isPlank(plankStack.getItem())) {
            RecipeDisplayId recipe = this.findRecipeWithIngredient(Items.STICK, plankStack.getItem());
            if (recipe != null) {
               return recipe;
            }
         }
      }

      return null;
   }

   private int getLargestMatchingStackCount(Predicate<ItemStack> itemMatcher) {
      int maxCount = 0;

      for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
         if (!stack.isEmpty() && itemMatcher.test(stack)) {
            maxCount = Math.max(maxCount, stack.getCount());
         }
      }

      return maxCount;
   }

   public boolean hasTargetGunpowderCount(Player player) {
      return this.hasConfiguredTargetCount(player, Items.GUNPOWDER, "firework_gunpowder");
   }

   private RecipeDisplayId findPlankRecipe() {
      Item[][] woodPairs = new Item[][]{
         {Items.OAK_LOG, Items.OAK_PLANKS},
         {Items.OAK_WOOD, Items.OAK_PLANKS},
         {Items.SPRUCE_LOG, Items.SPRUCE_PLANKS},
         {Items.SPRUCE_WOOD, Items.SPRUCE_PLANKS},
         {Items.BIRCH_LOG, Items.BIRCH_PLANKS},
         {Items.BIRCH_WOOD, Items.BIRCH_PLANKS},
         {Items.JUNGLE_LOG, Items.JUNGLE_PLANKS},
         {Items.JUNGLE_WOOD, Items.JUNGLE_PLANKS},
         {Items.ACACIA_LOG, Items.ACACIA_PLANKS},
         {Items.ACACIA_WOOD, Items.ACACIA_PLANKS},
         {Items.DARK_OAK_LOG, Items.DARK_OAK_PLANKS},
         {Items.DARK_OAK_WOOD, Items.DARK_OAK_PLANKS},
         {Items.MANGROVE_LOG, Items.MANGROVE_PLANKS},
         {Items.MANGROVE_WOOD, Items.MANGROVE_PLANKS},
         {Items.CHERRY_LOG, Items.CHERRY_PLANKS},
         {Items.CHERRY_WOOD, Items.CHERRY_PLANKS}
      };

      for (Item[] woodPair : woodPairs) {
         Item logItem = woodPair[0];
         Item plankItem = woodPair[1];
         if (this.countInventoryItem(logItem) >= 1) {
            RecipeDisplayId recipe = this.findRecipeForOutput(plankItem);
            if (recipe != null) {
               return recipe;
            }
         }
      }

      return null;
   }

   private void buyTierWhiteIngredients() {
      AutomationTimingConfig timing = getTimingConfig();
      ItemCrafter.BuyPlan buyPlan;
      if (this.twBuy == ItemCrafter.TwBuy.REDSTONE) {
         String redstoneSearchText = timing.searchText("redstone", "Редстоуновая пыль");
         int redstoneTargetCount = timing.targetCount("tierwhite_redstone", 9);
         int redstoneCount = this.countInventoryItem(Items.REDSTONE);
         boolean redstoneAvailable = this.countInventoryItem(Items.REDSTONE_BLOCK) >= 1 || redstoneCount >= redstoneTargetCount;
         buyPlan = new ItemCrafter.BuyPlan(
            "redstone",
            redstoneSearchText,
            redstoneSearchText,
            redstoneStack -> redstoneStack.getItem() == Items.REDSTONE,
            this.getConfiguredUnitPriceLimit("redstone", this.redstoneStackPriceSetting, 64),
            redstoneAvailable,
            redstoneTargetCount - redstoneCount
         );
      } else {
         String dynamiteSearchText = timing.searchText("dynamite", "Тнт обычный");
         int dynamiteTargetCount = timing.targetCount("tierwhite_dynamite", 8);
         int dynamiteCount = this.countOrdinaryDynamite();
         buyPlan = new ItemCrafter.BuyPlan(
            "dynamite",
            dynamiteSearchText,
            dynamiteSearchText,
            this::isOrdinaryDynamite,
            this.getConfiguredUnitPriceLimit("dynamite", this.dynamiteUnitPriceSetting, 1),
            dynamiteCount >= dynamiteTargetCount,
            dynamiteTargetCount - dynamiteCount
         );
      }

      if (this.tickBuyPlan(buyPlan)) {
         phase = ItemCrafter.Phase.CheckInv;
      }
   }

   private int getEmeraldSwordBatchCapacity(CraftingMenu menu) {
      int emeraldCraftCount = this.countAvailableCraftIngredient(menu, Items.EMERALD) / 2;
      int stickCount = this.countAvailableCraftIngredient(menu, Items.STICK);
      int inventoryCapacity = this.countEmptyInventoryMenuSlots((AbstractContainerMenu)menu) - 3;
      return Math.min(Math.min(emeraldCraftCount, stickCount), Math.min(inventoryCapacity, 16 - this.emeraldSwordBatchCount));
   }

   private void buyEnchantedAppleIngredients() {
      AutomationTimingConfig timing = getTimingConfig();
      ItemCrafter.BuyPlan buyPlan;
      switch (this.chBuy) {
         case APPLE:
            String appleSearchText = timing.searchText("apple", "Яблоко");
            int appleTargetCount = timing.targetCount("charka_apple", 1);
            int appleCount = this.countInventoryItem(Items.APPLE);
            buyPlan = new ItemCrafter.BuyPlan(
               "apple",
               appleSearchText,
               appleSearchText,
               appleStack -> appleStack.getItem() == Items.APPLE,
               this.getConfiguredUnitPriceLimit("apple", this.appleStackPriceSetting, 64),
               appleCount >= appleTargetCount,
               appleTargetCount - appleCount
            );
            break;
         case GOLD_BLOCK:
            String goldBlockSearchText = timing.searchText("gold_block", "Золотой блок");
            int goldBlockTargetCount = 8;
            int goldBlockCount = this.countInventoryItem(Items.GOLD_BLOCK);
            buyPlan = new ItemCrafter.BuyPlan(
               "gold_block",
               goldBlockSearchText,
               goldBlockSearchText,
               goldBlockStack -> goldBlockStack.getItem() == Items.GOLD_BLOCK,
               this.getGoldBlockUnitPriceLimit(),
               goldBlockCount >= goldBlockTargetCount,
               goldBlockTargetCount - goldBlockCount
            );
            break;
         default:
            String goldIngotSearchText = timing.searchText("gold_ingot", "Золотой слиток");
            int goldIngotTargetCount = timing.targetCount("charka_gold_ingot", 72);
            int goldIngotCount = this.countInventoryItem(Items.GOLD_INGOT);
            buyPlan = new ItemCrafter.BuyPlan(
               "gold_ingot",
               goldIngotSearchText,
               goldIngotSearchText,
               goldIngotStack -> goldIngotStack.getItem() == Items.GOLD_INGOT,
               this.getConfiguredUnitPriceLimit("gold_ingot", this.goldStackPriceSetting, 64),
               goldIngotCount >= goldIngotTargetCount,
               goldIngotTargetCount - goldIngotCount
            );
      }

      if (this.tickBuyPlan(buyPlan)) {
         phase = ItemCrafter.Phase.CheckInv;
      }
   }

   private boolean tickGoldNuggetConversion(CraftingMenu menu) {
      if (!this.goldNuggetConversionTimer.hasElapsed(getTimingConfig().craftStepDelayMillis(), false)) {
         return false;
      }

      switch (this.convStep) {
         case CHECK:
            if (this.countInventoryItem(Items.DIAMOND) < 1) {
               return true;
            } else {
               int targetNuggetCount = this.getTargetExperienceNuggetCount();
               int nuggetCount = this.countInventoryItem(Items.GOLD_NUGGET);
               if (nuggetCount >= targetNuggetCount) {
                  return true;
               } else {
                  if (this.countInventoryItem(Items.GOLD_INGOT) < 1) {
                     return true;
                  }

                  this.convStep = ItemCrafter.ConvStep.PLACE_RECIPE;
                  this.goldNuggetConversionTimer.reset();
                  return false;
               }
            }
         case PLACE_RECIPE:
            RecipeDisplayId recipe = this.findRecipeWithIngredient(Items.GOLD_NUGGET, Items.GOLD_INGOT);
            if (recipe != null) {
               mc.gameMode.handlePlaceRecipe(menu.containerId, recipe, true);
               this.convStep = ItemCrafter.ConvStep.TAKE_RESULT;
               this.goldNuggetConversionTimer.reset();
               return false;
            }

            this.convStep = ItemCrafter.ConvStep.HAND_TAKE;
            this.goldNuggetConversionTimer.reset();
            return false;
         case HAND_TAKE:
            int ingotInventorySlot = this.findLargestInventoryIngredientSlot(menu, Items.GOLD_INGOT);
            if (ingotInventorySlot == -1) {
               return true;
            }

            mc.gameMode.handleContainerInput(menu.containerId, ingotInventorySlot, 0, ContainerInput.PICKUP, mc.player);
            this.convStep = ItemCrafter.ConvStep.HAND_PUT;
            this.goldNuggetConversionTimer.reset();
            return false;
         case HAND_PUT:
            mc.gameMode.handleContainerInput(menu.containerId, 1, 0, ContainerInput.PICKUP, mc.player);
            this.convStep = ItemCrafter.ConvStep.TAKE_RESULT;
            this.goldNuggetConversionTimer.reset();
            return false;
         case TAKE_RESULT:
            ItemStack carriedStack = this.getCarriedStack();
            if (!carriedStack.isEmpty()) {
               int emptyInventorySlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (emptyInventorySlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, emptyInventorySlot, 0, ContainerInput.PICKUP, mc.player);
               } else {
                  int existingIngredientSlot = this.findInventoryIngredientSlot(menu, carriedStack.getItem(), 1);
                  if (existingIngredientSlot != -1) {
                     mc.gameMode.handleContainerInput(menu.containerId, existingIngredientSlot, 0, ContainerInput.PICKUP, mc.player);
                  }
               }

               this.goldNuggetConversionTimer.reset();
               return false;
            } else {
               if (menu.getSlot(0).getItem().getItem() == Items.GOLD_NUGGET) {
                  mc.gameMode.handleContainerInput(menu.containerId, 0, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.goldNuggetConversionTimer.reset();
                  return false;
               }

               this.convStep = ItemCrafter.ConvStep.CLEAR;
               this.goldNuggetConversionTimer.reset();
               return false;
            }
         case CLEAR:
            for (int clearGridSlot = 1; clearGridSlot <= 9; clearGridSlot++) {
               if (!menu.getSlot(clearGridSlot).getItem().isEmpty()) {
                  mc.gameMode.handleContainerInput(menu.containerId, clearGridSlot, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.goldNuggetConversionTimer.reset();
                  return false;
               }
            }

            if (this.countInventoryItem(Items.GOLD_NUGGET) >= this.getTargetExperienceNuggetCount()) {
               this.convStep = ItemCrafter.ConvStep.CHECK;
               return true;
            } else {
               if (this.countInventoryItem(Items.GOLD_INGOT) >= 1) {
                  this.convStep = ItemCrafter.ConvStep.CHECK;
                  this.goldNuggetConversionTimer.reset();
                  return false;
               }

               this.convStep = ItemCrafter.ConvStep.CHECK;
               return true;
            }
         default:
            return false;
      }
   }

   private static AutomationTimingConfig getTimingConfig() {
      return AutomationTimingConfig.getInstance();
   }

   private int countEmptyChestSlots() {
      if (mc.player.containerMenu instanceof ChestMenu menu) {
         int chestSlotCount = menu.slots.size() - 36;
         if (chestSlotCount < 0) {
            chestSlotCount = 0;
         }

         int emptySlotCount = 0;

         for (int slotIndex = 0; slotIndex < chestSlotCount; slotIndex++) {
            if (menu.getSlot(slotIndex).getItem().isEmpty()) {
               emptySlotCount++;
            }
         }

         return emptySlotCount;
      } else {
         return 0;
      }
   }

   private int countSelectedWoodType(boolean planks) {
      Item item = this.selectMostAbundantWoodType(planks);
      return item == null ? 0 : this.countInventoryItem(item);
   }


   private int countAvailableCraftIngredient(CraftingMenu menu, Item item) {
      return this.countInventoryItem(item) + this.countCarriedItem(item) + this.countCraftingGridItem(menu, item);
   }

   private boolean tickExperienceCraft(CraftingMenu menu) {
      if (!this.experienceCraftTimer.hasElapsed(getTimingConfig().craftStepDelayMillis(), false)) {
         return false;
      }

      switch (this.expStep) {
         case CHECK:
            if (this.countInventoryItem(Items.GOLD_NUGGET) >= 4 && this.countInventoryItem(Items.DIAMOND) >= 1) {
               this.expStep = ItemCrafter.ExpStep.PLACE_RECIPE;
               this.experienceCraftTimer.reset();
               return false;
            }

            return true;
         case PLACE_RECIPE:
            RecipeDisplayId recipe = this.findExperienceRecipe();
            if (recipe == null) {
               this.reportMissingRecipe("пузырёк опыта");
               if (this.fillIngredientSlots(menu, EXPERIENCE_NUGGET_SLOTS, Items.GOLD_NUGGET) && this.fillIngredientSlots(menu, CENTER_INPUT_SLOTS, Items.DIAMOND)) {
                  this.expStep = ItemCrafter.ExpStep.TAKE_RESULT;
                  this.experienceCraftTimer.reset();
                  return false;
               }

               this.experienceCraftTimer.reset();
               return false;
            }

            mc.gameMode.handlePlaceRecipe(menu.containerId, recipe, true);
            this.expStep = ItemCrafter.ExpStep.TAKE_RESULT;
            this.experienceCraftTimer.reset();
            return false;
         case TAKE_RESULT:
            ItemStack carriedStack = this.getCarriedStack();
            if (!carriedStack.isEmpty()) {
               int emptyInventorySlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (emptyInventorySlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, emptyInventorySlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.experienceCraftTimer.reset();
               return false;
            } else {
               if (menu.getSlot(0).getItem().getItem() == Items.EXPERIENCE_BOTTLE) {
                  mc.gameMode.handleContainerInput(menu.containerId, 0, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.experienceCraftTimer.reset();
                  return false;
               }

               this.expStep = ItemCrafter.ExpStep.CLEAR;
               this.experienceCraftTimer.reset();
               return false;
            }
         case CLEAR:
            for (int clearGridSlot = 1; clearGridSlot <= 9; clearGridSlot++) {
               if (!menu.getSlot(clearGridSlot).getItem().isEmpty()) {
                  mc.gameMode.handleContainerInput(menu.containerId, clearGridSlot, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.experienceCraftTimer.reset();
                  return false;
               }
            }

            if (this.countInventoryItem(Items.GOLD_NUGGET) >= 4 && this.countInventoryItem(Items.DIAMOND) >= 1) {
               this.expStep = ItemCrafter.ExpStep.CHECK;
               this.experienceCraftTimer.reset();
               return false;
            }

            this.expStep = ItemCrafter.ExpStep.CHECK;
            return true;
         default:
            return false;
      }
   }

   private boolean hasFireworkIngredients() {
      return this.countInventoryItem(Items.PAPER) >= 1 && this.countInventoryItem(Items.GUNPOWDER) >= 1;
   }

   private boolean tickEmeraldSwordCraft(CraftingMenu menu) {
      if (!this.emeraldSwordCraftTimer.hasElapsed(getTimingConfig().craftStepDelayMillis(), false)) {
         return false;
      }

      switch (this.esStep) {
         case CHECK:
            if (this.emeraldSwordBatchCount >= 16) {
               return true;
            } else {
               if (this.countInventoryItem(Items.EMERALD) >= 2 && this.countInventoryItem(Items.STICK) >= 1) {
                  if (this.countEmptyInventoryMenuSlots((AbstractContainerMenu)menu) < 4) {
                     return true;
                  }

                  this.esStep = ItemCrafter.EsStep.PLACE_RECIPE;
                  this.emeraldSwordCraftTimer.reset();
                  return false;
               }

               return true;
            }
         case PLACE_RECIPE:
            RecipeDisplayId recipe = this.findRecipeWithIngredient(Items.DIAMOND_SWORD, Items.EMERALD);
            if (recipe == null) {
               this.reportMissingRecipe("изумрудный меч");
               int batchCapacity = this.getEmeraldSwordBatchCapacity(menu);
               if (batchCapacity < 1) {
                  this.esStep = ItemCrafter.EsStep.CLEAR;
                  this.emeraldSwordCraftTimer.reset();
                  return false;
               }

               if (this.fillIngredientSlots(menu, EMERALD_SWORD_EMERALD_SLOTS, Items.EMERALD, batchCapacity)
                  && this.fillIngredientSlot(menu, EMERALD_SWORD_STICK_SLOTS[0], Items.STICK, batchCapacity)) {
                  this.esStep = ItemCrafter.EsStep.TAKE_RESULT;
                  this.emeraldSwordCraftTimer.reset();
                  return false;
               }

               this.emeraldSwordCraftTimer.reset();
               return false;
            }

            mc.gameMode.handlePlaceRecipe(menu.containerId, recipe, false);
            this.esStep = ItemCrafter.EsStep.TAKE_RESULT;
            this.emeraldSwordCraftTimer.reset();
            return false;
         case TAKE_RESULT:
            ItemStack carriedStack = this.getCarriedStack();
            if (!carriedStack.isEmpty()) {
               int emptyInventorySlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (emptyInventorySlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, emptyInventorySlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.emeraldSwordCraftTimer.reset();
               return false;
            } else {
               if (menu.getSlot(0).getItem().getItem() == Items.DIAMOND_SWORD) {
                  mc.gameMode.handleContainerInput(menu.containerId, 0, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.emeraldSwordBatchCount = this.countInventoryItem(Items.DIAMOND_SWORD);
                  this.emeraldSwordCraftTimer.reset();
                  return false;
               }

               this.esStep = ItemCrafter.EsStep.CLEAR;
               this.emeraldSwordCraftTimer.reset();
               return false;
            }
         case CLEAR:
            for (int clearGridSlot = 1; clearGridSlot <= 9; clearGridSlot++) {
               if (!menu.getSlot(clearGridSlot).getItem().isEmpty()) {
                  mc.gameMode.handleContainerInput(menu.containerId, clearGridSlot, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.emeraldSwordCraftTimer.reset();
                  return false;
               }
            }

            this.esStep = ItemCrafter.EsStep.CHECK;
            this.emeraldSwordCraftTimer.reset();
            return false;
         default:
            return false;
      }
   }

   public boolean hasTargetSugarCaneCount(Player player) {
      return this.hasConfiguredTargetCount(player, Items.SUGAR_CANE, "firework_sugar_cane");
   }

   private BlockPos findNearestCraftingTable(int radius) {
      if (mc.level != null && mc.player != null) {
         BlockPos playerPosition = mc.player.blockPosition();
         BlockPos nearestPosition = null;
         double nearestDistanceSquared = INITIAL_CRAFT_TABLE_DISTANCE_SQUARED;

         for (int offsetX = -radius; offsetX <= radius; offsetX++) {
            for (int offsetY = -radius; offsetY <= radius; offsetY++) {
               for (int offsetZ = -radius;
                  offsetZ <= radius;
                  offsetZ++
               ) {
                  BlockPos position = playerPosition.offset(
                     offsetX, offsetY, offsetZ
                  );
                  BlockState blockState = mc.level.getBlockState(position);
                  if (blockState.getBlock() == Blocks.CRAFTING_TABLE) {
                     double distanceSquared = mc.player
                        .position()
                        .distanceToSqr(position.getX() + TABLE_SEARCH_CENTER_X, position.getY() + TABLE_SEARCH_CENTER_Y, position.getZ() + TABLE_SEARCH_CENTER_Z);
                     if (distanceSquared < nearestDistanceSquared) {
                        nearestDistanceSquared = distanceSquared;
                        nearestPosition = position;
                     }
                  }
               }
            }
         }

         return nearestPosition;
      } else {
         return null;
      }
   }

   private boolean tickSellStackSplit() {
      if (this.splitRemainingCount <= 0) {
         return true;
      } else if (!(mc.player.containerMenu instanceof ChestMenu menu && this.isSellGuiOpen())) {
         this.returnSplitCarriedStack();
         this.splitRemainingCount = 0;
         return true;
      } else {
         if (mc.player.containerMenu.getCarried().isEmpty()) {
            this.splitRemainingCount = 0;
            return true;
         }

         if (!this.splitClickTimer.hasElapsed(getTimingConfig().rightClickDelayMillis(this.splitClickTimer), true)) {
            return false;
         }

         mc.gameMode.handleContainerInput(menu.containerId, this.splitTargetSlot, 1, ContainerInput.PICKUP, mc.player);
         if (--this.splitRemainingCount > 0) {
            return false;
         }

         this.returnSplitCarriedStack();
         return true;
      }
   }

   private RecipeDisplayId findRecipeWithIngredient(Item outputItem, Item ingredientItem) {
      try {
         ClientRecipeBook recipeBook = mc.player.getRecipeBook();
         ContextMap displayContext = SlotDisplayContext.fromLevel(mc.level);

         for (RecipeCollection collection : recipeBook.getCollections()) {
            for (RecipeDisplayEntry recipe : collection.getRecipes()) {
               boolean outputMatches = false;

               for (ItemStack resultStack : recipe.resultItems(displayContext)) {
                  if (!resultStack.isEmpty() && resultStack.getItem() == outputItem) {
                     outputMatches = true;
                     break;
                  }
               }

               if (outputMatches && !recipe.craftingRequirements().isEmpty()) {
                  boolean ingredientMatches = false;
                  java.util.Iterator<net.minecraft.world.item.crafting.Ingredient> requirements = recipe.craftingRequirements().get().iterator();

                  while (true) {
                     if (requirements.hasNext()) {
                        Ingredient ingredient = (Ingredient)requirements.next();
                        boolean containsIngredient = ingredient.items()
                           .anyMatch(ingredientHolder -> ingredientHolder.value() == ingredientItem);
                        if (!containsIngredient) {
                           continue;
                        }

                        ingredientMatches = true;
                     }

                     if (ingredientMatches) {
                        return recipe.id();
                     }
                     break;
                  }
               }
            }
         }
      } catch (Throwable recipeLookupFailure) {
         recipeLookupFailure.printStackTrace();
      }

      return null;
   }

   private void tickStorageWait() {
      if (this.actionTimer.hasElapsed(getTimingConfig().storageClearDelayMillis(this.actionTimer), true)) {
         this.fireworkCraftPending = false;
         this.fireworkSellPending = false;
         if (mc.gui.screen() != null) {
            mc.player.closeContainer();
         }

         this.resetSellWorkflow();
         phase = ItemCrafter.Phase.Sell;
      }
   }

   private boolean tickAutoInvisibility() {
      if (!this.autoInvisibilitySetting.get()) {
         return false;
      }

      if (mc.player == null) {
         return false;
      }

      if (mc.player.hasEffect(MobEffects.INVISIBILITY)) {
         if (this.drinkingInvisibility) {
            this.setUsingMainHandItem(false);
            this.drinkingInvisibility = false;
         }

         return false;
      } else {
         int potionInventoryIndex = this.findInvisibilityPotionIndex();
         if (potionInventoryIndex == -1) {
            if (this.drinkingInvisibility) {
               this.setUsingMainHandItem(false);
               this.drinkingInvisibility = false;
            }

            this.sendNotification("Привет, выключил ItemCraft и вышел в /hub.\nУ тебя нету инвиза", "Нету инвиза, выхожу в хаб");
            this.sendSessionChatOrCommand("/hub");
            this.setEnabled(false);
            return true;
         } else if (mc.gui.screen() != null) {
            if (this.drinkingInvisibility) {
               this.setUsingMainHandItem(false);
               this.drinkingInvisibility = false;
            }

            mc.player.closeContainer();
            this.invisibilityUseTimer.reset();
            return true;
         } else {
            if (!this.invisibilityUseTimer.hasElapsed(INVISIBILITY_ACTION_DELAY_MILLIS, false)) {
               return true;
            }

            Inventory inventory = mc.player.getInventory();
            if (potionInventoryIndex > 8) {
               this.swapInventoryItemToSelectedHotbar(potionInventoryIndex);
               this.invisibilityUseTimer.reset();
               return true;
            }

            if (inventory.getSelectedSlot() != potionInventoryIndex) {
               inventory.setSelectedSlot(potionInventoryIndex);
               this.invisibilityUseTimer.reset();
               return true;
            }

            this.drinkingInvisibility = true;
            this.setUsingMainHandItem(true);
            if (!mc.player.isUsingItem()) {
               mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            }

            return true;
         }
      }
   }

   private void tickEnchantedAppleWorkflow() {
      switch (phase) {
         case CheckInv:
            int enchantedAppleCount = this.countInventoryItem(Items.ENCHANTED_GOLDEN_APPLE);
            int goldBlockCount = this.countInventoryItem(Items.GOLD_BLOCK);
            int goldIngotCount = this.countInventoryItem(Items.GOLD_INGOT);
            int appleCount = this.countInventoryItem(Items.APPLE);
            if (enchantedAppleCount >= 1) {
               phase = ItemCrafter.Phase.Sell;
               return;
            }

            if (goldBlockCount >= 8 && appleCount >= 1) {
               phase = ItemCrafter.Phase.Craft;
               return;
            }

            if (appleCount < 1) {
               this.chBuy = ItemCrafter.ChBuy.APPLE;
               phase = ItemCrafter.Phase.BuyItems;
               return;
            }

            if (goldBlockCount < 8) {
               if (goldIngotCount >= 9) {
                  phase = ItemCrafter.Phase.ConvertGold;
                  return;
               }

               if (this.goldPurchaseModeSetting.is("Blocks")) {
                  this.chBuy = ItemCrafter.ChBuy.GOLD_BLOCK;
                  phase = ItemCrafter.Phase.BuyItems;
                  return;
               }

               this.chBuy = ItemCrafter.ChBuy.GOLD_INGOT;
               phase = ItemCrafter.Phase.BuyItems;
               return;
            }

            phase = ItemCrafter.Phase.CheckInv;
            break;
         case BuyItems:
            this.buyEnchantedAppleIngredients();
            break;
         case Craft:
            if (!(mc.gui.screen() instanceof CraftingScreen)) {
               this.enchantedAppleCraftStep = ItemCrafter.ChStep.CHECK;
               if (this.aimingAtCraftingTable || this.actionTimer.hasElapsed(getTimingConfig().openCraftingTableDelayMillis(), true)) {
                  this.openCraftingTable();
               }

               return;
            }

            CraftingMenu craftMenu = ((CraftingScreen)mc.gui.screen()).getMenu();
            if (this.tickEnchantedAppleCraft(craftMenu)) {
               mc.player.closeContainer();
               this.enchantedAppleCraftStep = ItemCrafter.ChStep.CHECK;
               phase = ItemCrafter.Phase.Sell;
            }
            break;
         case ConvertGold:
            if (!(mc.gui.screen() instanceof CraftingScreen)) {
               this.chConvStep = ItemCrafter.ChConvStep.CHECK;
               if (this.aimingAtCraftingTable || this.actionTimer.hasElapsed(getTimingConfig().openCraftingTableDelayMillis(), true)) {
                  this.openCraftingTable();
               }

               return;
            }

            CraftingMenu convertMenu = ((CraftingScreen)mc.gui.screen()).getMenu();
            if (this.tickAppleGoldBlockConversion(convertMenu)) {
               this.chConvStep = ItemCrafter.ChConvStep.CHECK;
               if (this.countInventoryItem(Items.GOLD_BLOCK) >= 8 && this.countInventoryItem(Items.APPLE) >= 1 && this.isCraftingAreaClear(convertMenu)) {
                  this.enchantedAppleCraftStep = ItemCrafter.ChStep.CHECK;
                  phase = ItemCrafter.Phase.Craft;
               } else {
                  mc.player.closeContainer();
                  phase = ItemCrafter.Phase.CheckInv;
               }
            }
            break;
         case FireWorkBoost:
         default:
            phase = ItemCrafter.Phase.CheckInv;
            break;
         case Sell:
            long sellUnitPrice = this.getConfiguredSellUnitPrice(this.enchantedAppleSellPriceSetting);
            int sellCount = this.getConfiguredSellCount();
            boolean sellComplete = this.tickSellItem(Items.ENCHANTED_GOLDEN_APPLE, sellUnitPrice, sellCount, false);
            if (sellComplete && this.sgStep == ItemCrafter.SgStep.OPEN) {
               phase = ItemCrafter.Phase.CheckInv;
            }
            break;
         case Perevist:
            this.tickStorageRelist();
            break;
         case OZhid:
            this.tickStorageWait();
      }
   }

   private boolean isLogOrWood(Item item) {
      return item == Items.OAK_WOOD
         || item == Items.SPRUCE_WOOD
         || item == Items.BIRCH_WOOD
         || item == Items.JUNGLE_WOOD
         || item == Items.ACACIA_WOOD
         || item == Items.DARK_OAK_WOOD
         || item == Items.MANGROVE_WOOD
         || item == Items.CHERRY_WOOD
         || item == Items.OAK_LOG
         || item == Items.SPRUCE_LOG
         || item == Items.BIRCH_LOG
         || item == Items.JUNGLE_LOG
         || item == Items.ACACIA_LOG
         || item == Items.DARK_OAK_LOG
         || item == Items.MANGROVE_LOG
         || item == Items.CHERRY_LOG;
   }

   private int getTargetExperienceNuggetCount() {
      int diamondCount = Math.min(this.countInventoryItem(Items.DIAMOND), 64);
      return diamondCount * 4;
   }

   private int findInvisibilityPotionIndex() {
      if (mc.player == null) {
         return -1;
      }

      Inventory inventory = mc.player.getInventory();

      for (int inventoryIndex = 0; inventoryIndex < inventory.getNonEquipmentItems().size(); inventoryIndex++) {
         if (this.isInvisibilityPotion(inventory.getNonEquipmentItems().get(inventoryIndex))) {
            return inventoryIndex;
         }
      }

      return -1;
   }

   private int findLargestSugarCaneIngredientSlot(CraftingMenu menu) {
      int bestSlot = -1;
      int bestCount = 0;

      for (int slotIndex = 0; slotIndex < menu.slots.size(); slotIndex++) {
         Slot slot = menu.slots.get(slotIndex);
         if (slot.container instanceof Inventory) {
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty()
               && stack.getItem() == Items.SUGAR_CANE
               && stack.getCount() > bestCount) {
               bestCount = stack.getCount();
               bestSlot = slotIndex;
            }
         }
      }

      return bestCount >= 3 ? bestSlot : -1;
   }

   private static String transposeSearchTextLetters(String text) {
      if (text != null && text.length() >= 4) {
         ThreadLocalRandom random = ThreadLocalRandom.current();
         char[] characters = text.toCharArray();

         for (int attempt = 0; attempt < 4; attempt++) {
            int characterIndex = 1 + random.nextInt(characters.length - 2);
            if (characters[characterIndex] != ' '
               && characters[characterIndex + 1] != ' '
               && characters[characterIndex] != characters[characterIndex + 1]) {
               char firstCharacter = characters[characterIndex];
               characters[characterIndex] = characters[characterIndex + 1];
               characters[characterIndex + 1] = firstCharacter;
               return new String(characters);
            }
         }

         return text;
      } else {
         return text;
      }
   }

   @Override
   protected void onEnable() {
      this.resetOwnerWorkflow();
      if (this.isCraftItemSelected("Фейерверк") && !this.hasFireworkAccessRank()) {
         chat("Нужен донат от Элиты для крафта фейерверков");
         this.disableRequested = true;
      } else if (this.autoInvisibilitySetting.get() && mc.player != null && this.findInvisibilityPotionIndex() == -1) {
         chat("Нету инвиза");
         this.disableRequested = true;
      } else {
         this.reportCraftCostEstimate();
      }
   }

   private boolean tickSellItem(Item item, long unitPrice, int sellCount, boolean allowRemainder) {
      return this.tickSellMatchingItems(
         stack -> stack.getItem() == item,
         unitPrice,
         sellCount,
         allowRemainder
      );
   }

   private int countEmptyInventoryMenuSlots(AbstractContainerMenu menu) {
      int emptySlots = 0;

      for (int slotIndex = 0; slotIndex < menu.slots.size(); slotIndex++) {
         Slot slot = menu.slots.get(slotIndex);
         if (slot != null && slot.container == mc.player.getInventory() && !slot.hasItem()) {
            emptySlots++;
         }
      }

      return emptySlots;
   }

   private long getConfiguredSellUnitPrice(TextSetting fallbackSetting) {
      return this.parseDigitsOrZero(fallbackSetting.get());
   }

   private void returnSplitCarriedStack() {
      if (mc.player != null && mc.player.containerMenu instanceof ChestMenu menu) {
         if (menu.containerId == this.splitContainerId) {
            if (!mc.player.containerMenu.getCarried().isEmpty()) {
               int returnSlot = this.splitSourceSlot;
               if (returnSlot < 0 || returnSlot >= menu.slots.size()) {
                  returnSlot = this.findEmptyInventoryMenuSlot(menu);
               }

               if (returnSlot >= 0) {
                  mc.gameMode.handleContainerInput(menu.containerId, returnSlot, 0, ContainerInput.PICKUP, mc.player);
               }
            }
         }
      }
   }

   private boolean tickRedstoneBlockConversion(CraftingMenu menu) {
      if (!this.redstoneConversionTimer.hasElapsed(getTimingConfig().craftStepDelayMillis(), false)) {
         return false;
      }

      switch (this.twConvStep) {
         case CHECK:
            if (this.countInventoryItem(Items.REDSTONE_BLOCK) >= 1) {
               return true;
            } else {
               if (this.countInventoryItem(Items.REDSTONE) < 9) {
                  return true;
               }

               this.twConvStep = ItemCrafter.TwConvStep.PLACE_RECIPE;
               this.redstoneConversionTimer.reset();
               return false;
            }
         case PLACE_RECIPE:
            RecipeDisplayId recipe = this.findRecipeForOutput(Items.REDSTONE_BLOCK);
            if (recipe == null) {
               this.reportMissingRecipe("красный блок из пыли");
               if (!this.fillIngredientSlots(menu, FULL_GRID_INPUT_SLOTS, Items.REDSTONE)) {
                  this.redstoneConversionTimer.reset();
                  return false;
               }

               this.twConvStep = ItemCrafter.TwConvStep.TAKE_RESULT;
               this.redstoneConversionTimer.reset();
               return false;
            }

            mc.gameMode.handlePlaceRecipe(menu.containerId, recipe, false);
            this.twConvStep = ItemCrafter.TwConvStep.TAKE_RESULT;
            this.redstoneConversionTimer.reset();
            return false;
         case TAKE_RESULT:
            ItemStack carriedStack = this.getCarriedStack();
            if (!carriedStack.isEmpty()) {
               int emptyInventorySlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (emptyInventorySlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, emptyInventorySlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.redstoneConversionTimer.reset();
               return false;
            } else {
               if (menu.getSlot(0).getItem().getItem() == Items.REDSTONE_BLOCK) {
                  mc.gameMode.handleContainerInput(menu.containerId, 0, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.redstoneConversionTimer.reset();
                  return false;
               }

               this.twConvStep = ItemCrafter.TwConvStep.CLEAR;
               this.redstoneConversionTimer.reset();
               return false;
            }
         case CLEAR:
            for (int clearGridSlot = 1; clearGridSlot <= 9; clearGridSlot++) {
               if (!menu.getSlot(clearGridSlot).getItem().isEmpty()) {
                  mc.gameMode.handleContainerInput(menu.containerId, clearGridSlot, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.redstoneConversionTimer.reset();
                  return false;
               }
            }

            this.twConvStep = ItemCrafter.TwConvStep.CHECK;
            return true;
         default:
            return false;
      }
   }

   private void tickExperienceWorkflow() {
      switch (phase) {
         case CheckInv:
            this.experienceMergeStep = 0;
            int diamondCount = this.countInventoryItem(Items.DIAMOND);
            int nuggetCount = this.countInventoryItem(Items.GOLD_NUGGET);
            int goldIngotCount = this.countInventoryItem(Items.GOLD_INGOT);
            int experienceCount = this.countInventoryItem(Items.EXPERIENCE_BOTTLE);
            if (experienceCount >= 64) {
               phase = ItemCrafter.Phase.Sell;
               return;
            }

            if (nuggetCount >= 4 && diamondCount >= 1) {
               phase = ItemCrafter.Phase.Craft;
               return;
            }

            if (diamondCount < 1) {
               if (this.countInventoryItem(Items.DIAMOND_BLOCK) >= 1) {
                  this.expConvert = ItemCrafter.ExpConvert.DIAMOND_BLOCK_TO_DIAMOND;
                  this.dbStep = ItemCrafter.DbStep.CHECK;
                  this.diamondConversionResultTaken = false;
                  phase = ItemCrafter.Phase.ConvertGold;
                  return;
               }

               this.expBuy = ItemCrafter.ExpBuy.DIAMOND;
               phase = ItemCrafter.Phase.BuyItems;
               return;
            }

            if (nuggetCount < 4) {
               if (goldIngotCount >= 1) {
                  this.expConvert = ItemCrafter.ExpConvert.INGOT_TO_NUGGET;
                  phase = ItemCrafter.Phase.ConvertGold;
                  return;
               }

               if (this.countInventoryItem(Items.GOLD_BLOCK) >= 1) {
                  this.expConvert = ItemCrafter.ExpConvert.BLOCK_TO_INGOT;
                  this.gbStep = ItemCrafter.GbStep.CHECK;
                  phase = ItemCrafter.Phase.ConvertGold;
                  return;
               }

               this.expBuy = this.goldPurchaseModeSetting.is("Blocks") ? ItemCrafter.ExpBuy.GOLD_BLOCK : ItemCrafter.ExpBuy.GOLD_INGOT;
               phase = ItemCrafter.Phase.BuyItems;
               return;
            }

            phase = ItemCrafter.Phase.CheckInv;
            break;
         case BuyItems:
            this.buyExperienceIngredients();
            break;
         case Craft:
            if (!(mc.gui.screen() instanceof CraftingScreen)) {
               this.expStep = ItemCrafter.ExpStep.CHECK;
               if (this.aimingAtCraftingTable || this.actionTimer.hasElapsed(getTimingConfig().openCraftingTableDelayMillis(), true)) {
                  this.openCraftingTable();
               }

               return;
            }

            CraftingMenu craftMenu = ((CraftingScreen)mc.gui.screen()).getMenu();
            if (this.tickExperienceCraft(craftMenu)) {
               mc.player.closeContainer();
               this.expStep = ItemCrafter.ExpStep.CHECK;
               phase = ItemCrafter.Phase.Sell;
            }
            break;
         case ConvertGold:
            if (!(mc.gui.screen() instanceof CraftingScreen)) {
               this.convStep = ItemCrafter.ConvStep.CHECK;
               this.gbStep = ItemCrafter.GbStep.CHECK;
               this.dbStep = ItemCrafter.DbStep.CHECK;
               if (this.aimingAtCraftingTable || this.actionTimer.hasElapsed(getTimingConfig().openCraftingTableDelayMillis(), true)) {
                  this.openCraftingTable();
               }

               return;
            }

            CraftingMenu convertMenu = ((CraftingScreen)mc.gui.screen()).getMenu();
            if (this.expConvert != ItemCrafter.ExpConvert.DIAMOND_BLOCK_TO_DIAMOND
               || this.countAvailableCraftIngredient(convertMenu, Items.DIAMOND_BLOCK) < 1 && this.dbStep == ItemCrafter.DbStep.CHECK) {
               if (this.expConvert != ItemCrafter.ExpConvert.BLOCK_TO_INGOT
                  || this.countAvailableCraftIngredient(convertMenu, Items.GOLD_BLOCK) < 1 && this.gbStep == ItemCrafter.GbStep.CHECK) {
                  this.expConvert = ItemCrafter.ExpConvert.INGOT_TO_NUGGET;
                  if (this.tickGoldNuggetConversion(convertMenu)) {
                     this.convStep = ItemCrafter.ConvStep.CHECK;
                     if (this.countInventoryItem(Items.GOLD_NUGGET) >= 4 && this.countInventoryItem(Items.DIAMOND) >= 1 && this.isCraftingAreaClear(convertMenu)) {
                        this.expStep = ItemCrafter.ExpStep.CHECK;
                        phase = ItemCrafter.Phase.Craft;
                     } else {
                        mc.player.closeContainer();
                        phase = ItemCrafter.Phase.CheckInv;
                     }
                  }
                  break;
               }

               if (this.tickGoldBlockConversion(convertMenu)) {
                  this.gbStep = ItemCrafter.GbStep.CHECK;
                  this.expConvert = ItemCrafter.ExpConvert.INGOT_TO_NUGGET;
               }

               return;
            }

            if (this.tickDiamondBlockConversion(convertMenu)) {
               this.dbStep = ItemCrafter.DbStep.CHECK;
               this.diamondConversionResultTaken = false;
               this.expConvert = ItemCrafter.ExpConvert.INGOT_TO_NUGGET;
               mc.player.closeContainer();
               phase = ItemCrafter.Phase.CheckInv;
            }

            return;
         case FireWorkBoost:
         default:
            phase = ItemCrafter.Phase.CheckInv;
            break;
         case Sell:
            long sellUnitPrice = this.getConfiguredSellUnitPrice(this.experienceSellPriceSetting);
            boolean sellComplete = this.tickSellItem(Items.EXPERIENCE_BOTTLE, sellUnitPrice, 64, false);
            if (sellComplete && this.sgStep == ItemCrafter.SgStep.OPEN) {
               phase = ItemCrafter.Phase.CheckInv;
            }
            break;
         case Perevist:
            this.tickStorageRelist();
            break;
         case OZhid:
            this.tickStorageWait();
      }
   }

   private void tickStorageRelist() {
      AutomationTimingConfig timing = getTimingConfig();
      if (!(mc.gui.screen() instanceof ContainerScreen)) {
         if (mc.gui.screen() == null) {
            if (this.actionTimer.hasElapsed(timing.storageOpenDelayMillis(this.actionTimer), true)) {
               this.sendSessionChatOrCommand("/ah");
            }
         } else {
            mc.player.closeContainer();
         }
      } else {
         String screenTitle = mc.gui.screen().getTitle().getString();
         if (screenTitle.contains("Аукцион") && this.actionTimer.hasElapsed(timing.storageOpenDelayMillis(this.actionTimer), true)) {
            RandomizedInventoryClicks.clickPickup(mc.player.containerMenu.containerId, 46);
         }

         if (screenTitle.contains("Хранилище") && this.actionTimer.hasElapsed(timing.storageStepDelayMillis(this.actionTimer), true)) {
            mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, 52, 0, ContainerInput.PICKUP, mc.player);
            phase = ItemCrafter.Phase.OZhid;
         }
      }
   }

   public boolean hasTargetPaperCount(Player player) {
      return this.hasConfiguredTargetCount(player, Items.PAPER, "firework_paper");
   }

   private void updateBalanceFromSidebar() {
      if (mc.level != null) {
         Scoreboard scoreboard = mc.level.getScoreboard();
         Objective sidebar = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
         if (sidebar != null) {
            for (PlayerScoreEntry scoreEntry : scoreboard.listPlayerScores(sidebar)
               .stream()
               .filter(visibleScoreEntry -> !visibleScoreEntry.owner().startsWith("#"))
               .sorted(Comparator.comparingInt(PlayerScoreEntry::value).reversed())
               .collect(Collectors.toList())) {
               PlayerTeam team = scoreboard.getPlayersTeam(scoreEntry.owner());
               if (team != null) {
                  String scoreText = PlayerTeam.formatNameForTeam(
                        team, Component.literal(scoreEntry.owner())
                     )
                     .getString();
                  if (scoreText.contains("Монет: ")) {
                     Matcher coinMatcher = Pattern.compile("[\\d,]+").matcher(scoreText);
                     if (coinMatcher.find()) {
                        String coinDigits = coinMatcher.group().replace(",", "");

                        try {
                           currentBalance = Integer.parseInt(coinDigits);
                           this.balanceKnown = true;
                        } catch (NumberFormatException parseFailure) {
                        }
                        break;
                     }
                  }
               }
            }
         }
      }
   }


   @EventHandler
   private void onPacket(PacketEvent.Receive event) {
      if (event.packet instanceof ClientboundSystemChatPacket chatPacket) {
         String message = chatPacket.content().getString();
         ItemCrafter.Signals signals = this.pendingSignals;
         if (message.startsWith("[☃]") && message.contains(", освободите хранилище или арендуйте больше слотов на /ah rent!")) {
            signals.storageFull = true;
         }

         if (message.startsWith("[☃] У Вас купили") && message.endsWith("/ah")) {
            signals.itemSold = true;
         }

         if (message.equals("⚡ Вы должны держать фейерверк для добавления эффектов.")) {
            signals.fireworkMissingFromHand = true;
         }

         if (AfkTurnController.isAfkRejection(message)) {
            signals.afkRejected = true;
         }
      }
   }

   private void buyExperienceIngredients() {
      AutomationTimingConfig timing = getTimingConfig();
      ItemCrafter.BuyPlan buyPlan;
      switch (this.expBuy) {
         case DIAMOND:
            String diamondSearchText = timing.searchText("diamond", "Алмаз");
            int diamondTargetCount = timing.targetCount("exp_diamond", 1);
            int diamondCount = this.countInventoryItem(Items.DIAMOND);
            buyPlan = new ItemCrafter.BuyPlan(
               "diamond",
               diamondSearchText,
               diamondSearchText,
               diamondStack -> diamondStack.getItem() == Items.DIAMOND,
               this.getConfiguredUnitPriceLimit("diamond", this.diamondStackPriceSetting, 64),
               diamondCount >= diamondTargetCount,
               diamondTargetCount - diamondCount
            );
            break;
         case GOLD_BLOCK:
            String goldBlockSearchText = timing.searchText("gold_block", "Золотой блок");
            int goldBlockCount = this.countInventoryItem(Items.GOLD_BLOCK);
            buyPlan = new ItemCrafter.BuyPlan(
               "gold_block",
               goldBlockSearchText,
               goldBlockSearchText,
               goldBlockStack -> goldBlockStack.getItem() == Items.GOLD_BLOCK,
               this.getGoldBlockUnitPriceLimit(),
               goldBlockCount >= 1,
               1 - goldBlockCount
            );
            break;
         default:
            String goldIngotSearchText = timing.searchText("gold_ingot", "Золотой слиток");
            int goldIngotTargetCount = timing.targetCount("exp_gold_ingot", 1);
            int goldIngotCount = this.countInventoryItem(Items.GOLD_INGOT);
            buyPlan = new ItemCrafter.BuyPlan(
               "gold_ingot",
               goldIngotSearchText,
               goldIngotSearchText,
               goldIngotStack -> goldIngotStack.getItem() == Items.GOLD_INGOT,
               this.getConfiguredUnitPriceLimit("gold_ingot", this.goldStackPriceSetting, 64),
               goldIngotCount >= goldIngotTargetCount,
               goldIngotTargetCount - goldIngotCount
            );
      }

      if (this.tickBuyPlan(buyPlan)) {
         phase = ItemCrafter.Phase.CheckInv;
      }
   }

   private ItemStack getCarriedStack() {
      return mc.player == null ? ItemStack.EMPTY : mc.player.containerMenu.getCarried();
   }

   private void resetOwnerWorkflow() {
      phase = ItemCrafter.Phase.CheckInv;
      this.experienceMergeStep = 0;
      this.twBuy = ItemCrafter.TwBuy.DYNAMITE;
      this.twConvert = ItemCrafter.TwConvert.DUST_TO_BLOCK;
      this.twConvStep = ItemCrafter.TwConvStep.CHECK;
      this.twStep = ItemCrafter.TwStep.CHECK;
      this.esBuy = ItemCrafter.EsBuy.WOOD;
      this.esShopStep = ItemCrafter.EsShopStep.OPEN;
      this.esConvert = ItemCrafter.EsConvert.LOGS_TO_PLANKS;
      this.esConvStep = ItemCrafter.EsConvStep.CHECK;
      this.esStep = ItemCrafter.EsStep.CHECK;
      this.emeraldSwordBatchCount = 0;
      this.chBuy = ItemCrafter.ChBuy.GOLD_INGOT;
      this.chConvStep = ItemCrafter.ChConvStep.CHECK;
      this.enchantedAppleCraftStep = ItemCrafter.ChStep.CHECK;
      this.expBuy = ItemCrafter.ExpBuy.DIAMOND;
      this.expConvert = ItemCrafter.ExpConvert.INGOT_TO_NUGGET;
      this.convStep = ItemCrafter.ConvStep.CHECK;
      this.expStep = ItemCrafter.ExpStep.CHECK;
      this.experienceCraftProgress = 0;
      this.experienceGoldProgress = 0;
      this.experienceDiamondProgress = 0;
      this.dbStep = ItemCrafter.DbStep.CHECK;
      this.diamondConversionResultTaken = false;
      this.gaBuy = ItemCrafter.GaBuy.GOLD_INGOT;
      this.gaStep = ItemCrafter.GaStep.CHECK;
      this.gbStep = ItemCrafter.GbStep.CHECK;
      this.auctionPagesFlipped = 0;
      this.auctionRefreshTimer.reset();
      this.craftStep = ItemCrafter.CraftStep.CHECK;
      this.fireworkIngredient = null;
      this.fireworkIngredientSlot = -1;
      this.craftingPaper = false;
      this.fireworkCraftPending = false;
      this.fireworkSellPending = false;
      if (this.drinkingInvisibility) {
         this.setUsingMainHandItem(false);
         this.drinkingInvisibility = false;
      }

      this.invisibilityUseTimer.reset();
      this.actionTimer.reset();
      this.buyTimer.reset();
      this.redstoneConversionTimer.reset();
      this.tierWhiteCraftTimer.reset();
      this.woodConversionTimer.reset();
      this.emeraldSwordCraftTimer.reset();
      this.enchantedAppleGoldConversionTimer.reset();
      this.enchantedAppleCraftTimer.reset();
      this.goldNuggetConversionTimer.reset();
      this.experienceCraftTimer.reset();
      this.goldenAppleCraftTimer.reset();
      this.goldBlockConversionTimer.reset();
      this.diamondBlockConversionTimer.reset();
      this.fireworkCraftTimer.reset();
      this.fireworkActionTimer.reset();
      this.resetSellWorkflow();
      this.aimingAtCraftingTable = false;
      this.craftingTablePosition = null;
      this.afkTurnController.cancel();
      this.actionsSinceThoughtPause = 0;
      this.thoughtPauseActionThreshold = 0;
      this.thoughtPauseUntilMillis = 0L;
      this.emptyBalanceAttempts = 0;
      this.emptyBalanceAttemptLimit = 0;
      this.emptyBalanceCooldownUntilMillis = 0L;
   }

   private boolean tickDiamondBlockConversion(CraftingMenu menu) {
      if (!this.diamondBlockConversionTimer.hasElapsed(getTimingConfig().craftStepDelayMillis(), false)) {
         return false;
      }

      switch (this.dbStep) {
         case CHECK:
            if (this.diamondConversionResultTaken && this.countInventoryItem(Items.DIAMOND) >= 1) {
               return true;
            } else {
               int diamondBlockCount = this.countAvailableCraftIngredient(menu, Items.DIAMOND_BLOCK);
               if (diamondBlockCount < 1) {
                  if (this.hasPendingCraftingItems(menu)) {
                     this.dbStep = ItemCrafter.DbStep.CLEAR;
                     this.diamondBlockConversionTimer.reset();
                     return false;
                  }

                  return true;
               }

               this.dbStep = ItemCrafter.DbStep.PLACE_RECIPE;
               this.diamondBlockConversionTimer.reset();
               return false;
            }
         case PLACE_RECIPE:
            RecipeDisplayId recipe = this.findRecipeWithIngredient(Items.DIAMOND, Items.DIAMOND_BLOCK);
            if (recipe == null) {
               this.reportMissingRecipe("алмазы из алмазного блока");
               if (!this.fillIngredientSlots(menu, SINGLE_INPUT_SLOTS, Items.DIAMOND_BLOCK)) {
                  this.diamondBlockConversionTimer.reset();
                  return false;
               }

               this.dbStep = ItemCrafter.DbStep.TAKE_RESULT;
               this.diamondBlockConversionTimer.reset();
               return false;
            }

            mc.gameMode.handlePlaceRecipe(menu.containerId, recipe, true);
            this.dbStep = ItemCrafter.DbStep.TAKE_RESULT;
            this.diamondBlockConversionTimer.reset();
            return false;
         case TAKE_RESULT:
            ItemStack carriedStack = this.getCarriedStack();
            ItemStack resultStack = menu.getSlot(0).getItem();
            if (!carriedStack.isEmpty()) {
               int emptyInventorySlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (emptyInventorySlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, emptyInventorySlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.diamondBlockConversionTimer.reset();
               return false;
            } else {
               if (resultStack.getItem() == Items.DIAMOND) {
                  mc.gameMode.handleContainerInput(menu.containerId, 0, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.diamondConversionResultTaken = true;
                  this.diamondBlockConversionTimer.reset();
                  return false;
               }

               this.dbStep = ItemCrafter.DbStep.CLEAR;
               this.diamondBlockConversionTimer.reset();
               return false;
            }
         case CLEAR:
            ItemStack clearCarriedStack = this.getCarriedStack();
            if (!clearCarriedStack.isEmpty()) {
               int clearEmptySlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (clearEmptySlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, clearEmptySlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.diamondBlockConversionTimer.reset();
               return false;
            } else {
               for (int clearGridSlot = 1; clearGridSlot <= 9; clearGridSlot++) {
                  if (!menu.getSlot(clearGridSlot).getItem().isEmpty()) {
                     mc.gameMode.handleContainerInput(menu.containerId, clearGridSlot, 0, ContainerInput.QUICK_MOVE, mc.player);
                     this.diamondBlockConversionTimer.reset();
                     return false;
                  }
               }

               this.dbStep = ItemCrafter.DbStep.CHECK;
               return true;
            }
         default:
            return false;
      }
   }

   private void aimAndOpenCraftingTable(BlockPos position) {
      if (mc.player != null && mc.gameMode != null) {
         if (!this.aimingAtCraftingTable) {
            Vec3 tableCenter = new Vec3(
               position.getX() + TABLE_AIM_CENTER_X, position.getY() + TABLE_AIM_CENTER_Y, position.getZ() + TABLE_AIM_CENTER_Z
            );
            Vec3 eyePosition = mc.player.getEyePosition(1.0F);
            double deltaX = tableCenter.x - eyePosition.x;
            double deltaY = tableCenter.y - eyePosition.y;
            double deltaZ = tableCenter.z - eyePosition.z;
            double horizontalDistance = Math.sqrt(
               deltaX * deltaX + deltaZ * deltaZ
            );
            float targetYaw = (float)(Math.toDegrees(Math.atan2(deltaZ, deltaX)) - TABLE_YAW_OFFSET_DEGREES);
            float targetPitch = (float)(-Math.toDegrees(Math.atan2(deltaY, horizontalDistance)));
            this.craftAimStartYaw = mc.player.getYRot();
            this.craftAimStartPitch = mc.player.getXRot();
            float yawDifference = Mth.wrapDegrees(targetYaw - this.craftAimStartYaw);
            this.craftAimTargetYaw = this.craftAimStartYaw + yawDifference;
            this.craftAimTargetPitch = targetPitch;
            this.craftAimStartedMillis = System.currentTimeMillis();
            this.craftAimDurationMillis = getTimingConfig().craftAimDelayMillis();
            this.craftingTablePosition = position;
            this.aimingAtCraftingTable = true;
         } else {
            long elapsedMillis = System.currentTimeMillis() - this.craftAimStartedMillis;
            float durationMillis = this.craftAimDurationMillis <= 0L ? 1.0F : (float)this.craftAimDurationMillis;
            float progress = (float)elapsedMillis / durationMillis;
            if (progress > 1.0F) {
               progress = 1.0F;
            }

            float easedProgress = progress * progress * (AIM_SMOOTHSTEP_COEFFICIENT - 2.0F * progress);
            mc.player.setYRot(this.craftAimStartYaw + (this.craftAimTargetYaw - this.craftAimStartYaw) * easedProgress);
            mc.player.setXRot(this.craftAimStartPitch + (this.craftAimTargetPitch - this.craftAimStartPitch) * easedProgress);
            if (!(progress < 1.0F)) {
               this.aimingAtCraftingTable = false;
               BlockPos clickPosition = this.craftingTablePosition != null ? this.craftingTablePosition : position;
               Vec3 clickCenter = new Vec3(
                  clickPosition.getX() + TABLE_CLICK_CENTER_X, clickPosition.getY() + TABLE_CLICK_CENTER_Y, clickPosition.getZ() + TABLE_CLICK_CENTER_Z
               );
               BlockHitResult hitResult = new BlockHitResult(clickCenter, Direction.UP, clickPosition, false);
               mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hitResult);
               mc.player.swing(InteractionHand.MAIN_HAND, mc.player.getMainHandItem().getAttackAnimation(), false);
            }
         }
      }
   }

   private void tickFireworkWorkflow() {
      if (phase == ItemCrafter.Phase.CheckInv) {
         boolean hasGunpowder = this.hasTargetGunpowderCount(mc.player);
         boolean hasSugarCane = this.hasTargetSugarCaneCount(mc.player);
         boolean hasPaper = this.hasTargetPaperCount(mc.player);
         boolean hasUnboostedFirework = false;
         boolean hasBoostedFirework = false;
         int inventoryIndex = 0;

         while (inventoryIndex < mc.player.getInventory().getNonEquipmentItems().size()) {
            label159: {
               ItemStack stack = mc.player.getInventory().getNonEquipmentItems().get(inventoryIndex);
               if (!stack.isEmpty() && stack.getItem() == Items.FIREWORK_ROCKET) {
                  int fireworkPower = getFireworkPower(stack);
                  if (fireworkPower != 4) {
                     hasUnboostedFirework = true;
                     if (inventoryIndex < 9) {
                        mc.player.getInventory().setSelectedSlot(inventoryIndex);
                     } else {
                        this.swapInventoryItemToSelectedHotbar(inventoryIndex);
                     }
                     break label159;
                  }

                  hasBoostedFirework = true;
               }

               inventoryIndex++;
               continue;
            }

            if (hasBoostedFirework && !hasUnboostedFirework) {
               phase = ItemCrafter.Phase.Sell;
               return;
            }

            if (hasGunpowder && (hasPaper || hasSugarCane)) {
               phase = ItemCrafter.Phase.Craft;
               this.fireworkCraftPending = true;
               return;
            }

            if (!hasGunpowder || !hasSugarCane || !hasPaper) {
               phase = ItemCrafter.Phase.BuyItems;
            }
            break;
         }
      }

      if (phase == ItemCrafter.Phase.BuyItems) {
         AutomationTimingConfig timing = getTimingConfig();
         boolean gunpowderAvailable = this.hasTargetGunpowderCount(mc.player);
         boolean sugarCaneAvailable = this.hasTargetSugarCaneCount(mc.player);
         boolean paperAvailable = this.hasTargetPaperCount(mc.player);
         if (!gunpowderAvailable) {
            String gunpowderSearchText = timing.searchText("gunpowder", "Порох");
            int gunpowderRemainingCount = timing.targetCount("firework_gunpowder", 60) - this.countInventoryItem(Items.GUNPOWDER);
            this.tickBuyPlan(
               new ItemCrafter.BuyPlan(
                  "gunpowder",
                  gunpowderSearchText,
                  gunpowderSearchText,
                  gunpowderStack -> gunpowderStack.getItem() == Items.GUNPOWDER,
                  this.getConfiguredUnitPriceLimit("gunpowder", this.gunpowderStackPriceSetting, 64),
                  false,
                  gunpowderRemainingCount
               )
            );
            return;
         }

         if (mc.gui.screen() == null && (sugarCaneAvailable || paperAvailable)) {
            phase = ItemCrafter.Phase.Craft;
            return;
         }

         if (!sugarCaneAvailable) {
            String sugarCaneSearchText = timing.searchText("sugar_cane", "Тростник");
            String sugarCaneTitle = timing.searchText("sugar_cane_title", "Сахарный тростник");
            int sugarCaneRemainingCount = timing.targetCount("firework_sugar_cane", 60) - this.countInventoryItem(Items.SUGAR_CANE);
            this.tickBuyPlan(
               new ItemCrafter.BuyPlan(
                  "sugar_cane",
                  sugarCaneSearchText,
                  sugarCaneTitle,
                  sugarCaneStack -> sugarCaneStack.getItem() == Items.SUGAR_CANE,
                  this.getConfiguredUnitPriceLimit("sugar_cane", this.sugarCaneStackPriceSetting, 64),
                  false,
                  sugarCaneRemainingCount
               )
            );
            return;
         }

         if (mc.gui.screen() != null && this.actionTimer.hasElapsed(timing.closeWrongScreenDelayMillis(), false)) {
            mc.player.closeContainer();
         }
      }

      if (phase == ItemCrafter.Phase.Craft) {
         if (mc.gui.screen() instanceof CraftingScreen) {
            CraftingMenu craftMenu = ((CraftingScreen)mc.gui.screen()).getMenu();
            boolean craftComplete = this.tickFireworkCraft(craftMenu);
            if (craftComplete) {
               mc.player.closeContainer();
               this.craftStep = ItemCrafter.CraftStep.CHECK;
               phase = ItemCrafter.Phase.FireWorkBoost;
            }
         } else {
            this.craftStep = ItemCrafter.CraftStep.CHECK;
            if (this.aimingAtCraftingTable || this.actionTimer.hasElapsed(getTimingConfig().openCraftingTableDelayMillis(), true)) {
               this.openCraftingTable();
            }
         }
      } else {
         if (phase == ItemCrafter.Phase.FireWorkBoost) {
            if (!this.isHoldingUnboostedFirework() && this.actionTimer.hasElapsed(FIREWORK_HAND_SWAP_DELAY_MILLIS, true)) {
               int unboostedFireworkSlot = this.findUnboostedFireworkSlot(mc.player);
               if (unboostedFireworkSlot != -1) {
                  mc.gameMode
                     .handleContainerInput(
                        mc.player.containerMenu.containerId, unboostedFireworkSlot, mc.player.getInventory().getSelectedSlot(), ContainerInput.SWAP, mc.player
                     );
               }
            }

            if (mc.player.getMainHandItem().getItem() == Items.FIREWORK_ROCKET && this.isHoldingUnboostedFirework() && this.actionTimer.hasElapsed(FIREWORK_BOOST_DELAY_MILLIS, true)) {
               this.sendSessionChatOrCommand("/firework power 4");
            }

            if (this.areAllFireworksBoosted(mc.player)) {
               phase = ItemCrafter.Phase.Sell;
            }
         }

         if (phase == ItemCrafter.Phase.Sell) {
            long sellUnitPrice = this.getConfiguredSellUnitPrice(this.fireworkSellPriceSetting);
            boolean sellComplete = this.tickSellMatchingItems(
               boostedFireworkStack -> boostedFireworkStack.getItem() == Items.FIREWORK_ROCKET && getFireworkPower(boostedFireworkStack) == 4,
               sellUnitPrice,
               64,
               true
            );
            if (sellComplete && this.sgStep == ItemCrafter.SgStep.OPEN) {
               phase = ItemCrafter.Phase.CheckInv;
            }
         }

         if (phase == ItemCrafter.Phase.Perevist) {
            this.tickStorageRelist();
         }

         if (phase == ItemCrafter.Phase.OZhid) {
            this.tickStorageWait();
         }
      }
   }

   private boolean isPlank(Item item) {
      return item == Items.OAK_PLANKS
         || item == Items.SPRUCE_PLANKS
         || item == Items.BIRCH_PLANKS
         || item == Items.JUNGLE_PLANKS
         || item == Items.ACACIA_PLANKS
         || item == Items.DARK_OAK_PLANKS
         || item == Items.MANGROVE_PLANKS
         || item == Items.CHERRY_PLANKS;
   }

   private int toChestInventorySlot(ChestMenu menu, int inventoryIndex) {
      int chestSlotCount = menu.slots.size() - 36;
      if (chestSlotCount < 0) {
         return -1;
      } else {
         return inventoryIndex >= 9
            ? chestSlotCount + (inventoryIndex - 9)
            : chestSlotCount + 27 + inventoryIndex;
      }
   }


   private void recordHumanizedAction() {
      AutomationTimingConfig timing = getTimingConfig();
      if (timing.humanizationEnabled()) {
         if (this.thoughtPauseActionThreshold <= 0) {
            this.thoughtPauseActionThreshold = timing.thoughtPauseEvery();
         }

         if (++this.actionsSinceThoughtPause >= this.thoughtPauseActionThreshold) {
            this.actionsSinceThoughtPause = 0;
            this.thoughtPauseActionThreshold = timing.thoughtPauseEvery();
            if (!(ThreadLocalRandom.current().nextDouble() >= timing.thoughtPauseChance())) {
               this.thoughtPauseUntilMillis = monotonicMillis() + timing.thoughtPauseMillis();
            }
         }
      }
   }

   private boolean isOrdinaryDynamite(ItemStack stack) {
      if (!stack.isEmpty() && stack.getItem() == Items.TNT) {
         String displayName = stack.getHoverName().getString();
         return !displayName.contains("★") && !displayName.toUpperCase().contains("TIER WHITE");
      } else {
         return false;
      }
   }

   private boolean isCraftingAreaClear(CraftingMenu menu) {
      if (!this.getCarriedStack().isEmpty()) {
         return false;
      }

      for (int gridSlot = 1; gridSlot <= 9; gridSlot++) {
         if (!menu.getSlot(gridSlot).getItem().isEmpty()) {
            return false;
         }
      }

      return true;
   }

   private void openCraftingTable() {
      if (this.useCraftCommandSetting.get()) {
         this.aimingAtCraftingTable = false;
         this.sendSessionChatOrCommand("/craft");
      } else {
         if (this.aimingAtCraftingTable && this.craftingTablePosition != null) {
            this.aimAndOpenCraftingTable(this.craftingTablePosition);
            return;
         }

         BlockPos position = this.findNearestCraftingTable(4);
         if (position != null) {
            if (mc.player.getMainHandItem().getItem() == Items.TNT) {
               mc.player.getInventory().setSelectedSlot((mc.player.getInventory().getSelectedSlot() + 1) % 9);
               return;
            }

            this.aimAndOpenCraftingTable(position);
         }
      }
   }

   public boolean hasFireworkAccessRank() {
      if (mc.level == null) {
         return false;
      }

      Scoreboard scoreboard = mc.level.getScoreboard();
      Objective sidebar = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
      if (sidebar == null) {
         return false;
      }

      for (PlayerScoreEntry scoreEntry : scoreboard.listPlayerScores(sidebar)) {
         if (!scoreEntry.owner().startsWith("#")) {
            PlayerTeam team = scoreboard.getPlayersTeam(scoreEntry.owner());
            if (team != null) {
               String scoreText = PlayerTeam.formatNameForTeam(
                     team, Component.literal(scoreEntry.owner())
                  )
                  .getString();
               if (scoreText.contains("Ранг: ")) {
                  String rankName = scoreText.substring(scoreText.indexOf("Ранг: ") + 6)
                     .replaceAll("[^а-яёА-ЯЁ]+$", "")
                     .trim();
                  if (!rankName.isEmpty()) {
                     return FIREWORK_ACCESS_RANKS.contains(rankName);
                  }
               }
            }
         }
      }

      return false;
   }

   private String getConfiguredSellCountText() {
      return this.appleSellCountSetting.get();
   }


   private int countAllLogs() {
      int count = 0;

      for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
         if (!stack.isEmpty() && this.isLogOrWood(stack.getItem())) {
            count += stack.getCount();
         }
      }

      return count;
   }

   private void recoverMissingFireworkHand() {
      if (mc.level != null) {
         Scoreboard scoreboard = mc.level.getScoreboard();

         for (Objective objective : scoreboard.getObjectives()) {
            String displayName = objective.getDisplayName().getString();
            if (displayName.contains("Анархия-")) {
               this.sendSessionChatOrCommand("/hub");
               break;
            }

            chat("Включи /sbtoggle или выключи NoRender(Таблица)");
         }
      }

      phase = ItemCrafter.Phase.CheckInv;
   }

   @EventHandler
   private void onPlayerUpdate(TickEvent.Pre event) {
      if (this.disableRequested) {
         this.disableRequested = false;
         this.setEnabled(false);
         return;
      }

      if (mc.player != null && mc.level != null) {
         this.tickPhaseTimeout();
         this.consumePendingSignals();
         this.afkTurnController.tick(!this.aimingAtCraftingTable);
         IdleCameraMotion.forOwner(this.name).update(mc.gui.screen() != null && !this.aimingAtCraftingTable && !this.afkTurnController.isActive());
         this.updateBalanceFromSidebar();
         if (!this.tickAutoInvisibility()) {
            if (this.isCraftItemSelected("Опыт")) {
               this.tickExperienceWorkflow();
            } else if (this.isCraftItemSelected("Золотое яблоко")) {
               this.tickGoldenAppleWorkflow();
            } else if (this.isCraftItemSelected("Чарка")) {
               this.tickEnchantedAppleWorkflow();
            } else if (this.isCraftItemSelected("Изумрудный меч")) {
               this.tickEmeraldSwordWorkflow();
            } else if (this.isCraftItemSelected("Таер вайт")) {
               this.tickTierWhiteWorkflow();
            } else {
               this.tickFireworkWorkflow();
            }
         }
      }
   }

   private int findSellConfirmSlot() {
      if (mc.player.containerMenu instanceof ChestMenu menu) {
         int chestSlotCount = menu.slots.size() - 36;
         if (chestSlotCount < 0) {
            chestSlotCount = 0;
         }

         boolean serverPackAccepted = AuctionPrice.serverResourcePackAccepted();
         if (serverPackAccepted) {
            for (int packedSlotIndex = 0; packedSlotIndex < chestSlotCount; packedSlotIndex++) {
               ItemStack packedStack = menu.getSlot(packedSlotIndex).getItem();
               if (!packedStack.isEmpty() && packedStack.getItem() == Items.PAPER) {
                  String packedDisplayName = packedStack.getHoverName().getString();
                  if (packedDisplayName != null && packedDisplayName.contains("Подтвердить")) {
                     return packedSlotIndex;
                  }
               }
            }
         } else {
            for (int vanillaSlotIndex = 0; vanillaSlotIndex < chestSlotCount; vanillaSlotIndex++) {
               ItemStack vanillaStack = menu.getSlot(vanillaSlotIndex).getItem();
               if (!vanillaStack.isEmpty() && vanillaStack.getItem() == Items.DYE.lime()) {
                  String vanillaDisplayName = vanillaStack.getHoverName().getString();
                  if (vanillaDisplayName != null && vanillaDisplayName.contains("Подтвердить")) {
                     return vanillaSlotIndex;
                  }
               }
            }
         }

         return -1;
      } else {
         return -1;
      }
   }

   public boolean areAllFireworksBoosted(Player player) {
      for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
         if (!stack.isEmpty() && stack.getItem() == Items.FIREWORK_ROCKET && getFireworkPower(stack) != 4) {
            return false;
         }
      }

      return true;
   }

   private boolean tickSellMatchingItems(Predicate<ItemStack> itemMatcher, long unitPrice, int sellCount, boolean allowRemainder) {
      AutomationTimingConfig timing = getTimingConfig();
      this.sellItemMatcher = itemMatcher;
      int totalCount = this.countMatchingInventoryItems(itemMatcher);
      switch (this.sgStep) {
         case OPEN:
            boolean fullSellCount;
            int sellStackCount;
            if (this.hasInventoryStackAtLeast(itemMatcher, sellCount)) {
               sellStackCount = sellCount;
               fullSellCount = true;
            } else {
               if (!allowRemainder || totalCount <= 0) {
                  return true;
               }

               sellStackCount = this.getLargestMatchingStackCount(itemMatcher);
               if (sellStackCount < 1) {
                  return true;
               }

               fullSellCount = false;
            }

            if (unitPrice <= 0L) {
               return true;
            } else {
               this.sellStackCount = sellStackCount;
               this.sellTotalPrice = this.roundSellPrice(unitPrice * sellStackCount, fullSellCount);
               if (this.soldNotificationPending) {
                  if (!this.sellTimer.hasElapsed(timing.soldNotificationDelayMillis(this.sellTimer), false)) {
                     return false;
                  }

                  this.soldNotificationPending = false;
               }

               if (this.isThoughtPauseActive()) {
                  return false;
               }

               if (this.actionTimer.hasElapsed(timing.openSellGuiDelayMillis(this.actionTimer), true)) {
                  this.sendSessionChatOrCommand("/ah sellgui " + this.sellTotalPrice);
                  this.sellTimer.reset();
                  this.sgStep = ItemCrafter.SgStep.WAIT_OPEN;
               }

               return false;
            }
         case WAIT_OPEN:
            if (this.sellTimer.hasElapsed(timing.sellOpenTimeoutMillis(), false)) {
               if (mc.gui.screen() != null) {
                  mc.player.closeContainer();
               }

               this.sgStep = ItemCrafter.SgStep.OPEN;
               return false;
            }

            if (this.isSellGuiOpen()) {
               this.sellTimer.reset();
               this.sgStep = ItemCrafter.SgStep.DELAY;
            }

            return false;
         case DELAY:
            if (!this.sellTimer.hasElapsed(timing.afterSellOpenDelayMillis(this.sellTimer), false)) {
               return false;
            } else if (!this.isSellGuiOpen()) {
               this.sgStep = ItemCrafter.SgStep.OPEN;
               return false;
            } else {
               if (this.countEmptyChestSlots() < 1) {
                  mc.player.closeContainer();
                  phase = ItemCrafter.Phase.Perevist;
                  this.sgStep = ItemCrafter.SgStep.OPEN;
                  return false;
               }

               this.sgStep = ItemCrafter.SgStep.PLACE;
               return false;
            }
         case PLACE:
            if (!this.sellTimer.hasElapsed(timing.sellPlaceDelayMillis(this.sellTimer), true)) {
               return false;
            } else if (!this.isSellGuiOpen()) {
               this.sgStep = ItemCrafter.SgStep.OPEN;
               return false;
            } else {
               if (this.placeSellStack(itemMatcher, this.sellStackCount)) {
                  this.splitClickTimer.reset();
                  this.sgStep = ItemCrafter.SgStep.SPLIT;
                  return false;
               }

               this.sgStep = ItemCrafter.SgStep.CONFIRM;
               this.sellTimer.reset();
               return false;
            }
         case SPLIT:
            if (!this.tickSellStackSplit()) {
               return false;
            }

            this.sgStep = ItemCrafter.SgStep.CONFIRM;
            this.sellTimer.reset();
            return false;
         case CONFIRM:
            if (!this.sellTimer.hasElapsed(timing.sellConfirmDelayMillis(this.sellTimer), true)) {
               return false;
            } else if (!this.isSellGuiOpen()) {
               this.sgStep = ItemCrafter.SgStep.OPEN;
               return false;
            } else {
               int confirmSlot = this.findSellConfirmSlot();
               if (confirmSlot == -1) {
                  chat("ItemCrafter: не нашёл бумагу подтверждения");
                  mc.player.closeContainer();
                  this.sgStep = ItemCrafter.SgStep.OPEN;
                  return false;
               }

               mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, confirmSlot, 0, ContainerInput.PICKUP, mc.player);
               this.sgStep = ItemCrafter.SgStep.OPEN;
               this.recordHumanizedAction();
               return false;
            }
         default:
            return false;
      }
   }

   private boolean isSellGuiOpen() {
      if (!(mc.gui.screen() instanceof ContainerScreen)) {
         return false;
      }

      try {
         String screenTitle = mc.gui.screen().getTitle().getString();
         return screenTitle != null && screenTitle.contains("Продажа:");
      } catch (Throwable titleLookupFailure) {
         return false;
      }
   }

   private boolean isCraftingGridEmpty(CraftingMenu menu) {
      for (int gridSlot = 1; gridSlot <= 9; gridSlot++) {
         if (!menu.getSlot(gridSlot).getItem().isEmpty()) {
            return false;
         }
      }

      return true;
   }

   private int getConfiguredSellCount() {
      int sellCount = this.parseDigitsOrZero(this.getConfiguredSellCountText());
      if (sellCount < 1) {
         sellCount = 1;
      }

      if (sellCount > 64) {
         sellCount = 64;
      }

      return sellCount;
   }

   public int findBoostedFireworkSlot(Player player) {
      AbstractContainerMenu menu = player.containerMenu;

      for (int slotIndex = menu.slots.size() - 1; slotIndex >= 0; slotIndex--) {
         ItemStack stack = menu.slots.get(slotIndex).getItem();
         if (!stack.isEmpty() && stack.getItem() == Items.FIREWORK_ROCKET && getFireworkPower(stack) == 4) {
            return slotIndex;
         }
      }

      return -1;
   }

   private double getGoldBlockUnitPriceLimit() {
      long configuredUnitPrice = getTimingConfig().unitPriceLimit("gold_block");
      return configuredUnitPrice > 0L ? configuredUnitPrice : this.getConfiguredUnitPriceLimit("gold_ingot", this.goldStackPriceSetting, 64) * INGOTS_PER_GOLD_BLOCK;
   }

   @Override
   protected void onDisable() {
      if (this.drinkingInvisibility) {
         this.setUsingMainHandItem(false);
         this.drinkingInvisibility = false;
      }
   }

   private boolean shouldCraftPaper() {
      return this.countInventoryItem(Items.GUNPOWDER) < 1 ? false : this.countInventoryItem(Items.PAPER) < 1 && this.hasSugarCaneStackForPaper();
   }

   private Item selectMostAbundantWoodType(boolean planks) {
      Item bestItem = null;
      int bestCount = 0;

      for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
         if (!stack.isEmpty()) {
            Item item = stack.getItem();
            if (planks ? this.isPlank(item) : this.isLogOrWood(item)) {
               int count = this.countInventoryItem(item);
               if (count > bestCount) {
                  bestCount = count;
                  bestItem = item;
               }
            }
         }
      }

      return bestItem;
   }

   private boolean hasConfiguredTargetCount(Player player, Item item, String targetKey) {
      int targetCount = getTimingConfig().targetCount(targetKey, 60);
      int count = 0;

      for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
         if (!stack.isEmpty() && stack.getItem() == item) {
            count += stack.getCount();
            if (count >= targetCount) {
               return true;
            }
         }
      }

      return false;
   }

   private boolean fillIngredientSlots(CraftingMenu menu, int[] inputSlots, Item item) {
      return this.fillIngredientSlots(menu, inputSlots, item, DEFAULT_MAX_INGREDIENT_COUNT);
   }

   private long roundSellPrice(long price, boolean fullStack) {
      AutomationTimingConfig timing = getTimingConfig();
      if (price <= 0L) {
         return 1L;
      }

      if (!timing.humanizationEnabled()) {
         return price;
      }

      long roundIncrement = timing.roundPriceToNearest();
      if (fullStack) {
         if (roundIncrement <= 0L) {
            return price;
         }

         long roundedFullPrice = Math.round((double)price / roundIncrement) * roundIncrement;
         return Math.max(roundIncrement, roundedFullPrice);
      } else {
         if (!timing.alwaysRoundRemainder()) {
            return price;
         }

         long remainderIncrement = timing.remainderRoundTo();
         if (remainderIncrement <= 0L) {
            remainderIncrement = roundIncrement > 0L ? roundIncrement : (price >= LARGE_REMAINDER_PRICE_THRESHOLD ? 1000 : 100);
         }

         long roundedRemainderPrice = price / remainderIncrement * remainderIncrement;
         return roundedRemainderPrice > 0L ? roundedRemainderPrice : price;
      }
   }

   private int findOrdinaryDynamiteIngredientSlot(CraftingMenu menu) {
      for (int slotIndex = 0; slotIndex < menu.slots.size(); slotIndex++) {
         Slot slot = menu.slots.get(slotIndex);
         if (slot.container instanceof Inventory) {
            ItemStack stack = slot.getItem();
            if (this.isOrdinaryDynamite(stack)) {
               return slotIndex;
            }
         }
      }

      return -1;
   }

   private boolean tickAppleGoldBlockConversion(CraftingMenu menu) {
      if (!this.enchantedAppleGoldConversionTimer.hasElapsed(getTimingConfig().craftStepDelayMillis(), false)) {
         return false;
      }

      switch (this.chConvStep) {
         case CHECK:
            if (this.countInventoryItem(Items.APPLE) < 1) {
               return true;
            } else {
               int targetGoldBlockCount = this.getTargetAppleGoldBlockCount();
               int goldBlockCount = this.countInventoryItem(Items.GOLD_BLOCK);
               if (goldBlockCount >= targetGoldBlockCount) {
                  return true;
               } else {
                  if (this.countInventoryItem(Items.GOLD_INGOT) < 9) {
                     return true;
                  }

                  this.chConvStep = ItemCrafter.ChConvStep.PLACE_RECIPE;
                  this.enchantedAppleGoldConversionTimer.reset();
                  return false;
               }
            }
         case PLACE_RECIPE:
            RecipeDisplayId recipe = this.findRecipeForOutput(Items.GOLD_BLOCK);
            if (recipe == null) {
               this.reportMissingRecipe("золотой блок из слитков");
               if (!this.fillIngredientSlots(menu, FULL_GRID_INPUT_SLOTS, Items.GOLD_INGOT)) {
                  this.enchantedAppleGoldConversionTimer.reset();
                  return false;
               }

               this.chConvStep = ItemCrafter.ChConvStep.TAKE_RESULT;
               this.enchantedAppleGoldConversionTimer.reset();
               return false;
            }

            mc.gameMode.handlePlaceRecipe(menu.containerId, recipe, true);
            this.chConvStep = ItemCrafter.ChConvStep.TAKE_RESULT;
            this.enchantedAppleGoldConversionTimer.reset();
            return false;
         case TAKE_RESULT:
            ItemStack carriedStack = this.getCarriedStack();
            if (!carriedStack.isEmpty()) {
               int emptyInventorySlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (emptyInventorySlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, emptyInventorySlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.enchantedAppleGoldConversionTimer.reset();
               return false;
            } else {
               if (menu.getSlot(0).getItem().getItem() == Items.GOLD_BLOCK) {
                  mc.gameMode.handleContainerInput(menu.containerId, 0, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.enchantedAppleGoldConversionTimer.reset();
                  return false;
               }

               this.chConvStep = ItemCrafter.ChConvStep.CLEAR;
               this.enchantedAppleGoldConversionTimer.reset();
               return false;
            }
         case CLEAR:
            for (int clearGridSlot = 1; clearGridSlot <= 9; clearGridSlot++) {
               if (!menu.getSlot(clearGridSlot).getItem().isEmpty()) {
                  mc.gameMode.handleContainerInput(menu.containerId, clearGridSlot, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.enchantedAppleGoldConversionTimer.reset();
                  return false;
               }
            }

            if (this.countInventoryItem(Items.GOLD_BLOCK) >= this.getTargetAppleGoldBlockCount()) {
               this.chConvStep = ItemCrafter.ChConvStep.CHECK;
               return true;
            } else {
               if (this.countInventoryItem(Items.GOLD_INGOT) >= 9) {
                  this.chConvStep = ItemCrafter.ChConvStep.CHECK;
                  this.enchantedAppleGoldConversionTimer.reset();
                  return false;
               }

               this.chConvStep = ItemCrafter.ChConvStep.CHECK;
               return true;
            }
         default:
            return false;
      }
   }

   private boolean shouldSellCraftedItems() {
      if (!this.isCraftItemSelected("Таер вайт") && !this.isCraftItemSelected("Таер блек")) {
         return true;
      }

      return this.sellTierItemsSetting.get();
   }

   private void swapInventoryItemToSelectedHotbar(int inventoryIndex) {
      if (!(mc.player.containerMenu instanceof InventoryMenu)) {
         mc.player.closeContainer();
      } else {
         int selectedHotbarIndex = mc.player.getInventory().getSelectedSlot();
         int menuSlot = this.toInventoryMenuSlot(inventoryIndex);
         if (menuSlot != -1) {
            mc.gameMode
               .handleContainerInput(
                  mc.player.containerMenu.containerId, menuSlot, selectedHotbarIndex, ContainerInput.SWAP, mc.player
               );
            mc.player.closeContainer();
         }
      }
   }

   private void tickTierWhiteWorkflow() {
      switch (phase) {
         case CheckInv:
            int tierWhiteCount = this.countTierWhiteDynamite();
            int dynamiteCount = this.countOrdinaryDynamite();
            int redstoneBlockCount = this.countInventoryItem(Items.REDSTONE_BLOCK);
            int redstoneDustCount = this.countInventoryItem(Items.REDSTONE);
            if (tierWhiteCount >= 1 && this.shouldSellCraftedItems()) {
               phase = ItemCrafter.Phase.Sell;
               return;
            }

            if (dynamiteCount >= 8 && redstoneBlockCount >= 1) {
               phase = ItemCrafter.Phase.Craft;
               return;
            }

            if (dynamiteCount >= 8 && redstoneBlockCount < 1 && redstoneDustCount >= 9) {
               this.twConvert = ItemCrafter.TwConvert.DUST_TO_BLOCK;
               phase = ItemCrafter.Phase.ConvertGold;
               return;
            }

            if (dynamiteCount < 8) {
               this.twBuy = ItemCrafter.TwBuy.DYNAMITE;
               phase = ItemCrafter.Phase.BuyItems;
               return;
            }

            if (redstoneBlockCount < 1 && redstoneDustCount < 9) {
               this.twBuy = ItemCrafter.TwBuy.REDSTONE;
               phase = ItemCrafter.Phase.BuyItems;
               return;
            }

            phase = ItemCrafter.Phase.CheckInv;
            break;
         case BuyItems:
            this.buyTierWhiteIngredients();
            break;
         case Craft:
            if (!(mc.gui.screen() instanceof CraftingScreen)) {
               this.twStep = ItemCrafter.TwStep.CHECK;
               if (this.aimingAtCraftingTable || this.actionTimer.hasElapsed(getTimingConfig().openCraftingTableDelayMillis(), true)) {
                  this.openCraftingTable();
               }

               return;
            }

            CraftingMenu craftMenu = ((CraftingScreen)mc.gui.screen()).getMenu();
            if (this.tickTierWhiteCraft(craftMenu)) {
               mc.player.closeContainer();
               this.twStep = ItemCrafter.TwStep.CHECK;
               phase = this.shouldSellCraftedItems() ? ItemCrafter.Phase.Sell : ItemCrafter.Phase.CheckInv;
            }
            break;
         case ConvertGold:
            if (!(mc.gui.screen() instanceof CraftingScreen)) {
               this.twConvStep = ItemCrafter.TwConvStep.CHECK;
               if (this.aimingAtCraftingTable || this.actionTimer.hasElapsed(getTimingConfig().openCraftingTableDelayMillis(), true)) {
                  this.openCraftingTable();
               }

               return;
            }

            CraftingMenu convertMenu = ((CraftingScreen)mc.gui.screen()).getMenu();
            if (this.tickRedstoneBlockConversion(convertMenu)) {
               this.twConvStep = ItemCrafter.TwConvStep.CHECK;
               if (this.countOrdinaryDynamite() >= 8 && this.countInventoryItem(Items.REDSTONE_BLOCK) >= 1 && this.isCraftingAreaClear(convertMenu)) {
                  this.twStep = ItemCrafter.TwStep.CHECK;
                  phase = ItemCrafter.Phase.Craft;
               } else {
                  mc.player.closeContainer();
                  phase = ItemCrafter.Phase.CheckInv;
               }
            }
            break;
         case FireWorkBoost:
         default:
            phase = ItemCrafter.Phase.CheckInv;
            break;
         case Sell:
            long sellUnitPrice = this.getConfiguredSellUnitPrice(this.tierWhiteSellPriceSetting);
            boolean sellComplete = this.tickSellMatchingItems(this::isTierWhiteDynamite, sellUnitPrice, 64, true);
            if (sellComplete && this.sgStep == ItemCrafter.SgStep.OPEN) {
               phase = ItemCrafter.Phase.CheckInv;
            }
            break;
         case Perevist:
            this.tickStorageRelist();
            break;
         case OZhid:
            this.tickStorageWait();
      }
   }

   private boolean hasNextAuctionPage() {
      if (mc.gui.screen() == null) {
         return false;
      }

      String screenTitle = mc.gui.screen().getTitle().getString();
      Matcher pageMatcher = Pattern.compile("(\\d+)\\s*/\\s*(\\d+)").matcher(screenTitle);
      if (!pageMatcher.find()) {
         return false;
      }

      try {
         int currentPage = Integer.parseInt(pageMatcher.group(1));
         int pageCount = Integer.parseInt(pageMatcher.group(2));
         return currentPage < pageCount;
      } catch (NumberFormatException parseFailure) {
         return false;
      }
   }

   private String chooseHumanizedSearchText(String searchKey, String fallbackText) {
      AutomationTimingConfig timing = getTimingConfig();
      if (timing.humanizationEnabled() && fallbackText != null && !fallbackText.isEmpty()) {
         ThreadLocalRandom random = ThreadLocalRandom.current();
         String searchText = fallbackText;
         if (searchKey != null) {
            List<String> variants = timing.searchVariants(searchKey);
            if (!variants.isEmpty() && random.nextDouble() < timing.searchVariantChance()) {
               searchText = variants.get(random.nextInt(variants.size()));
            }
         }

         if (random.nextDouble() < timing.typoChance()) {
            searchText = transposeSearchTextLetters(searchText);
         }

         return searchText;
      } else {
         return fallbackText;
      }
   }

   private void sendSessionChatOrCommand(String text) {
      if (mc.player != null && mc.player.connection != null) {
         if (text.startsWith("/")) {
            mc.player.connection.sendCommand(text.substring(1));
         } else {
            mc.player.connection.sendChat(text);
         }
      }
   }

   private void tickEmeraldSwordWorkflow() {
      switch (phase) {
         case CheckInv:
            int swordCount = this.countInventoryItem(Items.DIAMOND_SWORD);
            int emeraldCount = this.countInventoryItem(Items.EMERALD);
            int stickCount = this.countInventoryItem(Items.STICK);
            int selectedPlankCount = this.countSelectedWoodType(true);
            int logCount = this.countAllLogs();
            if (swordCount >= 1) {
               phase = ItemCrafter.Phase.Sell;
               return;
            }

            if (emeraldCount >= 2 && stickCount >= 1) {
               phase = ItemCrafter.Phase.Craft;
               this.emeraldSwordBatchCount = 0;
               return;
            }

            if (stickCount < 1 && selectedPlankCount >= 2) {
               this.esConvert = ItemCrafter.EsConvert.PLANKS_TO_STICKS;
               phase = ItemCrafter.Phase.ConvertGold;
               return;
            }

            if (selectedPlankCount < 2 && logCount >= 1) {
               this.esConvert = ItemCrafter.EsConvert.LOGS_TO_PLANKS;
               phase = ItemCrafter.Phase.ConvertGold;
               return;
            }

            if (stickCount < 1 && selectedPlankCount < 2 && logCount < 1) {
               this.esBuy = ItemCrafter.EsBuy.WOOD;
               phase = ItemCrafter.Phase.BuyItems;
               return;
            }

            if (emeraldCount < 2) {
               this.esBuy = ItemCrafter.EsBuy.EMERALD;
               phase = ItemCrafter.Phase.BuyItems;
               return;
            }

            phase = ItemCrafter.Phase.CheckInv;
            break;
         case BuyItems:
            if (this.esBuy == ItemCrafter.EsBuy.EMERALD) {
               this.buyEmeraldsFromShop();
            } else {
               this.buySwordWood();
            }
            break;
         case Craft:
            if (!(mc.gui.screen() instanceof CraftingScreen)) {
               this.esStep = ItemCrafter.EsStep.CHECK;
               if (this.aimingAtCraftingTable || this.actionTimer.hasElapsed(getTimingConfig().openCraftingTableDelayMillis(), true)) {
                  this.openCraftingTable();
               }

               return;
            }

            CraftingMenu craftMenu = ((CraftingScreen)mc.gui.screen()).getMenu();
            if (this.tickEmeraldSwordCraft(craftMenu)) {
               mc.player.closeContainer();
               this.esStep = ItemCrafter.EsStep.CHECK;
               phase = ItemCrafter.Phase.Sell;
            }
            break;
         case ConvertGold:
            if (!(mc.gui.screen() instanceof CraftingScreen)) {
               this.esConvStep = ItemCrafter.EsConvStep.CHECK;
               if (this.aimingAtCraftingTable || this.actionTimer.hasElapsed(getTimingConfig().openCraftingTableDelayMillis(), true)) {
                  this.openCraftingTable();
               }

               return;
            }

            CraftingMenu convertMenu = ((CraftingScreen)mc.gui.screen()).getMenu();
            if (this.tickWoodConversion(convertMenu)) {
               this.esConvStep = ItemCrafter.EsConvStep.CHECK;
               if (!this.isCraftingAreaClear(convertMenu)) {
                  return;
               }

               if (this.countInventoryItem(Items.EMERALD) >= 2 && this.countInventoryItem(Items.STICK) >= 1) {
                  this.esStep = ItemCrafter.EsStep.CHECK;
                  this.emeraldSwordBatchCount = 0;
                  phase = ItemCrafter.Phase.Craft;
               } else if (this.countInventoryItem(Items.STICK) < 1 && this.countSelectedWoodType(true) >= 2) {
                  this.esConvert = ItemCrafter.EsConvert.PLANKS_TO_STICKS;
                  phase = ItemCrafter.Phase.ConvertGold;
               } else if (this.countSelectedWoodType(true) < 2 && this.countAllLogs() >= 1) {
                  this.esConvert = ItemCrafter.EsConvert.LOGS_TO_PLANKS;
                  phase = ItemCrafter.Phase.ConvertGold;
               } else {
                  mc.player.closeContainer();
                  phase = ItemCrafter.Phase.CheckInv;
               }
            }
            break;
         case FireWorkBoost:
         default:
            phase = ItemCrafter.Phase.CheckInv;
            break;
         case Sell:
            long sellUnitPrice = this.getConfiguredSellUnitPrice(this.emeraldSwordSellPriceSetting);
            boolean sellComplete = this.tickSellItem(Items.DIAMOND_SWORD, sellUnitPrice, 64, true);
            if (sellComplete && this.sgStep == ItemCrafter.SgStep.OPEN) {
               phase = ItemCrafter.Phase.CheckInv;
            }
            break;
         case Perevist:
            this.tickStorageRelist();
            break;
         case OZhid:
            this.tickStorageWait();
      }
   }

   private boolean fillIngredientSlot(CraftingMenu menu, int inputSlot, Item item, int targetCount) {
      ItemStack gridStack = menu.getSlot(inputSlot).getItem();
      if (!gridStack.isEmpty() && gridStack.getItem() != item) {
         return true;
      }

      int gridCount = gridStack.isEmpty() ? 0 : gridStack.getCount();
      ItemStack carriedStack = this.getCarriedStack();
      if (gridCount >= targetCount) {
         if (!carriedStack.isEmpty() && carriedStack.getItem() == item) {
            this.returnCarriedStack(menu, carriedStack);
            return false;
         } else {
            return true;
         }
      } else {
         if (!carriedStack.isEmpty() && carriedStack.getItem() == item) {
            mc.gameMode.handleContainerInput(menu.containerId, inputSlot, 1, ContainerInput.PICKUP, mc.player);
            return false;
         }

         if (!carriedStack.isEmpty()) {
            this.returnCarriedStack(menu, carriedStack);
            return false;
         }

         int inventorySlot = this.findLargestInventoryIngredientSlot(menu, item);
         if (inventorySlot == -1) {
            return true;
         }

         mc.gameMode.handleContainerInput(menu.containerId, inventorySlot, 0, ContainerInput.PICKUP, mc.player);
         return false;
      }
   }

   private void confirmSuspiciousPrice(AutomationTimingConfig timing) {
      if (mc.gui.screen() instanceof ContainerScreen && mc.gui.screen().getTitle().getString().contains("Подозрительная цена")) {
         AbstractContainerMenu menu = mc.player.containerMenu;
         if (menu != null && !menu.slots.isEmpty()) {
            if (menu.containerId != this.suspiciousPriceContainerId) {
               long confirmDelayMillis = timing.suspiciousPriceDelayMillis(this.suspiciousPriceTimer);
               if (confirmDelayMillis <= 0L || this.suspiciousPriceTimer.hasElapsed(confirmDelayMillis, false)) {
                  if (menu.getSlot(0).getItem().getItem() == Items.STAINED_GLASS_PANE.lime()) {
                     mc.gameMode.handleContainerInput(menu.containerId, 1, 0, ContainerInput.PICKUP, mc.player);
                     this.suspiciousPriceContainerId = menu.containerId;
                  }
               }
            }
         }
      } else {
         this.suspiciousPriceContainerId = -1;
         this.suspiciousPriceTimer.reset();
      }
   }

   private boolean tickFireworkCraft(CraftingMenu menu) {
      if (!this.fireworkCraftTimer.hasElapsed(getTimingConfig().craftStepDelayMillis(), false)) {
         return false;
      }

      ItemStack carriedStack = this.getCarriedStack();
      switch (this.craftStep) {
         case CHECK:
            if (!this.isCraftingGridEmpty(menu)) {
               this.craftStep = ItemCrafter.CraftStep.CLEAR_GRID;
               return false;
            } else if (!carriedStack.isEmpty()) {
               int emptyInventorySlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (emptyInventorySlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, emptyInventorySlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.fireworkCraftTimer.reset();
               return false;
            } else if (this.shouldCraftPaper()) {
               this.craftingPaper = true;
               this.craftStep = ItemCrafter.CraftStep.TAKE_INGREDIENT;
               this.fireworkIngredient = Items.SUGAR_CANE;
               this.fireworkCraftTimer.reset();
               return false;
            } else {
               if (this.hasFireworkIngredients()) {
                  this.craftingPaper = false;
                  this.craftStep = ItemCrafter.CraftStep.TAKE_INGREDIENT;
                  this.fireworkIngredient = Items.PAPER;
                  this.fireworkIngredientSlot = 1;
                  this.fireworkCraftTimer.reset();
                  return false;
               }

               return true;
            }
         case TAKE_INGREDIENT:
            int ingredientInventorySlot;
            if (this.craftingPaper) {
               ingredientInventorySlot = this.findLargestSugarCaneIngredientSlot(menu);
            } else {
               ingredientInventorySlot = this.findFirstInventoryIngredientSlot(menu, this.fireworkIngredient);
            }

            if (ingredientInventorySlot == -1) {
               this.craftStep = ItemCrafter.CraftStep.CHECK;
               this.fireworkCraftTimer.reset();
               return false;
            }

            mc.gameMode.handleContainerInput(menu.containerId, ingredientInventorySlot, 0, ContainerInput.PICKUP, mc.player);
            this.craftStep = this.craftingPaper ? ItemCrafter.CraftStep.DRAG_PAPER : ItemCrafter.CraftStep.PLACE_INGREDIENT;
            this.fireworkCraftTimer.reset();
            return false;
         case PLACE_INGREDIENT:
            if (!carriedStack.isEmpty()) {
               if (carriedStack.getItem() != this.fireworkIngredient) {
                  this.returnCarriedStack(menu, carriedStack);
                  this.fireworkCraftTimer.reset();
                  return false;
               }

               mc.gameMode.handleContainerInput(menu.containerId, this.fireworkIngredientSlot, 0, ContainerInput.PICKUP, mc.player);
               this.fireworkCraftTimer.reset();
               return false;
            } else if (this.fireworkIngredient == Items.PAPER && this.hasCraftingGridItem(menu, Items.PAPER)) {
               this.fireworkIngredient = Items.GUNPOWDER;
               this.fireworkIngredientSlot = 2;
               this.craftStep = ItemCrafter.CraftStep.TAKE_INGREDIENT;
               this.fireworkCraftTimer.reset();
               return false;
            } else {
               if (this.fireworkIngredient == Items.GUNPOWDER && this.hasCraftingGridItem(menu, Items.GUNPOWDER)) {
                  this.craftStep = ItemCrafter.CraftStep.TAKE_RESULT;
                  this.fireworkCraftTimer.reset();
                  return false;
               }

               return false;
            }
         case DRAG_PAPER:
            if (!carriedStack.isEmpty() && carriedStack.getItem() == Items.SUGAR_CANE) {
               mc.gameMode.handleContainerInput(menu.containerId, -999, 0, ContainerInput.QUICK_CRAFT, mc.player);
               mc.gameMode.handleContainerInput(menu.containerId, 1, 1, ContainerInput.QUICK_CRAFT, mc.player);
               mc.gameMode.handleContainerInput(menu.containerId, 2, 1, ContainerInput.QUICK_CRAFT, mc.player);
               mc.gameMode.handleContainerInput(menu.containerId, 3, 1, ContainerInput.QUICK_CRAFT, mc.player);
               mc.gameMode.handleContainerInput(menu.containerId, -999, 2, ContainerInput.QUICK_CRAFT, mc.player);
               this.craftStep = ItemCrafter.CraftStep.RETURN_CURSOR;
               this.fireworkCraftTimer.reset();
               return false;
            }

            this.craftStep = ItemCrafter.CraftStep.TAKE_RESULT;
            this.fireworkCraftTimer.reset();
            return false;
         case TAKE_RESULT:
            Item resultItem = this.craftingPaper ? Items.PAPER : Items.FIREWORK_ROCKET;
            if (menu.getSlot(0).getItem().getItem() == resultItem) {
               mc.gameMode.handleContainerInput(menu.containerId, 0, 0, ContainerInput.QUICK_MOVE, mc.player);
               this.fireworkCraftTimer.reset();
               return false;
            }

            this.craftStep = ItemCrafter.CraftStep.CLEAR_GRID;
            this.fireworkCraftTimer.reset();
            return false;
         case RETURN_CURSOR:
            if (!carriedStack.isEmpty()) {
               int returnInventorySlot = this.findEmptyInventoryMenuSlot((AbstractContainerMenu)menu);
               if (returnInventorySlot != -1) {
                  mc.gameMode.handleContainerInput(menu.containerId, returnInventorySlot, 0, ContainerInput.PICKUP, mc.player);
               }

               this.fireworkCraftTimer.reset();
               return false;
            }

            this.craftStep = ItemCrafter.CraftStep.TAKE_RESULT;
            this.fireworkCraftTimer.reset();
            return false;
         case CLEAR_GRID:
            for (int clearGridSlot = 1; clearGridSlot <= 9; clearGridSlot++) {
               if (!menu.getSlot(clearGridSlot).getItem().isEmpty()) {
                  mc.gameMode.handleContainerInput(menu.containerId, clearGridSlot, 0, ContainerInput.QUICK_MOVE, mc.player);
                  this.fireworkCraftTimer.reset();
                  return false;
               }
            }

            this.craftStep = ItemCrafter.CraftStep.CHECK;
            this.fireworkCraftTimer.reset();
            return false;
         default:
            return false;
      }
   }

   private static long monotonicMillis() {
      return System.nanoTime() / NANOS_PER_MILLISECOND;
   }

   private boolean isTierWhiteDynamite(ItemStack stack) {
      return !stack.isEmpty() && stack.getItem() == Items.TNT
         ? stack.getHoverName().getString().toUpperCase().contains("TIER WHITE")
         : false;
   }

   private int countMatchingInventoryItems(Predicate<ItemStack> itemMatcher) {
      int count = 0;

      for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
         if (!stack.isEmpty() && itemMatcher.test(stack)) {
            count += stack.getCount();
         }
      }

      return count;
   }

   private double getConfiguredUnitPriceLimit(String itemKey, TextSetting priceSetting, int stackSize) {
      long configuredUnitPrice = getTimingConfig().unitPriceLimit(itemKey);
      return configuredUnitPrice > 0L ? configuredUnitPrice : (double)this.parseDigitsOrZero(priceSetting.get()) / stackSize;
   }

   private int countCraftingGridItem(CraftingMenu menu, Item item) {
      int count = 0;

      for (int gridSlot = 1; gridSlot <= 9; gridSlot++) {
         ItemStack stack = menu.getSlot(gridSlot).getItem();
         if (!stack.isEmpty() && stack.getItem() == item) {
            count += stack.getCount();
         }
      }

      return count;
   }

   private static final class BuyPlan {
      final String searchKey;
      final String searchText;
      final String expectedTitle;
      final Predicate<ItemStack> itemMatcher;
      final double maxUnitPrice;
      final boolean complete;
      final int remainingCount;

      BuyPlan(
         String searchKey,
         String searchText,
         String expectedTitle,
         Predicate<ItemStack> itemMatcher,
         double maxUnitPrice,
         boolean complete,
         int remainingCount
      ) {
         this.searchKey = searchKey;
         this.searchText = searchText;
         this.expectedTitle = expectedTitle;
         this.itemMatcher = itemMatcher;
         this.maxUnitPrice = maxUnitPrice;
         this.complete = complete;
         this.remainingCount = Math.max(0, remainingCount);
      }
   }

   private enum ChBuy {
      GOLD_INGOT,
      APPLE,
      GOLD_BLOCK;
   }

   private enum ChConvStep {
      CHECK,
      PLACE_RECIPE,
      TAKE_RESULT,
      CLEAR;
   }

   private enum ChStep {
      CHECK,
      PLACE_RECIPE,
      TAKE_RESULT,
      CLEAR;
   }

   private enum ConvStep {
      CHECK,
      PLACE_RECIPE,
      HAND_TAKE,
      HAND_PUT,
      TAKE_RESULT,
      CLEAR;
   }

   private enum CraftStep {
      CHECK,
      TAKE_INGREDIENT,
      PLACE_INGREDIENT,
      DRAG_PAPER,
      TAKE_RESULT,
      RETURN_CURSOR,
      CLEAR_GRID;
   }

   private enum DbStep {
      CHECK,
      PLACE_RECIPE,
      TAKE_RESULT,
      CLEAR;
   }

   private enum EsBuy {
      WOOD,
      EMERALD;
   }

   private enum EsConvStep {
      CHECK,
      PLACE_RECIPE,
      TAKE_RESULT,
      CLEAR;
   }

   private enum EsConvert {
      LOGS_TO_PLANKS,
      PLANKS_TO_STICKS;
   }

   private enum EsShopStep {
      OPEN,
      SELECT_SHOP,
      BUY_EMERALD,
      DONE;
   }

   private enum EsStep {
      CHECK,
      PLACE_RECIPE,
      TAKE_RESULT,
      CLEAR;
   }

   private enum ExpBuy {
      DIAMOND,
      GOLD_INGOT,
      GOLD_BLOCK;
   }

   private enum ExpConvert {
      BLOCK_TO_INGOT,
      INGOT_TO_NUGGET,
      DIAMOND_BLOCK_TO_DIAMOND;
   }

   private enum ExpStep {
      CHECK,
      PLACE_RECIPE,
      TAKE_RESULT,
      CLEAR;
   }

   private enum GaBuy {
      GOLD_INGOT,
      APPLE,
      GOLD_BLOCK;
   }

   private enum GaStep {
      CHECK,
      PLACE_RECIPE,
      TAKE_RESULT,
      CLEAR;
   }

   private enum GbStep {
      CHECK,
      PLACE_RECIPE,
      TAKE_RESULT,
      CLEAR;
   }

   public enum Phase {
      CheckInv,
      BuyItems,
      Craft,
      ConvertGold,
      FireWorkBoost,
      Sell,
      Perevist,
      OZhid;
   }

   private enum SgStep {
      OPEN,
      WAIT_OPEN,
      DELAY,
      PLACE,
      SPLIT,
      CONFIRM;
   }

   private static final class Signals {
      volatile boolean itemSold;
      volatile boolean storageFull;
      volatile boolean fireworkMissingFromHand;
      volatile boolean afkRejected;
   }


   private enum TwBuy {
      DYNAMITE,
      REDSTONE;
   }

   private enum TwConvStep {
      CHECK,
      PLACE_RECIPE,
      TAKE_RESULT,
      CLEAR;
   }

   private enum TwConvert {
      DUST_TO_BLOCK;
   }

   private enum TwStep {
      CHECK,
      PLACE_DYNAMITE,
      PLACE_REDSTONE,
      TAKE_RESULT,
      CLEAR;
   }
}
