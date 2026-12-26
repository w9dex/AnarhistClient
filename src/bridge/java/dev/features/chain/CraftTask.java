package dev.features.chain;

import dev.ui.kit.Lang;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

final class CraftTask extends StationTask {
    private @Nullable Item result;
    private @Nullable RecipeDisplayEntry recipe;
    private boolean table;
    private int base;
    private int waiting;
    private int misses;

    CraftTask(Chain.Step step) {
        super(step);
    }

    @Override
    void start() {
        result = Chain.item(step.item);
        base = Hands.count(result);
        recipe = findRecipe(true);
        if (recipe == null) recipe = findRecipe(false);
        table = recipe != null && needsTable(recipe.display());
        super.start();
    }

    private @Nullable RecipeDisplayEntry findRecipe(boolean craftableOnly) {
        Minecraft mc = Hands.mc();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || result == null) return null;
        StackedItemContents contents = new StackedItemContents();
        player.getInventory().fillStackedContents(contents);
        var context = SlotDisplayContext.fromLevel(mc.level);
        RecipeDisplayEntry fallback = null;
        for (RecipeCollection collection : player.getRecipeBook().getCollections()) {
            for (RecipeDisplayEntry entry : collection.getRecipes()) {
                RecipeDisplay display = entry.display();
                if (!(display instanceof ShapedCraftingRecipeDisplay) && !(display instanceof ShapelessCraftingRecipeDisplay)) continue;
                boolean makes = false;
                for (ItemStack stack : entry.resultItems(context)) {
                    if (stack.is(result)) {
                        makes = true;
                        break;
                    }
                }
                if (!makes) continue;
                if (entry.canCraft(contents)) return entry;
                if (fallback == null) fallback = entry;
            }
        }
        return craftableOnly ? null : fallback;
    }

    private static boolean needsTable(RecipeDisplay display) {
        if (display instanceof ShapedCraftingRecipeDisplay shaped) return shaped.width() > 2 || shaped.height() > 2;
        if (display instanceof ShapelessCraftingRecipeDisplay shapeless) return shapeless.ingredients().size() > 4;
        return true;
    }

    private int made() {
        return Math.max(0, Hands.count(result) - base);
    }

    @Override
    boolean needsStation() {
        return table;
    }

    @Override
    boolean isStation(BlockState state) {
        return state.is(Blocks.CRAFTING_TABLE);
    }

    @Override
    String stationName() {
        return "crafting table";
    }

    @Override
    @Nullable Predicate<ItemStack> placeable() {
        return stack -> stack.is(Items.CRAFTING_TABLE);
    }

    @Override
    boolean menuReady(AbstractContainerMenu menu) {
        if (table) return menu instanceof CraftingMenu;
        LocalPlayer player = Hands.mc().player;
        return player != null && menu == player.inventoryMenu && Hands.mc().gui.screen() instanceof InventoryScreen;
    }

    @Override
    void openWithoutStation() {
        LocalPlayer player = Hands.mc().player;
        if (player != null) Hands.mc().gui.setScreen(new InventoryScreen(player));
    }

    @Override
    State tick() {
        if (result == null) return fail(step.item.isBlank() ? "Pick what to craft" : "Unknown item: " + step.item);
        if (made() >= Math.max(1, step.count)) {
            if (phase == Phase.WORK) Hands.close();
            return State.DONE;
        }
        if (recipe == null) return fail(Lang.format("No recipe for %s in your recipe book yet", Chain.itemName(step.item)));
        return super.tick();
    }

    @Override
    State work(AbstractContainerMenu menu) {
        int goal = Math.max(1, step.count);
        detail = made() + " / " + goal;
        if (made() >= goal) return State.DONE;
        ItemStack out = menu.getSlot(0).getItem();
        if (out.is(result)) {
            queue(0, 0, ContainerInput.QUICK_MOVE);
            misses = 0;
            waiting = 0;
            return State.RUNNING;
        }
        if (waiting > 0) {
            if (--waiting == 0 && ++misses > 2) {
                return fail(Lang.format("Not enough materials for %s", Chain.itemName(step.item)));
            }
            return State.RUNNING;
        }
        RecipeDisplayEntry now = findRecipe(true);
        if (now != null) recipe = now;
        Minecraft mc = Hands.mc();
        if (mc.gameMode != null && recipe != null) mc.gameMode.handlePlaceRecipe(menu.containerId, recipe.id(), false);
        waiting = 8;
        return State.RUNNING;
    }

    @Override
    float progress() {
        return Math.min(1, made() / (float) Math.max(1, step.count));
    }
}
