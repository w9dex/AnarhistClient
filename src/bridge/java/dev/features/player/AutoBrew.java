package dev.features.player;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.game.inventory.FarmKit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BrewingStandScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class AutoBrew extends Module {
    private static final int BOTTLE_START = 0;
    private static final int BOTTLE_END = 2;
    private static final int INGREDIENT = 3;
    private static final int FUEL = 4;
    private static final int INV_START = 5;
    private static final int INV_END = 41;

    private record Step(Item reagent, Item container, Holder<Potion> potion) {
    }

    private record Recipe(List<Step> base, @Nullable Holder<Potion> longer, @Nullable Holder<Potion> stronger) {
    }

    private static Recipe awkward(Item reagent, Holder<Potion> result, @Nullable Holder<Potion> longer, @Nullable Holder<Potion> stronger) {
        return new Recipe(List.of(new Step(Items.NETHER_WART, Items.POTION, Potions.AWKWARD), new Step(reagent, Items.POTION, result)), longer, stronger);
    }

    private static Recipe corrupted(Item reagent, Holder<Potion> middle, Holder<Potion> result, @Nullable Holder<Potion> longer, @Nullable Holder<Potion> stronger) {
        return new Recipe(List.of(new Step(Items.NETHER_WART, Items.POTION, Potions.AWKWARD), new Step(reagent, Items.POTION, middle),
            new Step(Items.FERMENTED_SPIDER_EYE, Items.POTION, result)), longer, stronger);
    }

    private static final List<String> POTIONS = List.of("Strength", "Swiftness", "Healing", "Fire Resistance", "Regeneration", "Night Vision",
        "Invisibility", "Water Breathing", "Leaping", "Slow Falling", "Turtle Master", "Poison", "Harming", "Slowness", "Weakness");

    private static Recipe recipe(String name) {
        return switch (name) {
            case "Swiftness" -> awkward(Items.SUGAR, Potions.SWIFTNESS, Potions.LONG_SWIFTNESS, Potions.STRONG_SWIFTNESS);
            case "Healing" -> awkward(Items.GLISTERING_MELON_SLICE, Potions.HEALING, null, Potions.STRONG_HEALING);
            case "Fire Resistance" -> awkward(Items.MAGMA_CREAM, Potions.FIRE_RESISTANCE, Potions.LONG_FIRE_RESISTANCE, null);
            case "Regeneration" -> awkward(Items.GHAST_TEAR, Potions.REGENERATION, Potions.LONG_REGENERATION, Potions.STRONG_REGENERATION);
            case "Night Vision" -> awkward(Items.GOLDEN_CARROT, Potions.NIGHT_VISION, Potions.LONG_NIGHT_VISION, null);
            case "Invisibility" -> corrupted(Items.GOLDEN_CARROT, Potions.NIGHT_VISION, Potions.INVISIBILITY, Potions.LONG_INVISIBILITY, null);
            case "Water Breathing" -> awkward(Items.PUFFERFISH, Potions.WATER_BREATHING, Potions.LONG_WATER_BREATHING, null);
            case "Leaping" -> awkward(Items.RABBIT_FOOT, Potions.LEAPING, Potions.LONG_LEAPING, Potions.STRONG_LEAPING);
            case "Slow Falling" -> awkward(Items.PHANTOM_MEMBRANE, Potions.SLOW_FALLING, Potions.LONG_SLOW_FALLING, null);
            case "Turtle Master" -> awkward(Items.TURTLE_HELMET, Potions.TURTLE_MASTER, Potions.LONG_TURTLE_MASTER, Potions.STRONG_TURTLE_MASTER);
            case "Poison" -> awkward(Items.SPIDER_EYE, Potions.POISON, Potions.LONG_POISON, Potions.STRONG_POISON);
            case "Harming" -> corrupted(Items.GLISTERING_MELON_SLICE, Potions.HEALING, Potions.HARMING, null, Potions.STRONG_HARMING);
            case "Slowness" -> corrupted(Items.SUGAR, Potions.SWIFTNESS, Potions.SLOWNESS, Potions.LONG_SLOWNESS, Potions.STRONG_SLOWNESS);
            case "Weakness" -> new Recipe(List.of(new Step(Items.FERMENTED_SPIDER_EYE, Items.POTION, Potions.WEAKNESS)), Potions.LONG_WEAKNESS, null);
            default -> awkward(Items.BLAZE_POWDER, Potions.STRENGTH, Potions.LONG_STRENGTH, Potions.STRONG_STRENGTH);
        };
    }

    private final ModeSetting potion = add(new ModeSetting("Potion", "Which potion to brew", "Strength", POTIONS));
    private final ModeSetting upgrade = add(new ModeSetting("Upgrade", "Longer: adds redstone. Stronger: adds glowstone. Skipped when the potion has no such kind",
        "None", List.of("None", "Longer", "Stronger")));
    private final ModeSetting form = add(new ModeSetting("Form", "Drink: normal bottles. Splash: adds gunpowder. Lingering: gunpowder, then dragon's breath",
        "Drink", List.of("Drink", "Splash", "Lingering")));
    private final BooleanSetting fuel = add(new BooleanSetting("Refuel", "Puts blaze powder into the stand when the fuel runs out", true));
    private final BooleanSetting takeOut = add(new BooleanSetting("Take Out", "Moves finished potions back into your inventory", true));
    private final BooleanSetting close = add(new BooleanSetting("Close", "Closes the stand when there is nothing left to brew", false));
    private final NumberSetting delay = add(new NumberSetting("Delay", "Milliseconds between two moves", 120, 0, 500, 10));

    private long next;
    private @Nullable BrewingStandMenu menu;

    public AutoBrew() {
        super("AutoBrew", "Fills the brewing stand and brews the potion you pick", Category.PLAYER);
    }

    @Override
    protected void onDisable() {
        menu = null;
    }

    private List<Step> steps() {
        Recipe recipe = recipe(potion.get());
        List<Step> steps = new ArrayList<>(recipe.base());
        Holder<Potion> result = steps.getLast().potion();
        if (upgrade.is("Longer") && recipe.longer() != null) {
            result = recipe.longer();
            steps.add(new Step(Items.REDSTONE, Items.POTION, result));
        } else if (upgrade.is("Stronger") && recipe.stronger() != null) {
            result = recipe.stronger();
            steps.add(new Step(Items.GLOWSTONE_DUST, Items.POTION, result));
        }
        if (!form.is("Drink")) steps.add(new Step(Items.GUNPOWDER, Items.SPLASH_POTION, result));
        if (form.is("Lingering")) steps.add(new Step(Items.DRAGON_BREATH, Items.LINGERING_POTION, result));
        return steps;
    }

    private static boolean matches(ItemStack stack, Item container, Holder<Potion> potion) {
        if (stack.isEmpty() || !stack.is(container)) return false;
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        return contents != null && contents.is(potion);
    }

    /** 0 = water bottle, i = after step i, -1 = not part of this chain. */
    private static int stage(ItemStack stack, List<Step> steps) {
        for (int i = steps.size() - 1; i >= 0; i--) {
            Step step = steps.get(i);
            if (matches(stack, step.container(), step.potion())) return i + 1;
        }
        return matches(stack, Items.POTION, Potions.WATER) ? 0 : -1;
    }

    private int findInventory(BrewingStandMenu menu, java.util.function.Predicate<ItemStack> filter) {
        for (int i = INV_START; i < INV_END; i++) {
            if (filter.test(menu.slots.get(i).getItem())) return i;
        }
        return -1;
    }

    private void click(Minecraft mc, BrewingStandMenu menu, int slot, int button, ContainerInput input) {
        mc.gameMode.handleContainerInput(menu.containerId, slot, button, input, mc.player);
    }

    /** Moves exactly one item from an inventory slot into a stand slot and puts the rest back. */
    private void placeOne(Minecraft mc, BrewingStandMenu menu, int from, int to) {
        int count = menu.slots.get(from).getItem().getCount();
        click(mc, menu, from, 0, ContainerInput.PICKUP);
        click(mc, menu, to, 1, ContainerInput.PICKUP);
        if (count > 1) click(mc, menu, from, 0, ContainerInput.PICKUP);
    }

    private void moved() {
        next = System.currentTimeMillis() + Math.max(0, delay.getInt() + ThreadLocalRandom.current().nextInt(-15, 26));
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || !(mc.gui.screen() instanceof BrewingStandScreen screen)) {
            menu = null;
            return;
        }
        BrewingStandMenu current = screen.getMenu();
        long now = System.currentTimeMillis();
        if (current != menu) {
            menu = current;
            next = now + Math.max(150, delay.getInt());
        }
        if (now < next) return;

        if (!current.getCarried().isEmpty()) {
            int empty = findInventory(current, ItemStack::isEmpty);
            if (empty >= 0) {
                click(mc, current, empty, 0, ContainerInput.PICKUP);
                moved();
            }
            return;
        }

        if (fuel.isEnabled() && current.getFuel() <= 0 && !current.slots.get(FUEL).hasItem()) {
            int powder = findInventory(current, stack -> stack.is(Items.BLAZE_POWDER));
            if (powder < 0) {
                FarmKit.notice("brew-fuel", "AutoBrew", "Нет огненного порошка для топлива", true);
                return;
            }
            placeOne(mc, current, powder, FUEL);
            moved();
            return;
        }

        List<Step> steps = steps();
        int last = steps.size();
        boolean brewing = current.getBrewingTicks() > 0;

        int[] stages = new int[3];
        int lowest = Integer.MAX_VALUE;
        for (int i = BOTTLE_START; i <= BOTTLE_END; i++) {
            ItemStack stack = current.slots.get(i).getItem();
            stages[i] = stack.isEmpty() ? Integer.MIN_VALUE : stage(stack, steps);
            if (!stack.isEmpty() && stages[i] >= 0 && stages[i] < last) lowest = Math.min(lowest, stages[i]);
        }
        if (brewing) return;

        // Finished, foreign, or ahead of the rest: back to the inventory.
        for (int i = BOTTLE_START; i <= BOTTLE_END; i++) {
            if (stages[i] == Integer.MIN_VALUE) continue;
            boolean finished = stages[i] == last;
            boolean wrong = stages[i] < 0 || stages[i] < last && lowest != Integer.MAX_VALUE && stages[i] > lowest;
            if (finished && !takeOut.isEnabled()) continue;
            if (finished || wrong) {
                if (findInventory(current, ItemStack::isEmpty) < 0) {
                    FarmKit.notice("brew-full", "AutoBrew", "Инвентарь полон, некуда убрать зелья", true);
                    return;
                }
                click(mc, current, i, 0, ContainerInput.QUICK_MOVE);
                moved();
                return;
            }
        }

        // Pick the stage to work on: what is in the stand, else the furthest one we carry.
        int stage = lowest;
        if (stage == Integer.MAX_VALUE) {
            for (int s = last - 1; s >= 0 && stage == Integer.MAX_VALUE; s--) {
                int wanted = s;
                if (findInventory(current, stack -> stage(stack, steps) == wanted) >= 0) stage = s;
            }
        }
        if (stage == Integer.MAX_VALUE) {
            boolean standEmpty = true;
            for (int i = BOTTLE_START; i <= BOTTLE_END; i++) if (current.slots.get(i).hasItem()) standEmpty = false;
            if (standEmpty) {
                FarmKit.notice("brew-done", "AutoBrew", "Нечего варить: нужны бутылки воды или зелья из цепочки", false);
                if (close.isEnabled()) player.closeContainer();
            }
            return;
        }

        int target = stage;
        for (int i = BOTTLE_START; i <= BOTTLE_END; i++) {
            if (current.slots.get(i).hasItem()) continue;
            int from = findInventory(current, stack -> stage(stack, steps) == target);
            if (from < 0) break;
            placeOne(mc, current, from, i);
            moved();
            return;
        }

        for (int i = BOTTLE_START; i <= BOTTLE_END; i++) {
            if (stages[i] == last) {
                FarmKit.notice("brew-finished", "AutoBrew", "Забери готовые зелья из стойки", false);
                return;
            }
        }

        Item reagent = steps.get(stage).reagent();
        ItemStack ingredient = current.slots.get(INGREDIENT).getItem();
        if (!ingredient.isEmpty()) {
            if (ingredient.is(reagent)) return;
            click(mc, current, INGREDIENT, 0, ContainerInput.QUICK_MOVE);
            moved();
            return;
        }
        int from = findInventory(current, stack -> stack.is(reagent));
        if (from < 0) {
            FarmKit.notice("brew-reagent-" + reagent, "AutoBrew", "Нет ингредиента: " + new ItemStack(reagent).getHoverName().getString(), true);
            return;
        }
        placeOne(mc, current, from, INGREDIENT);
        moved();
    }
}
