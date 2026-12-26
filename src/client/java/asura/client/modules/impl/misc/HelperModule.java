package asura.client.modules.impl.misc;

import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.modules.ModuleManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.Minecraft;
import asura.Asura;
import asura.client.modules.setting.BooleanSetting;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Items;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

public final class HelperModule extends Module {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("asura-locks.txt");
	private static final Set<Integer> LOCKED = new TreeSet<>();
	public static KeyMapping lockKey;

	private final BooleanSetting spawners = add(new BooleanSetting("Spawner Icons", true));

	public HelperModule() {
		super("Helper", "Slot locks (K) and mob icons on spawners", Category.MISC);
		lockKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.asura.lock_slot", InputConstants.KEY_K,
				KeyMapping.Category.register(Asura.id("helper"))));
		// swallow the drop key before the game handles it, while a locked slot is in hand
		ClientTickEvents.START_CLIENT_TICK.register(client -> {
			if (client.player != null && isLocked(client.player.getInventory().getSelectedSlot())) {
				while (client.options.keyDrop.consumeClick()) {
					// ignored
				}
			}
		});
		try {
			if (Files.exists(FILE)) {
				for (String line : Files.readAllLines(FILE)) {
					if (line.matches("\\d{1,2}")) LOCKED.add(Integer.parseInt(line));
				}
			}
		} catch (IOException e) {
			System.err.println("[Asura] locks: " + e);
		}
	}

	@Override
	protected boolean defaultEnabled() {
		return true;
	}

	private static HelperModule active() {
		HelperModule mod = ModuleManager.get(HelperModule.class);
		return mod != null && mod.enabled ? mod : null;
	}

	/** Player inventory index: 0-8 hotbar, 40 offhand. */
	public static boolean isLocked(int index) {
		return active() != null && LOCKED.contains(index);
	}

	private static boolean isPlayerSlot(Slot slot) {
		return slot != null && slot.container instanceof Inventory
				&& !(Minecraft.getInstance().gui.screen() instanceof CreativeModeInventoryScreen);
	}

	public static boolean isSlotLocked(Slot slot) {
		return isPlayerSlot(slot) && isLocked(slot.getContainerSlot());
	}

	public static boolean toggle(Slot slot) {
		if (active() == null || !isPlayerSlot(slot)) return false;
		Integer index = slot.getContainerSlot();
		if (!LOCKED.remove(index)) LOCKED.add(index);
		try {
			Files.write(FILE, LOCKED.stream().map(String::valueOf).toList());
		} catch (IOException e) {
			System.err.println("[Asura] locks: " + e);
		}
		return true;
	}

	public static boolean blocksClick(AbstractContainerMenu menu, int slotId, int button, ContainerInput type) {
		if (active() == null) return false;
		if (slotId >= 0 && slotId < menu.slots.size() && isSlotLocked(menu.getSlot(slotId))) return true;
		if (type == ContainerInput.SWAP && isLocked(button)) return true;
		if (type == ContainerInput.PICKUP_ALL) {
			for (Slot slot : menu.slots) {
				if (isSlotLocked(slot) && ItemStack.isSameItemSameComponents(slot.getItem(), menu.getCarried())) return true;
			}
		}
		return false;
	}

	public static void drawLock(GuiGraphicsExtractor c, int x, int y) {
		int color = 0xFF6D70F2;
		c.fill(x, y, x + 16, y + 16, 0x306D70F2);
		c.fill(x + 10, y, x + 14, y + 1, color);
		c.fill(x + 9, y + 1, x + 10, y + 4, color);
		c.fill(x + 14, y + 1, x + 15, y + 4, color);
		c.fill(x + 8, y + 3, x + 16, y + 9, color);
		c.fill(x + 11, y + 5, x + 13, y + 7, 0xFF000000);
	}

	public static void drawSpawner(GuiGraphicsExtractor g, ItemStack stack, int x, int y) {
		HelperModule mod = active();
		if (mod == null || !mod.spawners.get() || !stack.is(Items.SPAWNER)) return;
		if (!(encode(DataComponents.BLOCK_ENTITY_DATA, stack) instanceof CompoundTag data)) return;
		String mob = data.getCompoundOrEmpty("SpawnData").getCompoundOrEmpty("entity").getStringOr("id", "");
		if (mob.isEmpty()) {
			mob = data.getListOrEmpty("SpawnPotentials").getCompoundOrEmpty(0)
					.getCompoundOrEmpty("data").getCompoundOrEmpty("entity").getStringOr("id", "");
		}
		Identifier id = Identifier.tryParse(mob);
		if (mob.isEmpty() || id == null) return;
		var egg = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath(id.getNamespace(), id.getPath() + "_spawn_egg"));
		if (egg.isEmpty()) return;
		g.pose().pushMatrix();
		g.pose().translate(x + 3, y + 3);
		g.pose().scale(0.625f, 0.625f);
		g.item(new ItemStack(egg.get()), 0, 0);
		g.pose().popMatrix();
	}

	private static <T> Tag encode(DataComponentType<T> type, ItemStack stack) {
		T value = stack.get(type);
		return value == null ? null : type.codecOrThrow().encodeStart(NbtOps.INSTANCE, value).result().orElse(null);
	}
}
