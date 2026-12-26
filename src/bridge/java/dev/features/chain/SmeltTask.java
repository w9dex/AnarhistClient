package dev.features.chain;

import dev.ui.kit.Lang;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

final class FurnaceRules {
    private FurnaceRules() {
    }

    static boolean ore(String id) {
        return id.startsWith("raw_") || id.endsWith("_ore") || id.equals("ancient_debris");
    }

    static boolean fuel(ItemStack stack, @Nullable Item input) {
        if (stack.isEmpty() || stack.is(input)) return false;
        if (stack.is(Items.COAL) || stack.is(Items.CHARCOAL) || stack.is(Items.COAL_BLOCK) || stack.is(Items.BLAZE_ROD) || stack.is(Items.DRIED_KELP_BLOCK)
            || stack.is(Items.STICK) || stack.is(Items.BAMBOO)) return true;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        return id.endsWith("_planks") || id.endsWith("_log") || id.endsWith("_wood") || id.endsWith("_stem") || id.endsWith("_slab") && id.contains("oak");
    }

    static int burnItems(ItemStack stack) {
        if (stack.is(Items.COAL_BLOCK)) return 80;
        if (stack.is(Items.COAL) || stack.is(Items.CHARCOAL)) return 8;
        if (stack.is(Items.BLAZE_ROD)) return 12;
        if (stack.is(Items.DRIED_KELP_BLOCK)) return 20;
        if (stack.is(Items.STICK) || stack.is(Items.BAMBOO)) return 1;
        return 2;
    }
}

final class SmeltTask extends StationTask {
    private @Nullable Item input;
    private String inputId = "";
    private int target;
    private int smelted;
    private int idle;

    SmeltTask(Chain.Step step) {
        super(step);
    }

    @Override
    void start() {
        inputId = step.item.strip().toLowerCase(java.util.Locale.ROOT).replace("minecraft:", "");
        input = Chain.item(step.item);
        target = step.count > 0 ? step.count : Hands.count(input);
        super.start();
    }

    @Override
    boolean isStation(BlockState state) {
        if (state.is(Blocks.FURNACE)) return true;
        if (state.is(Blocks.BLAST_FURNACE)) return FurnaceRules.ore(inputId);
        if (state.is(Blocks.SMOKER)) return input != null && input.getDefaultInstance().has(DataComponents.FOOD);
        return false;
    }

    @Override
    String stationName() {
        return "furnace";
    }

    @Override
    @Nullable Predicate<ItemStack> placeable() {
        return stack -> stack.is(Items.FURNACE) || stack.is(Items.BLAST_FURNACE) && FurnaceRules.ore(inputId)
            || stack.is(Items.SMOKER) && input != null && input.getDefaultInstance().has(DataComponents.FOOD);
    }

    @Override
    boolean menuReady(AbstractContainerMenu menu) {
        return menu instanceof AbstractFurnaceMenu;
    }

    @Override
    State tick() {
        if (input == null) return fail(step.item.isBlank() ? "Pick what to smelt" : "Unknown item: " + step.item);
        if (target <= 0) return fail(Lang.format("No %s to smelt", Chain.itemName(step.item)));
        return super.tick();
    }

    @Override
    State work(AbstractContainerMenu menu) {
        AbstractFurnaceMenu furnace = (AbstractFurnaceMenu) menu;
        ItemStack in = menu.getSlot(AbstractFurnaceMenu.INGREDIENT_SLOT).getItem();
        ItemStack fuel = menu.getSlot(AbstractFurnaceMenu.FUEL_SLOT).getItem();
        ItemStack out = menu.getSlot(AbstractFurnaceMenu.RESULT_SLOT).getItem();
        detail = smelted + " / " + target + (furnace.isLit() ? " · " + Lang.tr("burning") : "");

        if (!out.isEmpty()) {
            smelted += out.getCount();
            queue(AbstractFurnaceMenu.RESULT_SLOT, 0, ContainerInput.QUICK_MOVE);
            idle = 0;
            return State.RUNNING;
        }
        if (smelted >= target) return State.DONE;

        int start = Hands.playerStart(menu);
        int stillNeeded = target - smelted - in.getCount();
        if (stillNeeded > 0 && (in.isEmpty() || in.is(input) && in.getCount() < in.getMaxStackSize())) {
            for (int slot = start; slot < menu.slots.size(); slot++) {
                ItemStack stack = menu.getSlot(slot).getItem();
                if (!stack.is(input)) continue;
                int room = in.isEmpty() ? stack.getMaxStackSize() : in.getMaxStackSize() - in.getCount();
                int put = Math.min(stillNeeded, room);
                if (put <= 0) break;
                if (put >= stack.getCount()) {
                    queue(slot, 0, ContainerInput.QUICK_MOVE);
                } else {
                    queue(slot, 0, ContainerInput.PICKUP);
                    for (int i = 0; i < put; i++) queue(AbstractFurnaceMenu.INGREDIENT_SLOT, 1, ContainerInput.PICKUP);
                    queue(slot, 0, ContainerInput.PICKUP);
                }
                return State.RUNNING;
            }
        }

        boolean needHeat = !in.isEmpty() && (fuel.isEmpty() && furnace.getLitProgress() < 0.05f);
        if (fuel.isEmpty() && !in.isEmpty()) {
            int fuelSlot = -1;
            for (int slot = start; slot < menu.slots.size(); slot++) {
                if (FurnaceRules.fuel(menu.getSlot(slot).getItem(), input)) {
                    fuelSlot = slot;
                    break;
                }
            }
            if (fuelSlot >= 0) {
                ItemStack stack = menu.getSlot(fuelSlot).getItem();
                int left = target - smelted;
                int need = (int) Math.ceil(left / (double) FurnaceRules.burnItems(stack));
                if (need >= stack.getCount()) {
                    queue(fuelSlot, 0, ContainerInput.PICKUP);
                    queue(AbstractFurnaceMenu.FUEL_SLOT, 0, ContainerInput.PICKUP);
                } else {
                    queue(fuelSlot, 0, ContainerInput.PICKUP);
                    for (int i = 0; i < Math.max(1, need); i++) queue(AbstractFurnaceMenu.FUEL_SLOT, 1, ContainerInput.PICKUP);
                    queue(fuelSlot, 0, ContainerInput.PICKUP);
                }
                return State.RUNNING;
            }
            if (needHeat && !furnace.isLit()) return fail("No fuel: bring coal, charcoal, planks or logs");
        }

        if (in.isEmpty() && !furnace.isLit() && Hands.count(input) == 0) {
            if (++idle > 40) return smelted > 0 ? State.DONE : fail(Lang.format("No %s to smelt", Chain.itemName(step.item)));
        } else {
            idle = 0;
        }
        if (!in.isEmpty() && furnace.getBurnProgress() <= 0 && !furnace.isLit() && fuel.isEmpty() && ticks > 200) {
            nextStation();
        }
        return State.RUNNING;
    }

    @Override
    float progress() {
        return target <= 0 ? -1 : Math.min(1, smelted / (float) target);
    }
}
