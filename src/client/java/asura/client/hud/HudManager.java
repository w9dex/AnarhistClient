package asura.client.hud;

import asura.client.bind.Keys;
import asura.Asura;
import asura.client.config.ConfigManager;
import asura.client.render.font.MsdfText;
import asura.client.render.sdf.SdfRenderer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;

public final class HudManager {
	private static final int ACCENT = 0xFF6D70F2;
	private static final int CELL = 10;
	private static final float MENU_W = 130f, MENU_H = 16f, MENU_Y = 4f;
	private static final String[] MODES = {"Free", "Grid"};

	private static final List<HudElement> ELEMENTS = new ArrayList<>();
	private static final List<HudElement> VIEW = Collections.unmodifiableList(ELEMENTS);

	private static final float PANEL_W = 122f, PANEL_H = 36f, PANEL_GAP = 4f;
	private static final float TRACK_X = 24f, TRACK_W = PANEL_W - TRACK_X * 2f, CONTROL_Y = 25f, BUTTON = 5.5f;
	private static final float CLICK_SLOP = 2.5f;

	private static HudElement dragging;
	private static HudElement selected;
	private static float panelX, panelY;
	private static boolean sliding;
	private static boolean moved;
	private static double pressX, pressY;
	private static float dragOffsetX;
	private static float dragOffsetY;
	private static boolean grid;
	private static boolean menuOpen;
	private static long lastNanos = System.nanoTime();
	private static boolean registered;

	private HudManager() {
	}

	public static void init() {
		if (registered) {
			return;
		}
		registered = true;
		HudElementRegistry.addLast(Asura.id("hud"), (graphics, deltaTracker) -> renderHud(graphics));
	}

	public static void register(HudElement element) {
		ELEMENTS.add(element);
	}

	public static void clear() {
		ELEMENTS.clear();
		dragging = null;
		selected = null;
		sliding = false;
	}

	public static List<HudElement> all() {
		return VIEW;
	}

	public static HudElement get(String id) {
		for (HudElement element : ELEMENTS) {
			if (element.id.equalsIgnoreCase(id)) {
				return element;
			}
		}
		return null;
	}

	public static boolean isGrid() {
		return grid;
	}

	public static void setGrid(boolean value) {
		if (grid != value) {
			grid = value;
			ConfigManager.markDirty();
		}
	}

	public static boolean isDragging() {
		return dragging != null || sliding;
	}

	public static void endDrag() {
		menuOpen = false;
		selected = null;
		sliding = false;
		if (dragging != null) {
			dragging = null;
			ConfigManager.markDirty();
		}
	}

