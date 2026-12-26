package asura.client.modules.impl.render;

import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.modules.ModuleManager;
import asura.client.modules.setting.BooleanSetting;
import asura.client.modules.setting.ColorSetting;
import asura.client.modules.setting.ModeSetting;
import asura.client.modules.setting.NumberSetting;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;

/** Sizes are in screen pixels, not GUI pixels. */
public final class CrosshairModule extends Module {
	private final ModeSetting style = add(new ModeSetting("Style", "Cross", "Cross", "Circle", "Square", "Triangle", "Arrow"));
	private final NumberSetting width = add(new NumberSetting("Width", 7, 1, 30, 1));
	private final NumberSetting height = add(new NumberSetting("Height", 7, 1, 30, 1));
	private final NumberSetting gap = add(new NumberSetting("Gap", 3, 0, 20, 1));
	private final NumberSetting thickness = add(new NumberSetting("Thickness", 2, 1, 8, 1));
	private final NumberSetting rotation = add(new NumberSetting("Rotation", 0, 0, 360, 5));
	private final NumberSetting scale = add(new NumberSetting("Scale", 100, 50, 300, 10));
	private final ColorSetting color = add(new ColorSetting("Color", 0xFFFFFF));
	private final BooleanSetting rainbow = add(new BooleanSetting("Rainbow", false));
	private final BooleanSetting outline = add(new BooleanSetting("Outline", true));
	private final BooleanSetting dot = add(new BooleanSetting("Dot", false));
	private final BooleanSetting dynamicAttack = add(new BooleanSetting("Dynamic Attack", false));
	private final BooleanSetting dynamicBow = add(new BooleanSetting("Dynamic Bow", true));
	private final BooleanSetting highlightHostile = add(new BooleanSetting("Highlight Hostile", true));
	private final BooleanSetting highlightPassive = add(new BooleanSetting("Highlight Passive", false));
	private final BooleanSetting highlightPlayers = add(new BooleanSetting("Highlight Players", true));
	private final BooleanSetting attackBar = add(new BooleanSetting("Attack Bar", true));
	private final BooleanSetting cooldownBar = add(new BooleanSetting("Cooldown Bar", true));
	private final BooleanSetting toolWarning = add(new BooleanSetting("Tool Warning", true));
	private final BooleanSetting thirdPerson = add(new BooleanSetting("Third Person", false));

	public CrosshairModule() {
		super("Crosshair", "Custom crosshair", Category.RENDER);
	}

	public static CrosshairModule instance() {
		return ModuleManager.get(CrosshairModule.class);
	}

	/** true if the vanilla crosshair must not be drawn. */
	public boolean render(GuiGraphicsExtractor g) {
		var p = mc.player;
		if (!enabled || p == null) {
			return false;
		}
		if (p.isSpectator() || p.isScoping() || !thirdPerson.get() && !mc.options.getCameraType().isFirstPerson()) {
			return true;
		}
		float attack = p.getAttackStrengthScale(0f);
		int spread = 0;
		if (dynamicAttack.get()) {
			spread = Math.round((1 - attack) * 10);
		}
		if (dynamicBow.get() && p.isUsingItem() && p.getUseItem().getItem() instanceof BowItem) {
			spread = Math.round((1 - BowItem.getPowerForTime(p.getTicksUsingItem())) * 10);
		}
		float gui = (float) mc.getWindow().getGuiScale();
		g.pose().pushMatrix();
		g.pose().translate(mc.getWindow().getGuiScaledWidth() / 2f, mc.getWindow().getGuiScaledHeight() / 2f);
		g.pose().scale(1f / gui, 1f / gui);
		shape(g, spread, targetColor(mc.crosshairPickEntity));
		indicators(g, attack);
		g.pose().popMatrix();
		return true;
	}

	private int targetColor(Entity target) {
		if (target instanceof Player && highlightPlayers.get()) {
			return 0xFFFF55FF;
		}
		if (target instanceof Enemy && highlightHostile.get()) {
			return 0xFFFF3333;
		}
		if (target instanceof Animal && highlightPassive.get()) {
			return 0xFF33FF55;
		}
		if (!rainbow.get()) {
			return color.getArgb();
		}
		float hue = (System.currentTimeMillis() % 3000L) / 3000f;
		return 0xFF000000 | java.awt.Color.HSBtoRGB(hue, 1f, 1f);
	}

