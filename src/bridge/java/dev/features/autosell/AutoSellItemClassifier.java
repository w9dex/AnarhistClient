package dev.features.autosell;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

public class AutoSellItemClassifier {

   private static TargetResult classifySpecialPickaxe(ItemStack stack) {
      if (loreContains(stack, "Может добыть спавнер,")) {
         return result(stack, "Божье касание");
      } else {
         return loreContains(stack, "Может разрушить бедрок,") ? result(stack, "Мощный удар") : null;
      }
   }

   private static TargetResult classifyMysteryCampfire(ItemStack stack) {
      if (!loreContains(stack, "При помощи этого предмета")) {
         return null;
      } else {
         String componentsText = componentsDescription(stack);
         if (componentsText == null) {
            return null;
         } else {
            String displayName = stack.getDisplayName().getString();
            if (componentsText.contains("Обычный")) {
               return result(stack, "Обычный мист");
            } else if (!displayName.contains("Богатый") && componentsText.contains("Богатый")) {
               return result(stack, "Богатый мист");
            } else {
               return !displayName.contains("Легендарный") && componentsText.contains("Легендарный")
                  ? result(stack, "Легендарный мист")
                  : null;
            }
         }
      }
   }

   private static TargetResult classifySkinVoucher(ItemStack stack) {
      if (loreContains(stack, "и получаете Неизбежный скин взамен")) {
         return result(stack, "Неизбежный скин");
      } else {
         return loreContains(stack, "и получаете Драконий скин взамен") ? result(stack, "Драконий скин") : null;
      }
   }

   private static boolean matchesAssassinPotion(PotionContents contents) {
      boolean strengthFour = false;
      boolean speedThree = false;
      boolean haste = false;
      boolean harmTwo = false;

      for (MobEffectInstance effect : contents.customEffects()) {
         MobEffect effectType = effect.getEffect().value();
         if (effectType == MobEffects.STRENGTH.value() && effect.getAmplifier() == 3) {
            strengthFour = true;
         }

         if (effectType == MobEffects.SPEED.value() && effect.getAmplifier() == 2) {
            speedThree = true;
         }

         if (effectType == MobEffects.HASTE.value()) {
            haste = true;
         }

         if (effectType == MobEffects.INSTANT_DAMAGE.value() && effect.getAmplifier() == 1) {
            harmTwo = true;
         }
      }

      return strengthFour && speedThree && haste && harmTwo;
   }