	public static void renderHud(GuiGraphicsExtractor graphics) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.gui.hud.isHidden()) {
			return;
		}
		if (mc.gui.screen() instanceof ChatScreen) {
			return;
		}
		float dt = stepDt();
		float k = 1f - (float) Math.exp(-dt * 14f);
		int sw = mc.getWindow().getGuiScaledWidth();
		int sh = mc.getWindow().getGuiScaledHeight();

		for (HudElement element : ELEMENTS) {
			element.anim += ((element.isVisible() ? 1f : 0f) - element.anim) * k;
			if (element.anim <= 0.01f) {
				continue;
			}
			draw(graphics, element, sw, sh);
		}
	}

	public static void renderChatEditor(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.gui.hud.isHidden()) {
			return;
		}
		float dt = stepDt();
		float k = 1f - (float) Math.exp(-dt * 14f);

		int sw = mc.getWindow().getGuiScaledWidth();
		int sh = mc.getWindow().getGuiScaledHeight();

		if (dragging != null && moved) {
			updateDragPosition(mouseX, mouseY, sw, sh);
		}

		// the grid is visible only while something is dragged over it
		if (grid && dragging != null && moved) {
			drawGrid(graphics, sw, sh);
		}

		for (HudElement element : ELEMENTS) {
			element.anim += ((element.isVisible() ? 1f : 0f) - element.anim) * k;
			if (element.anim <= 0.01f) {
				continue;
			}
			draw(graphics, element, sw, sh);
		}

		drawSizePanel(graphics, sw, sh);
		drawMenu(graphics, sw);
	}

	private static void draw(GuiGraphicsExtractor g, HudElement element, int sw, int sh) {
		float x = element.clampedX(sw), y = element.clampedY(sh), scale = element.renderScale();
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		g.pose().translate(-x, -y);
		element.render(g, x, y, element.anim);
		g.pose().popMatrix();
	}

	/**
	 * Opens the size panel under the element, or above it when there is no room below. The position is fixed here
	 * once: if it followed the element's size, the buttons and the slider would run away from the cursor.
	 */
	private static void select(HudElement element, int sw, int sh) {
		selected = element;
		sliding = false;
		float ex = element.clampedX(sw), ey = element.clampedY(sh);
		panelX = clamp(ex + (element.scaledWidth() - PANEL_W) / 2f, 2f, Math.max(2f, sw - PANEL_W - 2f));
		panelY = ey + element.scaledHeight() + PANEL_GAP;
		if (panelY + PANEL_H > sh - 16f) {
			panelY = Math.max(2f, ey - PANEL_H - PANEL_GAP);
		}
	}

	private static void drawSizePanel(GuiGraphicsExtractor g, int sw, int sh) {
		if (selected != null && !selected.isVisible()) {
			selected = null;
			sliding = false;
		}
		if (selected == null) {
			return;
		}
		float x = panelX, y = panelY;
		SdfRenderer.shadow(g, x, y, PANEL_W, PANEL_H, 6f, 0x6E000000);
		SdfRenderer.glass(g, x, y, PANEL_W, PANEL_H, 6f, 0xE608080B, 1f);
		SdfRenderer.outline(g, x, y, PANEL_W, PANEL_H, 6f, 0x24FFFFFF);

		String percent = Math.round(selected.scale() * 100f) + "%";
		MsdfText.draw(g, selected.title() + " Size", x + 8f, y + 6.5f, 7f, 0xFFF2F2F5);
		MsdfText.draw(g, percent, x + PANEL_W - 8f - MsdfText.width(percent, 7f), y + 6.5f, 7f, 0xFF8C8C94);

		float cy = y + CONTROL_Y;
		button(g, x + 13f, cy, false);
		button(g, x + PANEL_W - 13f, cy, true);

		float t = (selected.scale() - HudElement.MIN_SCALE) / (HudElement.MAX_SCALE - HudElement.MIN_SCALE);
		float tx = x + TRACK_X;
		SdfRenderer.rect(g, tx, cy - 1.5f, TRACK_W, 3f, 1.5f, 0xFF2A2A31);
		SdfRenderer.rect(g, tx, cy - 1.5f, Math.max(3f, TRACK_W * t), 3f, 1.5f, 0xFFF2F2F5);
		SdfRenderer.rect(g, tx + TRACK_W * t - 3.5f, cy - 3.5f, 7f, 7f, 3.5f, 0xFFFFFFFF);
	}

	private static void button(GuiGraphicsExtractor g, float cx, float cy, boolean plus) {
		SdfRenderer.rect(g, cx - BUTTON, cy - BUTTON, BUTTON * 2f, BUTTON * 2f, BUTTON, 0xFF2A2A31);
		SdfRenderer.rect(g, cx - 2.5f, cy - 0.5f, 5f, 1f, 0.5f, 0xFFF2F2F5);
		if (plus) {
			SdfRenderer.rect(g, cx - 0.5f, cy - 2.5f, 1f, 5f, 0.5f, 0xFFF2F2F5);
		}
	}

	/** True when the click landed on the open size panel. */
	private static boolean panelClicked(double mx, double my, int button, int sw, int sh) {
		if (selected == null) {
			return false;
		}
		if (mx < panelX || mx > panelX + PANEL_W || my < panelY || my > panelY + PANEL_H) {
			return false;
		}
		double lx = mx - panelX, ly = my - panelY;
		if (button == Keys.MOUSE_LEFT && Math.abs(ly - CONTROL_Y) <= BUTTON + 1f) {
			if (Math.abs(lx - 13f) <= BUTTON) {
				selected.setScale(selected.scale() - HudElement.SCALE_STEP);
			} else if (Math.abs(lx - (PANEL_W - 13f)) <= BUTTON) {
				selected.setScale(selected.scale() + HudElement.SCALE_STEP);
			} else if (lx >= TRACK_X - 3f && lx <= TRACK_X + TRACK_W + 3f) {
				sliding = true;
				slide(mx);
			}
		}
		return true;
	}

	private static void slide(double mx) {
		float t = clamp(((float) mx - panelX - TRACK_X) / TRACK_W, 0f, 1f);
		selected.setScale(HudElement.MIN_SCALE + t * (HudElement.MAX_SCALE - HudElement.MIN_SCALE));
	}

	private static boolean inRow(double mx, double my, int sw, int row) {
		float x = (sw - MENU_W) / 2f, y = MENU_Y + row * MENU_H;
		return mx >= x && mx < x + MENU_W && my >= y && my < y + MENU_H;
	}

	public static boolean mouseClicked(double mx, double my, int button) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.gui.hud.isHidden()) {
			return false;
		}
		int sw = mc.getWindow().getGuiScaledWidth();
		int sh = mc.getWindow().getGuiScaledHeight();
		// the list opens with the right button on the header
		if (inRow(mx, my, sw, 0)) {
			if (button == Keys.MOUSE_RIGHT) {
				menuOpen = !menuOpen;
			}
			return true;
		}
		if (menuOpen) {
			menuOpen = false;
			for (int i = 0; i < MODES.length; i++) {
				if (button == Keys.MOUSE_LEFT && inRow(mx, my, sw, i + 1)) {
					setGrid(i == 1);
					return true;
				}
			}
		}
		if (panelClicked(mx, my, button, sw, sh)) {
			return true;
		}
		HudElement hit = elementAt(mx, my, sw, sh);
		if (hit == null) {
			selected = null;
			return false;
		}
		if (button == Keys.MOUSE_RIGHT) {
			select(hit, sw, sh);
			return true;
		}
		if (button != Keys.MOUSE_LEFT) {
			return false;
		}
		dragging = hit;
		moved = false;
		pressX = mx;
		pressY = my;
		dragOffsetX = (float) mx - hit.clampedX(sw);
		dragOffsetY = (float) my - hit.clampedY(sh);
		return true;
	}

	private static HudElement elementAt(double mx, double my, int sw, int sh) {
		for (int i = ELEMENTS.size() - 1; i >= 0; i--) {
			HudElement element = ELEMENTS.get(i);
			if (!element.isVisible()) {
				continue;
			}
			float ex = element.clampedX(sw);
			float ey = element.clampedY(sh);
			if (mx >= ex && mx <= ex + element.scaledWidth() && my >= ey && my <= ey + element.scaledHeight()) {
				return element;
			}
		}
		return null;
	}

	public static void mouseMoved(double mx, double my) {
		Minecraft mc = Minecraft.getInstance();
		int sw = mc.getWindow().getGuiScaledWidth();
		int sh = mc.getWindow().getGuiScaledHeight();
		if (sliding && selected != null) {
			slide(mx);
			return;
		}
		if (dragging == null) {
			return;
		}
		// a press that stays in place is a click and opens the size panel
		if (!moved && Math.hypot(mx - pressX, my - pressY) < CLICK_SLOP) {
			return;
		}
		moved = true;
		selected = null;
		updateDragPosition(mx, my, sw, sh);
	}

	public static boolean mouseReleased(double mx, double my, int button) {
		if (button != Keys.MOUSE_LEFT) {
			return false;
		}
		if (sliding) {
			sliding = false;
			return true;
		}
		if (dragging == null) {
			return false;
		}
		mouseMoved(mx, my);
		if (!moved) {
			select(dragging, Minecraft.getInstance().getWindow().getGuiScaledWidth(), Minecraft.getInstance().getWindow().getGuiScaledHeight());
		}
		dragging = null;
		menuOpen = false;
		ConfigManager.markDirty();
		return true;
	}

	private static void updateDragPosition(double mx, double my, int sw, int sh) {
		if (dragging == null) {
			return;
		}
		float x = (float) mx - dragOffsetX;
		float y = (float) my - dragOffsetY;
		if (grid) {
			x = Math.round(x / CELL) * CELL;
			y = Math.round(y / CELL) * CELL;
		}
		dragging.setPosition(clamp(x, 0f, Math.max(0f, sw - dragging.scaledWidth())),
			clamp(y, 0f, Math.max(0f, sh - dragging.scaledHeight())));
	}

	private static void drawGrid(GuiGraphicsExtractor g, int sw, int sh) {
		int line = 0x306D70F2;
		for (int x = CELL; x < sw; x += CELL) {
			SdfRenderer.rect(g, x, 0f, 0.5f, sh, 0f, line);
		}
		for (int y = CELL; y < sh; y += CELL) {
			SdfRenderer.rect(g, 0f, y, sw, 0.5f, 0f, line);
		}
	}

	private static void drawMenu(GuiGraphicsExtractor g, int sw) {
		drawRow(g, sw, 0, "Mode: " + MODES[grid ? 1 : 0], false);
		if (!menuOpen) {
			return;
		}
		for (int i = 0; i < MODES.length; i++) {
			drawRow(g, sw, i + 1, MODES[i], grid == (i == 1));
		}
	}

	private static void drawRow(GuiGraphicsExtractor g, int sw, int row, String label, boolean selected) {
		float x = (sw - MENU_W) / 2f, y = MENU_Y + row * MENU_H;
		SdfRenderer.glass(g, x, y, MENU_W, MENU_H, 4f, 0xD0080809, 1f);
		float tw = MsdfText.width(label, 7f);
		MsdfText.draw(g, label, x + (MENU_W - tw) / 2f, y + MENU_H / 2f - 0.45f * 7f, 7f, selected ? ACCENT : 0xFFD6D6DE);
	}

	private static float stepDt() {
		long now = System.nanoTime();
		float dt = Math.min(0.1f, (now - lastNanos) / 1e9f);
		lastNanos = now;
		return dt;
	}

	private static float clamp(float v, float lo, float hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	private static int withAlpha(int argb, float mul) {
		int a = Math.round((argb >>> 24) * clamp(mul, 0f, 1f));
		return (a << 24) | (argb & 0xFFFFFF);
	}
}
