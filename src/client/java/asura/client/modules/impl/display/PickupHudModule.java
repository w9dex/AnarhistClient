package asura.client.modules.impl.display;

import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.modules.ModuleManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.Minecraft;
import asura.Asura;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import asura.client.render.font.MsdfText;
import asura.client.render.sdf.SdfRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import java.util.ArrayList;
import java.util.List;

public final class PickupHudModule extends Module {
	private static final class Entry {
		ItemStack stack;
		int count;
		long time;
	}

	private final List<Entry> entries = new ArrayList<>();

	public PickupHudModule() {
		super("PickupHud", "List of picked up items", Category.DISPLAY);
		HudElementRegistry.addLast(Asura.id("pickup"), (g, delta) -> draw(g));
	}

	public static void add(ItemStack stack, int count) {
		PickupHudModule mod = ModuleManager.get(PickupHudModule.class);
		if (mod == null || !mod.enabled || stack.isEmpty() || count <= 0) return;
		Entry entry = null;
		for (Entry e : mod.entries) {
			if (ItemStack.isSameItemSameComponents(e.stack, stack)) entry = e;
		}
		if (entry == null) {
			entry = new Entry();
			entry.stack = stack.copy();
		}
		entry.count += count;
		entry.time = System.currentTimeMillis();
		mod.entries.remove(entry);
		mod.entries.add(entry);
		if (mod.entries.size() > 6) mod.entries.remove(0);
	}

	private void draw(GuiGraphicsExtractor g) {
		if (!enabled || mc.level == null) {
			entries.clear();
			return;
		}
		long now = System.currentTimeMillis();
		entries.removeIf(e -> now - e.time > 3000);
		if (mc.gui.hud.isHidden()) return;
		float y = g.guiHeight() - 50 - entries.size() * 16f;
		float anchorX = g.guiWidth() - 6f, anchorY = g.guiHeight() - 50f;
		g.pose().pushMatrix();
		g.pose().translate(anchorX, anchorY);
		g.pose().scale(asura.client.hud.HudElement.BASE_SCALE, asura.client.hud.HudElement.BASE_SCALE);
		g.pose().translate(-anchorX, -anchorY);
		for (Entry e : entries) {
			// fade out during the last 300 ms
			float alpha = Math.min(1f, (3000 - (now - e.time)) / 300f);
			String text = "+" + e.count + "  " + name(e.stack);
			float width = MsdfText.width(text, 6.2f) + 23f;
			float x = g.guiWidth() - width - 6f;
			SdfRenderer.glass(g, x, y, width, 13.5f, 3.5f, 0x68101014, alpha);
			SdfRenderer.rect(g, x, y, width, 13.5f, 3.5f, fade(0x12FFFFFF, alpha));
			if (alpha > 0.35f) {
				g.pose().pushMatrix();
				g.pose().translate(x + 4f, y + 2.25f);
				g.pose().scale(9f / 16f, 9f / 16f);
				g.item(e.stack, 0, 0);
				g.pose().popMatrix();
			}
			MsdfText.draw(g, text, x + 17f, y + 6.75f - 0.45f * 6.2f, 6.2f, fade(0xFFF2F2F5, alpha));
			y += 16f;
		}
		g.pose().popMatrix();
	}

	private static String name(ItemStack stack) {
		String raw = stack.getHoverName().getString().replaceAll("[^\\x20-\\x7E]", "").trim();
		if (raw.matches(".*[A-Za-z].*")) return raw;
		StringBuilder out = new StringBuilder();
		for (String part : BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().split("_")) {
			if (part.isEmpty()) continue;
			if (!out.isEmpty()) out.append(' ');
			out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
		}
		return out.toString();
	}

	private static int fade(int argb, float alpha) {
		return Math.round((argb >>> 24) * Math.clamp(alpha, 0f, 1f)) << 24 | argb & 0xFFFFFF;
	}
}
