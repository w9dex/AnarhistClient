package dev.features.player;

import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.entity.player.DropItemsEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.KeybindSetting;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Locks inventory slots so the items in them cannot be thrown, moved or swapped by accident. Hover a
 * slot in any inventory and press the lock key to lock or unlock it.
 */
public class LockSlot extends Module {
    private final KeybindSetting key = add(new KeybindSetting("Lock Key", "Hover a slot in the inventory and press this to lock or unlock it", 76));
    private final BooleanSetting moving = add(new BooleanSetting("Block Moving", "Locked items also cannot be picked up or moved", true));
    private final BooleanSetting dropping = add(new BooleanSetting("Block Dropping", "Locked items cannot be thrown out with Q", true));

    private final Set<Integer> locked = new TreeSet<>();
    private boolean loaded;

    public LockSlot() {
        super("LockSlot", "Locks inventory slots so their items cannot be thrown or moved by accident", Category.PLAYER);
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("locked_slots.txt");
    }

    private void load() {
        if (loaded) return;
        loaded = true;
        try {
            if (Files.exists(file())) {
                for (String line : Files.readAllLines(file(), StandardCharsets.UTF_8)) {
                    try {
                        locked.add(Integer.parseInt(line.trim()));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void save() {
        try {
            List<String> lines = new ArrayList<>();
            for (int i : locked) lines.add(String.valueOf(i));
            Files.createDirectories(file().getParent());
            Files.write(file(), lines, StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }

    private static @Nullable LockSlot active() {
        LockSlot self = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(LockSlot.class);
        return self != null && self.isEnabled() ? self : null;
    }

    /** The player inventory index behind a screen slot, or -1 for a container's own slot. */
    private static int inventoryIndex(@Nullable Slot slot) {
        return slot != null && slot.container instanceof Inventory ? slot.getContainerSlot() : -1;
    }

    public boolean isLocked(int index) {
        load();
        return index >= 0 && locked.contains(index);
    }

    /** Called from the container screen: toggles the hovered slot's lock when the key is pressed. */
    public static boolean keyPressed(int pressed, @Nullable Slot hovered) {
        LockSlot self = active();
        if (self == null || pressed != self.key.get() || pressed == KeybindSetting.NONE) return false;
        int index = inventoryIndex(hovered);
        if (index < 0) return false;
        self.load();
        if (!self.locked.remove(index)) self.locked.add(index);
        self.save();
        return true;
    }

    /** Called from the container screen before a click goes through; true cancels it. */
    public static boolean blocks(@Nullable Slot slot, int button, ContainerInput input) {
        LockSlot self = active();
        if (self == null) return false;
        if (input == ContainerInput.SWAP && self.isLocked(button)) return true;
        if (!self.isLocked(inventoryIndex(slot))) return false;
        if (input == ContainerInput.THROW) return self.dropping.isEnabled();
        return self.moving.isEnabled();
    }

    /** A small lock drawn over locked slots. */
    public static void draw(GuiGraphicsExtractor graphics, Slot slot) {
        LockSlot self = active();
        if (self == null || !self.isLocked(inventoryIndex(slot))) return;
        int x = slot.x;
        int y = slot.y;
        graphics.fill(x, y, x + 16, y + 16, 0x30FF4A4A);
        // padlock: body and shackle
        graphics.fill(x + 10, y + 1, x + 15, y + 5, 0xFF1A1A1A);
        graphics.fill(x + 11, y + 2, x + 14, y + 5, 0xFFFFD34D);
        graphics.fill(x + 12, y + 3, x + 13, y + 5, 0xFF1A1A1A);
        graphics.fill(x + 9, y + 5, x + 16, y + 10, 0xFF1A1A1A);
        graphics.fill(x + 10, y + 6, x + 15, y + 9, 0xFFFFD34D);
    }

    @EventHandler
    private void onDrop(DropItemsEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!dropping.isEnabled() || mc.player == null) return;
        if (isLocked(mc.player.getInventory().getSelectedSlot())) event.setCancelled(true);
    }
}