   private static TargetResult classifyChestplate(ItemStack stack) {
      ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
      if (enchantments == null) {
         return null;
      } else {
         int thorns = Rules.enchantmentLevel(stack, Enchantments.THORNS);
         boolean crusher = Rules.enchantmentLevel(stack, Enchantments.UNBREAKING) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.PROJECTILE_PROTECTION) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.BLAST_PROTECTION) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.PROTECTION) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1
            && Rules.enchantmentLevel(stack, Enchantments.FIRE_PROTECTION) >= 5
            && (thorns == 0 || thorns >= 3);
         if (crusher) {
            return result(stack, "Нагрудник Крушителя");
         } else if (Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1
            && Rules.enchantmentLevel(stack, Enchantments.PROTECTION) == 5) {
            return result(stack, "Нагрудник защита 5,починка");
         } else {
            return Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1
                  && Rules.enchantmentLevel(stack, Enchantments.PROTECTION) == 4
               ? result(stack, "Нагрудник защита 4,починка")
               : null;
         }
      }
   }

   private static TargetResult classifyMace(ItemStack stack) {
      ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
      if (enchantments == null) {
         return null;
      }

      boolean crusher = Rules.enchantmentLevel(stack, Enchantments.SHARPNESS) >= 7
         && Rules.enchantmentLevel(stack, Enchantments.SMITE) >= 7
         && Rules.enchantmentLevel(stack, Enchantments.LOOTING) >= 5
         && Rules.enchantmentLevel(stack, Enchantments.DENSITY) >= 5
         && Rules.enchantmentLevel(stack, Enchantments.UNBREAKING) >= 5
         && Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1
         && Rules.hasLoreText(stack, "Яд III")
         && Rules.hasLoreText(stack, "Детекция III")
         && Rules.hasLoreText(stack, "Вампиризм II");
      return !crusher ? null : result(stack, "Булава Крушителя");
   }

   private static TargetResult classifySplashPotion(ItemStack stack) {
      PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
      if (contents == null) {
         return null;
      } else if (matchesAssassinPotion(contents)) {
         return result(stack, "Зелье Ассасина");
      } else if (matchesPaladinPotion(contents)) {
         return result(stack, "Зелье Палладина");
      } else if (matchesSleepingPotion(contents)) {
         return result(stack, "Снотворное");
      } else {
         return matchesHolyWater(contents) ? result(stack, "Святая вода") : null;
      }
   }

   public static TargetResult classify(ItemStack stack) {
      if (stack != null && !stack.isEmpty()) {
         if (stack.getItem() == Items.PLAYER_HEAD) {
            return classifySphere(stack);
         }

         if (stack.getItem() == Items.TOTEM_OF_UNDYING) {
            return classifyTalisman(stack);
         }

         if (stack.getItem() == Items.NETHERITE_BOOTS) {
            return classifyBoots(stack);
         }

         if (stack.getItem() == Items.NETHERITE_LEGGINGS) {
            return classifyLeggings(stack);
         }

         if (stack.getItem() == Items.NETHERITE_CHESTPLATE) {
            return classifyChestplate(stack);
         }

         if (stack.getItem() == Items.NETHERITE_HELMET) {
            return classifyHelmet(stack);
         }

         if (stack.getItem() == Items.MACE) {
            return classifyMace(stack);
         }

         if (stack.getItem() == Items.NETHERITE_SWORD) {
            return classifySword(stack);
         }

         if (stack.getItem() == Items.TRIDENT) {
            return classifyTrident(stack);
         }

         if (stack.getItem() == Items.CROSSBOW) {
            return classifyCrossbow(stack);
         }

         if (stack.getItem() == Items.NETHERITE_PICKAXE) {
            return classifyPickaxe(stack);
         }

         if (stack.getItem() == Items.SPLASH_POTION) {
            return classifySplashPotion(stack);
         }

         if (stack.getItem() == Items.CAMPFIRE) {
            return classifyMysteryCampfire(stack);
         }

         if (stack.getItem() == Items.PAPER) {
            return classifySkinVoucher(stack);
         }

         if (stack.getItem() == Items.TRIPWIRE_HOOK) {
            return classifyLockpick(stack);
         }

         if (stack.getItem() == Items.TRIAL_KEY) {
            return classifyCaseKey(stack);
         }

         if (stack.getItem() == Items.OMINOUS_TRIAL_KEY) {
            return result(stack, "Зловещий ключ");
         }

         if (stack.getItem() == Items.JIGSAW && loreContains(stack, "Каст: Нанесение урона")) {
            return result(stack, "Блок Дамагер");
         }

         if (stack.getItem() == Items.STRUCTURE_BLOCK && loreContains(stack, "Прогружает чанк, в котором")) {
            return result(stack, "Блок Чанкер");
         }

         if (stack.getItem() == Items.GOLDEN_PICKAXE) {
            return classifySpecialPickaxe(stack);
         }

         if (stack.getItem() == Items.DRAGON_HEAD) {
            return result(stack, "Голова дракона");
         }

         if (stack.getItem() == Items.PIGLIN_HEAD) {
            return result(stack, "Голова пиглина");
         }

         if (stack.getItem() == Items.SPAWNER) {
            return result(stack, "Рассадник монстров");
         }

         if (stack.getItem() == Items.WITHER_SKELETON_SKULL) {
            return result(stack, "Череп визер-скелета");
         }

         if (stack.getItem() == Items.BEACON) {
            return result(stack, "Маяк");
         }

         if (stack.getItem() == Items.TNT) {
            return classifyTnt(stack);
         }

         if (stack.getItem() == Items.ENCHANTED_GOLDEN_APPLE) {
            return result(stack, "Зачарованное золотое яб");
         }

         if (stack.getItem() == Items.GOLDEN_APPLE && !loreContains(stack, "Доступ к /heal")) {
            return result(stack, "Золотое яблоко");
         }

         if (stack.getItem() == Items.SOUL_LANTERN && loreContains(stack, "Обменяй души на ценные")) {
            return result(stack, "Проклятая душа");
         }

         if (stack.getItem() == Items.PHANTOM_MEMBRANE && loreContains(stack, "Каст: Божественная аура")) {
            return result(stack, "Божья аура");
         }

         if (stack.getItem() == Items.SNOWBALL && loreContains(stack, "Каст: Ледяная сфера")) {
            return result(stack, "Снежок заморозка");
         }

         if (stack.getItem() == Items.NETHERITE_INGOT) {
            return result(stack, "Незеритовый слиток");
         }

         if (stack.getItem() == Items.NETHERITE_SCRAP) {
            return classifyTrapScrap(stack);
         }

         if (stack.getItem() == Items.ANCIENT_DEBRIS) {
            return result(stack, "Древние обломки");
         }

         if (stack.getItem() == Items.EMERALD_ORE) {
            return result(stack, "Изумрудная руда");
         }

         if (stack.getItem() == Items.GOLD_BLOCK) {
            return result(stack, "Золотой блок");
         }

         if (stack.getItem() == Items.ELYTRA && stack.has(DataComponents.UNBREAKABLE)) {
            return result(stack, "Нерушимые элитры");
         }

         if (stack.getItem() == Items.ENCHANTED_BOOK) {
            String componentsText = componentsDescription(stack);
            if (componentsText != null && componentsText.contains("minecraft:mending")) {
               return result(stack, "Книга починка");
            }
         }

         if (stack.getItem() == Items.IRON_NUGGET && loreContains(stack, "Это валюта для покупки")) {
            return result(stack, "Серебро");
         } else if (stack.getItem() == Items.ENDERMAN_SPAWN_EGG) {
            return result(stack, "Яйцо призыва эндермена");
         } else if (stack.getItem() == Items.WARDEN_SPAWN_EGG) {
            return result(stack, "Яйцо призыва хранителя");
         } else if (stack.getItem() == Items.END_PORTAL_FRAME && loreContains(stack, "портал в преисподнюю,")) {
            return result(stack, "Алтарь Нежити");
         } else if (stack.getItem() == Items.CHAIN_COMMAND_BLOCK) {
            return result(stack, "Регион 25x25");
         } else if (stack.getItem() == Items.REDSTONE_TORCH && loreContains(stack, "сигнал в воздух для")) {
            return result(stack, "АирДроп");
         } else if (stack.getItem() == Items.FEATHER && loreContains(stack, "Доступ к /fly")) {
            return result(stack, "Модификатор полёта");
         } else if (stack.getItem() == Items.AMETHYST_SHARD && loreContains(stack, "Доступ к /fix")) {
            return result(stack, "Модификатор починки");
         } else if (stack.getItem() == Items.GUARDIAN_SPAWN_EGG) {
            return result(stack, "Яйцо призыва стража");
         } else if (stack.getItem() == Items.BREEZE_SPAWN_EGG) {
            return result(stack, "Яйцо призыва вихря");
         } else if (stack.getItem() == Items.VILLAGER_SPAWN_EGG) {
            return result(stack, "Яйцо призыва крестьянина");
         } else {
            return stack.getItem() == Items.ZOMBIE_VILLAGER_SPAWN_EGG ? result(stack, "Яйцо призыва зомби-крестьянина") : null;
         }
      } else {
         return null;
      }
   }

   private static TargetResult classifyHelmet(ItemStack stack) {
      ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
      if (enchantments == null) {
         return null;
      } else {
         int thorns = Rules.enchantmentLevel(stack, Enchantments.THORNS);
         boolean crusher = Rules.enchantmentLevel(stack, Enchantments.UNBREAKING) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.PROJECTILE_PROTECTION) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.BLAST_PROTECTION) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.PROTECTION) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1
            && Rules.enchantmentLevel(stack, Enchantments.FIRE_PROTECTION) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.RESPIRATION) >= 3
            && Rules.enchantmentLevel(stack, Enchantments.AQUA_AFFINITY) >= 1
            && (thorns == 0 || thorns >= 3);
         if (crusher) {
            return result(stack, "Шлем Крушителя");
         } else if (Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1
            && Rules.enchantmentLevel(stack, Enchantments.PROTECTION) == 5) {
            return result(stack, "Шлем защита 5,починка");
         } else {
            return Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1
                  && Rules.enchantmentLevel(stack, Enchantments.PROTECTION) == 4
               ? result(stack, "Шлем защита 4,починка")
               : null;
         }
      }
   }

   private static TargetResult classifySword(ItemStack stack) {
      TargetResult crusherResult = classifyCrusherSword(stack);
      if (crusherResult != null) {
         return crusherResult;
      } else {
         ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
         if (enchantments == null) {
            return null;
         } else if (Rules.enchantmentLevel(stack, Enchantments.SHARPNESS) != 7) {
            return null;
         } else {
            ItemLore lore = stack.get(DataComponents.LORE);
            if (lore == null) {
               return null;
            } else {
               return Rules.hasCrusherSwordLore(stack) ? null : result(stack, "Незеритовый меч");
            }
         }
      }
   }

   private static TargetResult classifyTrapScrap(ItemStack stack) {
      return loreContains(stack, "Каст: Нерушимая клетка") ? result(stack, "Трапка") : null;
   }

   private static TargetResult classifyCrossbow(ItemStack stack) {
      ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
      ItemLore lore = stack.get(DataComponents.LORE);
      if (enchantments != null && lore != null) {
         boolean crusher = Rules.enchantmentLevel(stack, Enchantments.PIERCING) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.MULTISHOT) >= 1
            && Rules.enchantmentLevel(stack, Enchantments.UNBREAKING) >= 3
            && Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1
            && Rules.enchantmentLevel(stack, Enchantments.QUICK_CHARGE) >= 3;
         return !crusher ? null : result(stack, "Арбалет Крушителя");
      } else {
         return null;
      }
   }

   private static TargetResult classifyLeggings(ItemStack stack) {
      ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
      if (enchantments == null) {
         return null;
      } else {
         int thorns = Rules.enchantmentLevel(stack, Enchantments.THORNS);
         boolean crusher = Rules.enchantmentLevel(stack, Enchantments.BLAST_PROTECTION) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.PROTECTION) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.FIRE_PROTECTION) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.PROJECTILE_PROTECTION) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.UNBREAKING) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1
            && (thorns == 0 || thorns >= 3);
         if (crusher) {
            return result(stack, "Штаны Крушителя");
         } else if (Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1
            && Rules.enchantmentLevel(stack, Enchantments.PROTECTION) == 5) {
            return result(stack, "Поножи защита 5,починка");
         } else {
            return Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1
                  && Rules.enchantmentLevel(stack, Enchantments.PROTECTION) == 4
               ? result(stack, "Поножи защита 4,починка")
               : null;
         }
      }
   }

   private static TargetResult classifyTrident(ItemStack stack) {
      ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
      ItemLore lore = stack.get(DataComponents.LORE);
      if (enchantments != null && lore != null) {
         boolean crusher = Rules.enchantmentLevel(stack, Enchantments.IMPALING) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.UNBREAKING) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.LOYALTY) >= 3
            && Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1
            && Rules.enchantmentLevel(stack, Enchantments.CHANNELING) >= 1
            && Rules.enchantmentLevel(stack, Enchantments.FIRE_ASPECT) >= 2
            && Rules.enchantmentLevel(stack, Enchantments.SHARPNESS) >= 7;
         return !crusher ? null : result(stack, "Трезубец Крушителя");
      } else {
         return null;
      }
   }

   private static boolean matchesPaladinPotion(PotionContents contents) {
      boolean resistance = false;
      boolean fireResistance = false;
      boolean healthBoostThree = false;
      boolean invisibility = false;

      for (MobEffectInstance effect : contents.customEffects()) {
         MobEffect effectType = effect.getEffect().value();
         if (effectType == MobEffects.RESISTANCE.value()) {
            resistance = true;
         }

         if (effectType == MobEffects.FIRE_RESISTANCE.value()) {
            fireResistance = true;
         }

         if (effectType == MobEffects.HEALTH_BOOST.value() && effect.getAmplifier() >= 2) {
            healthBoostThree = true;
         }

         if (effectType == MobEffects.INVISIBILITY.value()) {
            invisibility = true;
         }
      }

      return resistance && fireResistance && healthBoostThree && invisibility;
   }

   private static TargetResult classifyTalisman(ItemStack stack) {
      if (loreContains(stack, "Легендарный символ.")) {
         return result(stack, "Талисман Крушителя");
      } else if (loreContains(stack, "Несёт строгий приговор,")) {
         return result(stack, "Талисман Карателя");
      } else if (loreContains(stack, "не знает покоя,")) {
         return result(stack, "Талисман Вихря");
      } else if (loreContains(stack, "Тиран подавляет слабых.")) {
         return result(stack, "Талисман Тирана");
      } else if (loreContains(stack, "Раздор жаждет хаоса,")) {
         return result(stack, "Талисман Раздора");
      } else if (loreContains(stack, "Печать разжигает ярость,")) {
         return result(stack, "Талисман Демона");
      } else if (loreContains(stack, "Чистая, дикая агрессия.")) {
         return result(stack, "Талисман Ярости");
      } else {
         return loreContains(stack, "Мрак сгущается рядом,") ? result(stack, "Талисман Мрака") : null;
      }
   }

   private static boolean loreContains(ItemStack stack, String text) {
      return Rules.hasCachedLoreText(stack, text);
   }

   private static boolean matchesHolyWater(PotionContents contents) {
      boolean regenerationTwo = false;
      boolean invisibilityTwo = false;
      boolean healingTwo = false;

      for (MobEffectInstance effect : contents.customEffects()) {
         MobEffect effectType = effect.getEffect().value();
         if (effectType == MobEffects.REGENERATION.value() && effect.getAmplifier() >= 1) {
            regenerationTwo = true;
         }

         if (effectType == MobEffects.INVISIBILITY.value() && effect.getAmplifier() >= 1) {
            invisibilityTwo = true;
         }

         if (effectType == MobEffects.INSTANT_HEALTH.value() && effect.getAmplifier() >= 1) {
            healingTwo = true;
         }
      }

      return regenerationTwo && invisibilityTwo && healingTwo;
   }

   private static TargetResult classifyPickaxe(ItemStack stack) {
      ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
      ItemLore lore = stack.get(DataComponents.LORE);
      if (enchantments != null && lore != null) {
         boolean crusherEnchantments = Rules.enchantmentLevel(stack, Enchantments.EFFICIENCY) >= 10
            && Rules.enchantmentLevel(stack, Enchantments.FORTUNE) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.UNBREAKING) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1;
         if (!crusherEnchantments) {
            return null;
         }

         String componentsText = componentsDescription(stack);
         if (componentsText == null) {
            return null;
         }

         boolean customEnchantments = componentsText.contains("Бульдозер II")
            && componentsText.contains("Опытный III")
            && componentsText.contains("Магнит")
            && componentsText.contains("Авто-Плавка")
            && componentsText.contains("Паутина")
            && componentsText.contains("Пингер");
         return !customEnchantments ? null : result(stack, "Кирка Крушителя");
      } else {
         return null;
      }
   }

   private static TargetResult classifySphere(ItemStack stack) {
      if (loreContains(stack, "Дух Ареса пылает внутри,")) {
         return result(stack, "Сфера Ареса");
      } else if (loreContains(stack, "Звериная дикая мощь")) {
         return result(stack, "Сфера Бестии");
      } else if (loreContains(stack, "Холод Эриды вечен,")) {
         return result(stack, "Сфера Эрида");
      } else if (loreContains(stack, "Живучесть темных глубин")) {
         return result(stack, "Сфера Гидры");
      } else if (loreContains(stack, "Хранит волю Икара,")) {
         return result(stack, "Сфера Икара");
      } else if (loreContains(stack, "Шёпот Сатира звучит,")) {
         return result(stack, "Сфера Сатира");
      } else if (loreContains(stack, "Хаос искажает реальность,")) {
         return result(stack, "Сфера Хаоса");
      } else if (loreContains(stack, "Мощь Титанов крепка,")) {
         return result(stack, "Сфера Титана");
      } else {
         return stack.get(DataComponents.ATTRIBUTE_MODIFIERS) != null ? result(stack, "Сфера Афины") : null;
      }
   }

   private static TargetResult classifyLockpick(ItemStack stack) {
      if (loreContains(stack, "С Ресурсами")) {
         return result(stack, "Отмычка к ресурсам");
      } else {
         return loreContains(stack, "С Сферами") ? result(stack, "Отмычка к сферам") : null;
      }
   }

   private static TargetResult classifyBoots(ItemStack stack) {
      ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
      if (enchantments == null) {
         return null;
      } else {
         int thorns = Rules.enchantmentLevel(stack, Enchantments.THORNS);
         boolean crusher = Rules.enchantmentLevel(stack, Enchantments.BLAST_PROTECTION) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.PROTECTION) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.FEATHER_FALLING) >= 4
            && Rules.enchantmentLevel(stack, Enchantments.FIRE_PROTECTION) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.UNBREAKING) >= 5
            && Rules.enchantmentLevel(stack, Enchantments.PROJECTILE_PROTECTION) >= 5
            && (thorns == 0 || thorns >= 3)
            && Rules.enchantmentLevel(stack, Enchantments.SOUL_SPEED) >= 3
            && Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1
            && Rules.enchantmentLevel(stack, Enchantments.DEPTH_STRIDER) >= 3;
         if (crusher) {
            return result(stack, "Ботинки Крушителя");
         } else if (Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1
            && Rules.enchantmentLevel(stack, Enchantments.PROTECTION) == 5) {
            return result(stack, "Ботинки защита 5,починка");
         } else {
            return Rules.enchantmentLevel(stack, Enchantments.MENDING) >= 1
                  && Rules.enchantmentLevel(stack, Enchantments.PROTECTION) == 4
               ? result(stack, "Ботинки защита 4,починка")
               : null;
         }
      }
   }

   private static String componentsDescription(ItemStack stack) {
      return Rules.componentsText(stack);
   }

   private static TargetResult result(ItemStack stack, String label) {
      return new TargetResult(stack, label, false);
   }

   private static TargetResult classifyCaseKey(ItemStack stack) {
      if (loreContains(stack, "Открывает: Кейс с Привилегиями")) {
         return result(stack, "Ключ от кейса с Привилег");
      } else if (loreContains(stack, "Открывает: Кейс с Токенами")) {
         return result(stack, "Ключ от кейса с Токенами");
      } else {
         // Обычный ключ испытаний: без своего названия и без «Открывает: …».
         return stack.get(DataComponents.CUSTOM_NAME) == null && !loreContains(stack, "Открывает:") ? result(stack, "Ключ испытаний") : null;
      }
   }

   private static TargetResult classifyCrusherSword(ItemStack stack) {
      ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
      ItemLore lore = stack.get(DataComponents.LORE);
      boolean crusher = enchantments != null
         && lore != null
         && Rules.enchantmentLevel(stack, Enchantments.SHARPNESS) == 7
         && Rules.enchantmentLevel(stack, Enchantments.SMITE) == 7
         && Rules.enchantmentLevel(stack, Enchantments.SWEEPING_EDGE) == 3
         && Rules.enchantmentLevel(stack, Enchantments.FIRE_ASPECT) == 2
         && Rules.enchantmentLevel(stack, Enchantments.LOOTING) == 5
         && Rules.enchantmentLevel(stack, Enchantments.UNBREAKING) == 5
         && Rules.enchantmentLevel(stack, Enchantments.MENDING) == 1
         && Rules.hasCrusherSwordLore(stack);
      return !crusher ? null : result(stack, "Меч Крушителя");
   }

   private static TargetResult classifyTnt(ItemStack stack) {
      if (loreContains(stack, "в 10 раз сильнее обычного") && !loreContains(stack, "и способен взорвать обсидиан")) {
         return result(stack, "Таер вайт");
      } else {
         return loreContains(stack, "в 10 раз сильнее обычного") && loreContains(stack, "и способен взорвать обсидиан") ? result(stack, "Таер блэк") : null;
      }
   }

   private static boolean matchesSleepingPotion(PotionContents contents) {
      boolean weaknessTwo = false;
      boolean miningFatigueTwo = false;
      boolean witherThree = false;
      boolean blindness = false;

      for (MobEffectInstance effect : contents.customEffects()) {
         MobEffect effectType = effect.getEffect().value();
         if (effectType == MobEffects.WEAKNESS.value() && effect.getAmplifier() >= 1) {
            weaknessTwo = true;
         }

         if (effectType == MobEffects.MINING_FATIGUE.value() && effect.getAmplifier() >= 1) {
            miningFatigueTwo = true;
         }

         if (effectType == MobEffects.WITHER.value() && effect.getAmplifier() >= 2) {
            witherThree = true;
         }

         if (effectType == MobEffects.BLINDNESS.value()) {
            blindness = true;
         }
      }

      return weaknessTwo && miningFatigueTwo && witherThree && blindness;
   }
}
