package dev.features.player;

import dev.boot.Ruhtles;
import dev.core.event.game.TickEvent;
import dev.core.event.bus.EventHandler;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import dev.ui.kit.Theme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractMountInventoryMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.CrafterMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class ItemScroller extends Module {
    private static final int MAX_QUEUE = 192;

    private final NumberSetting delay = add(new NumberSetting("Delay", "Ticks between clicks, 0 sends them all at once", 1, 0, 10, 1));
    private final BooleanSetting drag = add(new BooleanSetting("Shift Drag", "Shift and drag over slots to move every stack you pass", true));
    private final BooleanSetting collectDrag = add(new BooleanSetting("Collect Drag", "Drag with a stack on the cursor to pick up the same item from every slot you pass", true));
    private final BooleanSetting spreadDrag = add(new BooleanSetting("Spread Drag", "Right drag with a stack on the cursor puts one item into every slot you pass", true));
    private final BooleanSetting wheel = add(new BooleanSetting("Wheel", "The wheel over a slot moves the item up into the container or down into the inventory; in your own inventory between the hotbar and the rows", true));
    private final ModeSetting amount = add(new ModeSetting("Wheel Amount", "How much one notch of the wheel moves", "Stack", List.of("Stack", "Item"))
        .visibleWhen(wheel::isEnabled));
    private final BooleanSetting buttons = add(new BooleanSetting("Buttons", "Store all and Take all buttons over containers, Drop all over your inventory", true));
    private final BooleanSetting dropHotbar = add(new BooleanSetting("Drop Hotbar", "Drop all throws the hotbar too", true)
        .visibleWhen(buttons::isEnabled));

    private record Click(int slot, int button, ContainerInput input, int group, Check check, boolean fast) {
        Click(int slot, int button, ContainerInput input, int group, Check check) {
            this(slot, button, input, group, check, false);
        }
    }

    private enum Tweak { NONE, COLLECT, SPREAD }

    private enum Check { HAS_ITEM, CARRYING, NONE }

    private final Deque<Click> queue = new ArrayDeque<>();
    private final Set<Integer> dragged = new HashSet<>();
    private @Nullable AbstractContainerMenu menu;
    private int group;
    private int failedGroup = -1;
    private long nextClick;
    private double lastX = Double.NaN;
    private double lastY;
    private int pressedSlot = -1;
    private Tweak tweak = Tweak.NONE;
    private boolean tweakStarted;
    private int predicted;

    public ItemScroller() {
        super("ItemScroller", "Shift drag and scroll to move items quickly", Category.PLAYER);
    }

    @Override
    protected void onDisable() {
        queue.clear();
        dragged.clear();
        menu = null;
    }

    private static @Nullable ItemScroller active() {
        ItemScroller self = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(ItemScroller.class);
        return self != null && self.isEnabled() ? self : null;
    }

    private static boolean supported(Screen screen) {
        return screen instanceof AbstractContainerScreen<?> && !(screen instanceof CreativeModeInventoryScreen);
    }

    private static boolean isPlayerSlot(Slot slot) {
        return slot.container instanceof Inventory;
    }

    private static @Nullable Boolean side(AbstractContainerMenu menu, Slot slot) {
        if (slot instanceof ResultSlot) return null;
        if (menu instanceof InventoryMenu) {
            if (!isPlayerSlot(slot)) return null;
            int index = slot.getContainerSlot();
            if (index < 9) return true;
            return index < 36 ? false : null;
        }
        return isPlayerSlot(slot);
    }

    private static @Nullable Slot slotAt(AbstractContainerMenu menu, int left, int top, double x, double y) {
        double mx = x - left;
        double my = y - top;
        for (Slot slot : menu.slots) {
            if (slot.isActive() && mx >= slot.x - 1 && mx < slot.x + 17 && my >= slot.y - 1 && my < slot.y + 17) return slot;
        }
        return null;
    }

    public static void frame(Screen screen) {
        ItemScroller self = active();
        if (self != null && supported(screen)) self.pump(((AbstractContainerScreen<?>) screen).getMenu());
    }

    /** Shift drag without relying on the drag event: every frame, while the left button and shift are held, take the slot under the cursor. */
    private boolean leftHeld;
    private boolean rightHeld;

    /** Every raw mouse press and release, posted before the screen sees it, so the held state is always right. */
    @EventHandler(priority = dev.core.event.bus.EventPriority.HIGHEST)
    private void onMouseButton(dev.core.event.game.MouseButtonEvent event) {
        if (event.action == dev.core.event.game.KeyAction.Repeat) return;
        boolean down = event.action == dev.core.event.game.KeyAction.Press;
        if (event.button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) leftHeld = down;
        else if (event.button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) rightHeld = down;
    }

    private boolean wasLeft;
    private boolean wasRight;
    private boolean pressSeen;

    /** Reads the mouse and shift straight from GLFW every frame, so it works even when the screen gets no drag events. */
    public static void poll(Screen screen, AbstractContainerMenu menu, int left, int top) {
        ItemScroller self = active();
        if (self == null || !supported(screen)) return;
        Minecraft mc = Minecraft.getInstance();
        var window = mc.getWindow();
        boolean leftDown = self.leftHeld;
        boolean rightDown = self.rightHeld;
        boolean shift = com.mojang.blaze3d.platform.InputConstants.isKeyDown(com.mojang.blaze3d.platform.InputConstants.KEY_LSHIFT)
            || com.mojang.blaze3d.platform.InputConstants.isKeyDown(com.mojang.blaze3d.platform.InputConstants.KEY_RSHIFT);
        double x = mc.mouseHandler.getScaledXPos(window);
        double y = mc.mouseHandler.getScaledYPos(window);
        if ((leftDown && !self.wasLeft) || (rightDown && !self.wasRight)) {
            if (!self.pressSeen) {
                self.oldSlot = slotAt(menu, left, top, x, y);
                self.lmbArmed = leftDown;
                self.rmbArmed = rightDown && !menu.getCarried().isEmpty();
                self.firstSlot = self.oldSlot;
                self.spread = false;
            }
        }
        if (!leftDown && !rightDown) {
            if (self.wasLeft || self.wasRight) {
                self.lmbArmed = false;
                self.rmbArmed = false;
                self.oldSlot = null;
            }
            self.pressSeen = false;
        }
        self.wasLeft = leftDown;
        self.wasRight = rightDown;
        if (leftDown) drag(screen, menu, left, top, x, y, com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, shift);
        else if (rightDown) drag(screen, menu, left, top, x, y, com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT, shift);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Screen screen = Minecraft.getInstance().gui.screen();
        if (supported(screen)) pump(((AbstractContainerScreen<?>) screen).getMenu());
    }

    private @Nullable Slot oldSlot;
    private boolean lmbArmed;
    private boolean rmbArmed;
    private @Nullable Slot firstSlot;
    private boolean spread;

    public static void press(Screen screen, AbstractContainerMenu menu, int left, int top, double x, double y) {
        ItemScroller self = active();
        if (self == null || !supported(screen)) return;
        self.pressSeen = true;
        self.oldSlot = slotAt(menu, left, top, x, y);
        self.lmbArmed = menu.getCarried().isEmpty();
        self.rmbArmed = !menu.getCarried().isEmpty();
        self.firstSlot = self.oldSlot;
        self.spread = false;
    }

    private static void click(AbstractContainerMenu menu, Slot slot, int button, ContainerInput input) {
        ItemScroller self = active();
        if (self == null) return;
        self.bind(menu);
        self.queue(new Click(slot.index, button, input, ++self.group, Check.NONE));
    }

    private static boolean compatible(ItemStack a, ItemStack b) {
        return a.isEmpty() || b.isEmpty() || ItemStack.isSameItemSameComponents(a, b);
    }

    /** Mouse Tweaks: act once each time the cursor enters a new slot, right away, never cancel vanilla. */
    public static boolean drag(Screen screen, AbstractContainerMenu menu, int left, int top, double x, double y, int button, boolean shift) {
        ItemScroller self = active();
        if (self == null || !supported(screen)) return false;
        Slot slot = slotAt(menu, left, top, x, y);
        if (slot == null || slot == self.oldSlot) return false;
        self.oldSlot = slot;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || slot instanceof ResultSlot && button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) return false;
        ItemStack carried = menu.getCarried();
        ItemStack there = slot.getItem();
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && self.lmbArmed) {
            if (there.isEmpty() || !slot.mayPickup(player)) return false;
            if (shift) {
                if (carried.isEmpty() ? self.drag.isEnabled() : self.collectDrag.isEnabled() && compatible(carried, there)) click(menu, slot, 0, ContainerInput.QUICK_MOVE);
                return false;
            }
            if (carried.isEmpty() || !self.collectDrag.isEnabled() || !ItemStack.isSameItemSameComponents(carried, there)) return false;
            if (carried.getCount() + there.getCount() > carried.getMaxStackSize()) return false;
            click(menu, slot, 0, ContainerInput.PICKUP);
            if (!(slot instanceof ResultSlot)) click(menu, slot, 0, ContainerInput.PICKUP);
            return false;
        }
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT && self.rmbArmed && self.spreadDrag.isEnabled()) {
            if (!self.spread) {
                self.spread = true;
                if (self.firstSlot != null && fits(self.firstSlot, carried)) click(menu, self.firstSlot, 1, ContainerInput.PICKUP);
                carried = menu.getCarried();
            }
            if (fits(slot, carried)) click(menu, slot, 1, ContainerInput.PICKUP);
            return true;
        }
        return false;
    }

    private static boolean fits(Slot slot, ItemStack carried) {
        if (carried.isEmpty() || slot instanceof ResultSlot || !slot.mayPlace(carried)) return false;
        ItemStack there = slot.getItem();
        return there.isEmpty() || ItemStack.isSameItemSameComponents(there, carried) && there.getCount() < slot.getMaxStackSize(there);
    }

    public static boolean release(Screen screen) {
        ItemScroller self = active();
        if (self == null || !supported(screen)) return false;
        boolean handled = self.spread;
        self.lmbArmed = false;
        self.rmbArmed = false;
        self.spread = false;
        self.oldSlot = null;
        self.firstSlot = null;
        return handled;
    }

    public static boolean scroll(Screen screen, AbstractContainerMenu menu, @Nullable Slot hovered, double scrollY) {
        ItemScroller self = active();
        if (self == null || !self.wheel.isEnabled() || !supported(screen) || scrollY == 0) return false;
        if (hovered == null || !hovered.hasItem() || !menu.getCarried().isEmpty()) return false;
        Boolean hoveredSide = side(menu, hovered);
        if (hoveredSide == null) return false;
        self.bind(menu);
        boolean up = scrollY > 0;
        ItemStack item = hovered.getItem();
        Slot source = hoveredSide == up ? hovered : lastMatching(menu, item, up);
        if (source == null) return true;
        if (self.amount.is("Stack")) {
            click(menu, source, 0, ContainerInput.QUICK_MOVE);
            return true;
        }
        Slot target = target(menu, item, !up);
        if (target == null) return true;
        click(menu, source, 0, ContainerInput.PICKUP);
        click(menu, target, 1, ContainerInput.PICKUP);
        click(menu, source, 0, ContainerInput.PICKUP);
        return true;
    }

    public static void closed() {
        ItemScroller self = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(ItemScroller.class);
        if (self == null) return;
        self.queue.clear();
        self.dragged.clear();
        self.menu = null;
        self.lastX = Double.NaN;
    }

    private static final int BUTTON_H = 11;
    private record Button(String label, int x, int y, int w, Runnable action) {
        boolean over(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + BUTTON_H;
        }
    }

    private static boolean storage(AbstractContainerMenu menu) {
        return menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu || menu instanceof HopperMenu
            || menu instanceof DispenserMenu || menu instanceof CrafterMenu || menu instanceof AbstractMountInventoryMenu;
    }

    private static boolean containerSlot(AbstractContainerMenu menu, Slot slot) {
        if (isPlayerSlot(slot) || slot instanceof ResultSlot) return false;
        return !(menu instanceof AbstractMountInventoryMenu) || slot.index >= 2;
    }

    private static List<Button> buttons(Screen screen, AbstractContainerMenu menu, int left, int top, int width) {
        ItemScroller self = active();
        if (self == null || !self.buttons.isEnabled() || !supported(screen)) return List.of();
        var font = Minecraft.getInstance().font;
        List<String> labels;
        List<Runnable> actions;
        if (menu instanceof InventoryMenu) {
            labels = List.of(LABEL_SORT, LABEL_JUNK, LABEL_DROP);
            actions = List.of(() -> self.sort(menu, true), () -> self.dropJunk(menu), () -> self.dropAll(menu));
        } else if (storage(menu)) {
            labels = List.of(LABEL_SORT, LABEL_STORE, LABEL_TAKE);
            actions = List.of(() -> self.sort(menu, false), () -> self.storeAll(menu), () -> self.takeAll(menu));
        } else {
            return List.of();
        }
        List<Button> out = new java.util.ArrayList<>();
        int x = left + width;
        int y = top - BUTTON_H - 1;
        for (int i = labels.size() - 1; i >= 0; i--) {
            String label = dev.ui.kit.Lang.tr(labels.get(i));
            int w = font.width(label) + 8;
            x -= w;
            out.add(0, new Button(label, x, y, w, actions.get(i)));
            x -= 2;
        }
        return out;
    }

    private static final String LABEL_DROP = "Drop all";
    private static final String LABEL_SORT = "Sort";
    private static final String LABEL_JUNK = "Drop junk";
    private static final String LABEL_STORE = "Store all";
    private static final String LABEL_TAKE = "Take all";

    public static void drawButtons(Screen screen, GuiGraphicsExtractor graphics, AbstractContainerMenu menu, int left, int top, int width, int mouseX, int mouseY) {
        var font = Minecraft.getInstance().font;
        for (Button b : buttons(screen, menu, left, top, width)) {
            boolean hover = b.over(mouseX, mouseY);
            graphics.fill(b.x, b.y, b.x + b.w, b.y + BUTTON_H, hover ? 0xE0282830 : 0xC0141418);
            graphics.fill(b.x, b.y + BUTTON_H - 1, b.x + b.w, b.y + BUTTON_H, Theme.accentNow() | 0xFF000000);
            graphics.text(font, b.label, b.x + 4, b.y + 2, hover ? 0xFFFFFFFF : 0xFFD0D0D0, false);
        }
    }

    public static boolean clickButtons(Screen screen, AbstractContainerMenu menu, int left, int top, int width, double x, double y, int button) {
        for (Button b : buttons(screen, menu, left, top, width)) {
            if (!b.over(x, y)) continue;
            if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && menu.getCarried().isEmpty()) b.action.run();
            return true;
        }
        return false;
    }

    public static boolean overButtons(Screen screen, AbstractContainerMenu menu, int left, int top, int width, double x, double y) {
        for (Button b : buttons(screen, menu, left, top, width)) if (b.over(x, y)) return true;
        return false;
    }

    private void storeAll(AbstractContainerMenu menu) {
        bind(menu);
        LocalPlayer player = Minecraft.getInstance().player;
        for (Slot slot : menu.slots) {
            if (!isPlayerSlot(slot) || slot.getContainerSlot() >= 36 || !slot.hasItem() || !slot.mayPickup(player)) continue;
            queue(new Click(slot.index, 0, ContainerInput.QUICK_MOVE, ++group, Check.HAS_ITEM));
        }
    }

    private void takeAll(AbstractContainerMenu menu) {
        bind(menu);
        LocalPlayer player = Minecraft.getInstance().player;
        for (Slot slot : menu.slots) {
            if (!containerSlot(menu, slot) || !slot.hasItem() || !slot.mayPickup(player)) continue;
            queue(new Click(slot.index, 0, ContainerInput.QUICK_MOVE, ++group, Check.HAS_ITEM));
        }
    }

    /** Throws out what InventoryCleaner calls junk, from the main inventory and the hotbar. */
    private void dropJunk(AbstractContainerMenu menu) {
        bind(menu);
        LocalPlayer player = Minecraft.getInstance().player;
        InventoryCleaner cleaner = Ruhtles.MODULES.get(InventoryCleaner.class);
        for (Slot slot : menu.slots) {
            if (!isPlayerSlot(slot) || !slot.hasItem() || !slot.mayPickup(player) || slot.getContainerSlot() >= 36) continue;
            if (!cleaner.isJunk(slot.getItem())) continue;
            if (LockSlot.blocks(slot, 0, ContainerInput.THROW)) continue;
            queue(new Click(slot.index, 1, ContainerInput.THROW, ++group, Check.HAS_ITEM));
        }
    }

    /**
     * Sorts the container (or your main inventory, without the hotbar) by item, then by count: the
     * order is worked out on a copy, then each swap is three pickups, skipping swaps of equal items so
     * stacks never merge by accident.
     */
    private void sort(AbstractContainerMenu menu, boolean playerSide) {
        bind(menu);
        LocalPlayer player = Minecraft.getInstance().player;
        List<Slot> slots = new java.util.ArrayList<>();
        for (Slot slot : menu.slots) {
            if (playerSide) {
                if (!isPlayerSlot(slot) || slot.getContainerSlot() < 9 || slot.getContainerSlot() >= 36) continue;
            } else if (!containerSlot(menu, slot)) continue;
            if (slot.hasItem() && !slot.mayPickup(player)) return;
            if (LockSlot.blocks(slot, 0, ContainerInput.PICKUP)) continue;
            slots.add(slot);
        }
        int n = slots.size();
        ItemStack[] now = new ItemStack[n];
        for (int i = 0; i < n; i++) now[i] = slots.get(i).getItem().copy();
        ItemStack[] wanted = now.clone();
        java.util.Arrays.sort(wanted, (a, b) -> {
            if (a.isEmpty() != b.isEmpty()) return a.isEmpty() ? 1 : -1;
            if (a.isEmpty()) return 0;
            int byItem = Integer.compare(net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(a.getItem()),
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(b.getItem()));
            if (byItem != 0) return byItem;
            int byName = a.getHoverName().getString().compareTo(b.getHoverName().getString());
            if (byName != 0) return byName;
            return Integer.compare(b.getCount(), a.getCount());
        });
        for (int i = 0; i < n; i++) {
            if (same(now[i], wanted[i])) continue;
            int from = -1;
            for (int j = i + 1; j < n; j++) {
                if (same(now[j], wanted[i]) && !same(now[j], wanted[j])) {
                    from = j;
                    break;
                }
            }
            if (from < 0) for (int j = i + 1; j < n; j++) if (same(now[j], wanted[i])) {
                from = j;
                break;
            }
            if (from < 0) continue;
            int g = ++group;
            queue(new Click(slots.get(from).index, 0, ContainerInput.PICKUP, g, Check.NONE));
            queue(new Click(slots.get(i).index, 0, ContainerInput.PICKUP, g, Check.NONE));
            if (!now[i].isEmpty()) queue(new Click(slots.get(from).index, 0, ContainerInput.PICKUP, g, Check.NONE));
            ItemStack swap = now[i];
            now[i] = now[from];
            now[from] = swap;
        }
    }

    /** Same item and components: such slots are already in order, and swapping them would merge the stacks. */
    private static boolean same(ItemStack a, ItemStack b) {
        if (a.isEmpty() || b.isEmpty()) return a.isEmpty() && b.isEmpty();
        return ItemStack.isSameItemSameComponents(a, b);
    }

    private void dropAll(AbstractContainerMenu menu) {
        bind(menu);
        LocalPlayer player = Minecraft.getInstance().player;
        for (Slot slot : menu.slots) {
            if (!isPlayerSlot(slot) || !slot.hasItem() || !slot.mayPickup(player)) continue;
            int index = slot.getContainerSlot();
            if (index >= 36 || (index < 9 && !dropHotbar.isEnabled())) continue;
            queue(new Click(slot.index, 1, ContainerInput.THROW, ++group, Check.HAS_ITEM));
        }
    }

    private static @Nullable Slot lastMatching(AbstractContainerMenu menu, ItemStack item, boolean playerSide) {
        Slot found = null;
        for (Slot slot : menu.slots) {
            if (!Boolean.valueOf(playerSide).equals(side(menu, slot)) || !slot.hasItem()) continue;
            if (!ItemStack.isSameItemSameComponents(slot.getItem(), item)) continue;
            if (!slot.mayPickup(Minecraft.getInstance().player)) continue;
            found = slot;
        }
        return found;
    }

    private static @Nullable Slot target(AbstractContainerMenu menu, ItemStack item, boolean playerSide) {
        Slot empty = null;
        for (Slot slot : menu.slots) {
            if (!Boolean.valueOf(playerSide).equals(side(menu, slot)) || !slot.mayPlace(item)) continue;
            ItemStack there = slot.getItem();
            if (there.isEmpty()) {
                if (empty == null) empty = slot;
            } else if (ItemStack.isSameItemSameComponents(there, item) && there.getCount() < slot.getMaxStackSize(there)) {
                return slot;
            }
        }
        return empty;
    }

    private void bind(AbstractContainerMenu current) {
        if (menu != current) {
            queue.clear();
            menu = current;
        }
    }

    private void queue(Click click) {
        if (queue.size() >= MAX_QUEUE) return;
        if (queue.isEmpty() && System.currentTimeMillis() > nextClick) {
            nextClick = System.currentTimeMillis();
        }
        queue.add(click);
    }

    private void pump(AbstractContainerMenu current) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (queue.isEmpty() || player == null || mc.gameMode == null) return;
        if (current != menu || player.containerMenu != current) {
            queue.clear();
            return;
        }
        long now = System.currentTimeMillis();
        if (now < nextClick) return;
        var keys = player.input.keyPresses;
        if (player.isSprinting() || keys.forward() || keys.backward() || keys.left() || keys.right() || keys.jump()) {
            dev.game.entity.MoveInput.releaseAll();
            if (player.isSprinting()) player.setSprinting(false);
            return;
        }
        while (!queue.isEmpty()) {
            Click click = queue.poll();
            if (click.group == failedGroup) continue;
            if (!possible(current, click)) {
                failedGroup = click.group;
                continue;
            }
            mc.gameMode.handleContainerInput(current.containerId, click.slot, click.button, click.input, player);
            if (delay.getInt() <= 0) continue;
            double base = delay.getInt() * 50.0;
            nextClick = now + Math.round(base * (0.75 + ThreadLocalRandom.current().nextDouble() * 0.5));
            return;
        }
    }

    private static boolean possible(AbstractContainerMenu menu, Click click) {
        if (click.slot < 0 || click.slot >= menu.slots.size()) return false;
        return switch (click.check) {
            case HAS_ITEM -> menu.getCarried().isEmpty() && menu.slots.get(click.slot).hasItem();
            case CARRYING -> !menu.getCarried().isEmpty();
            case NONE -> true;
        };
    }
}