	private void shape(GuiGraphicsExtractor c, int spread, int argb) {
		List<int[]> rects = new ArrayList<>();
		int w = width.getInt() + spread, h = height.getInt() + spread, t = thickness.getInt();
		int g = gap.getInt() + spread, o = t / 2;
		switch (style.index()) {
			case 0 -> {
				rects.add(new int[]{-g - width.getInt(), -o, -g, t - o});
				rects.add(new int[]{g, -o, g + width.getInt(), t - o});
				rects.add(new int[]{-o, -g - height.getInt(), t - o, -g});
				rects.add(new int[]{-o, g, t - o, g + height.getInt()});
			}
			case 1 -> circle(rects, w, t);
			case 2 -> {
				rects.add(new int[]{-w, -h, w, -h + t});
				rects.add(new int[]{-w, h - t, w, h});
				rects.add(new int[]{-w, -h + t, -w + t, h - t});
				rects.add(new int[]{w - t, -h + t, w, h - t});
			}
			case 3 -> {
				line(rects, 0, -h, -w, h, t);
				line(rects, 0, -h, w, h, t);
				line(rects, -w, h, w, h, t);
			}
			default -> {
				line(rects, 0, spread, -w, h, t);
				line(rects, 0, spread, w, h, t);
			}
		}
		c.pose().pushMatrix();
		c.pose().scale(scale.getFloat() / 100f, scale.getFloat() / 100f);
		c.pose().pushMatrix();
		c.pose().rotate((float) Math.toRadians(rotation.getFloat()));
		if (outline.get()) {
			for (int[] r : rects) {
				c.fill(r[0] - 1, r[1] - 1, r[2] + 1, r[3] + 1, 0xFF000000);
			}
		}
		for (int[] r : rects) {
			c.fill(r[0], r[1], r[2], r[3], argb);
		}
		c.pose().popMatrix();
		if (dot.get()) {
			int d = Math.max(2, t), a = -d / 2;
			if (outline.get()) {
				c.fill(a - 1, a - 1, a + d + 1, a + d + 1, 0xFF000000);
			}
			c.fill(a, a, a + d, a + d, argb);
		}
		c.pose().popMatrix();
	}

	private static void circle(List<int[]> rects, int radius, int t) {
		int inner = Math.max(0, radius - t);
		for (int y = -radius; y < radius; y++) {
			double cy = y + 0.5;
			int out = (int) Math.round(Math.sqrt(Math.max(0, radius * radius - cy * cy)));
			int in = (int) Math.round(Math.sqrt(Math.max(0, inner * inner - cy * cy)));
			if (in == 0) {
				rects.add(new int[]{-out, y, out, y + 1});
			} else {
				rects.add(new int[]{-out, y, -in, y + 1});
				rects.add(new int[]{in, y, out, y + 1});
			}
		}
	}

	private static void line(List<int[]> rects, int x0, int y0, int x1, int y1, int t) {
		int steps = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
		for (int i = 0; i <= steps; i++) {
			int x = Math.round(x0 + (x1 - x0) * (i / (float) steps)) - t / 2;
			int y = Math.round(y0 + (y1 - y0) * (i / (float) steps)) - t / 2;
			rects.add(new int[]{x, y, x + t, y + t});
		}
	}

	private void indicators(GuiGraphicsExtractor c, float attack) {
		var p = mc.player;
		int y = 20;
		if (attackBar.get() && attack < 1) {
			y = bar(c, y, attack, 0xFFFFFFFF);
		}
		ItemStack stack = p.getMainHandItem();
		if (cooldownBar.get()) {
			float left = p.getCooldowns().getCooldownPercent(stack, 0f);
			if (left > 0) {
				y = bar(c, y, left, 0xFF55AAFF);
			}
		}
		if (toolWarning.get() && stack.isDamageableItem()) {
			float left = (stack.getMaxDamage() - stack.getDamageValue()) / (float) stack.getMaxDamage();
			if (left < 0.1f) {
				bar(c, y, left * 10, 0xFFFF3333);
			}
		}
	}

	private static int bar(GuiGraphicsExtractor c, int y, float part, int color) {
		c.fill(-13, y - 1, 13, y + 4, 0xA0000000);
		c.fill(-12, y, -12 + Math.round(24 * Math.max(0, Math.min(1, part))), y + 3, color);
		return y + 7;
	}
}
