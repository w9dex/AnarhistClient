package asura.client.modules.impl.display;

import asura.client.hud.HudElement;
import asura.client.hud.HudManager;
import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.render.font.MsdfText;
import asura.client.render.sdf.SdfRenderer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** One horizontal bar: icon and remaining durability of every worn piece. */
public final class ArmorHudModule extends Module {
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	private static final float HEIGHT = 15f, ICON = 9f, SIZE = 6.5f, PAD = 5f, ICON_GAP = 2.5f, ITEM_GAP = 6f;

	public ArmorHudModule() {
		super("ArmorHud", "Worn armor and its durability", Category.DISPLAY);
		HudManager.register(new Hud(this));
	}

	private static List<ItemStack> worn() {
		List<ItemStack> out = new ArrayList<>();
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			for (EquipmentSlot slot : SLOTS) {
				ItemStack stack = mc.player.getItemBySlot(slot);
				if (!stack.isEmpty()) {
					out.add(stack);
				}
			}
		}
		// a sample while the chat is open, so the empty bar can still be moved
		if (out.isEmpty() && mc.gui.screen() instanceof ChatScreen) {
			out.add(new ItemStack(Items.DIAMOND_HELMET));
			out.add(new ItemStack(Items.DIAMOND_CHESTPLATE));
			out.add(new ItemStack(Items.DIAMOND_LEGGINGS));
			out.add(new ItemStack(Items.DIAMOND_BOOTS));
		}
		return out;
	}

	private static String durability(ItemStack stack) {
		return stack.isDamageableItem() ? String.valueOf(stack.getMaxDamage() - stack.getDamageValue()) : "";
	}

	private static float itemWidth(ItemStack stack) {
		String text = durability(stack);
		return ICON + (text.isEmpty() ? 0f : ICON_GAP + MsdfText.width(text, SIZE));
	}

	private static final class Hud extends HudElement {
		private Hud(Module module) {
			super("armor", module, 6f, 100f);
		}

		@Override
		public boolean isVisible() {
			return module.enabled && !worn().isEmpty();
		}

		@Override
		public float width() {
			float width = PAD * 2;
			List<ItemStack> items = worn();
			for (ItemStack stack : items) {
				width += itemWidth(stack) + ITEM_GAP;
			}
			return items.isEmpty() ? width : width - ITEM_GAP;
		}

		@Override
		public float height() {
			return HEIGHT;
		}

		@Override
		public void render(GuiGraphicsExtractor g, float x, float y, float alpha) {
			List<ItemStack> items = worn();
			if (items.isEmpty()) {
				return;
			}
			float width = width();
			SdfRenderer.shadow(g, x, y, width, HEIGHT, 4.5f, fade(0x6E000000, alpha));
			SdfRenderer.glass(g, x, y, width, HEIGHT, 4.5f, 0xB808080B, alpha);
			SdfRenderer.rect(g, x, y, width, HEIGHT, 4.5f, fade(0x26000000, alpha));
			float cx = x + PAD;
			for (ItemStack stack : items) {
				if (alpha > 0.35f) {
					g.pose().pushMatrix();
					g.pose().translate(cx, y + (HEIGHT - ICON) / 2f);
					g.pose().scale(ICON / 16f, ICON / 16f);
					g.item(stack, 0, 0);
					g.pose().popMatrix();
				}
				MsdfText.draw(g, durability(stack), cx + ICON + ICON_GAP, y + HEIGHT / 2f - 0.45f * SIZE, SIZE,
						fade(0xFFF2F2F5, alpha));
				cx += itemWidth(stack) + ITEM_GAP;
			}
		}

		private static int fade(int argb, float alpha) {
			return Math.round((argb >>> 24) * Math.clamp(alpha, 0f, 1f)) << 24 | argb & 0xFFFFFF;
		}
	}
}
