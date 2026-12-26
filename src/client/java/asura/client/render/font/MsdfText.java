package asura.client.render.font;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2f;

public final class MsdfText {
	private MsdfText() {
	}

	public static void draw(GuiGraphicsExtractor graphics, String text, float x, float y, float size, int color) {
		draw(graphics, MsdfFonts.MAIN, text, x, y, size, color);
	}

	public static void icon(GuiGraphicsExtractor graphics, String icon, float x, float y, float size, int color) {

		float scale = (float) net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale();
		float k = 7f / 6f;
		float left = -1f / 12f;
		float top = MsdfFont.BASELINE - 0.8833333f;
		float cx = x + (left + k / 2f) * size;
		float cy = y + (top + k / 2f) * size;
		float box = Math.max(1f, Math.round(k * size * scale));
		float bx = Math.round(cx * scale - box / 2f);
		float by = Math.round(cy * scale - box / 2f);
		float s = box / scale / k;
		draw(graphics, MsdfFonts.ICONS, icon, bx / scale - left * s, by / scale - top * s, s, color);
	}

	public static void logo(GuiGraphicsExtractor graphics, float x, float y, float size, int color) {
		draw(graphics, MsdfFonts.LOGO, "\uE000", x, y, size, color);
	}

	private static void draw(GuiGraphicsExtractor graphics, MsdfFont font, String text, float x, float y, float size, int color) {
		if (text.isEmpty() || color >>> 24 == 0) {
			return;
		}
		graphics.guiRenderState.addGuiElement(MsdfTextRenderState.of(new Matrix3x2f(graphics.pose()), font, text, x, y, size, color, graphics.scissorStack.peek()));
	}

	public static float width(String text, float size) {
		return MsdfFonts.MAIN.width(text, size);
	}
}
