package asura.client.render.font;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** A value whose changed characters roll up into place, like in the previous HUD. Keep one instance per value. */
public final class RollingText {
	private static final float ROLL_TIME = 0.26f;
	private static final float TRAVEL = 0.85f;

	private String current = "";
	private String previous = "";
	private float progress = 1f;
	private long lastNanos = System.nanoTime();

	/** Draws the value vertically centred on centerY and returns its width. */
	public float draw(GuiGraphicsExtractor g, String text, float x, float centerY, float size, int color) {
		long now = System.nanoTime();
		float dt = Math.min(0.1f, (now - lastNanos) / 1e9f);
		lastNanos = now;
		if (!text.equals(current)) {
			previous = current;
			current = text;
			progress = previous.isEmpty() ? 1f : 0f;
		}
		progress = Math.min(1f, progress + dt / ROLL_TIME);

		float top = centerY - 0.45f * size;
		float width = MsdfText.width(current, size);
		if (progress >= 1f) {
			MsdfText.draw(g, current, x, top, size, color);
			return width;
		}

		float left = 1f - progress;
		float eased = 1f - left * left * left;
		float clipWidth = Math.max(width, MsdfText.width(previous, size));
		g.enableScissor((int) Math.floor(x - 1f), (int) Math.floor(centerY - size * 0.75f),
			(int) Math.ceil(x + clipWidth + 1f), (int) Math.ceil(centerY + size * 0.75f));
		float newX = x;
		float oldX = x;
		int length = Math.max(current.length(), previous.length());
		for (int i = 0; i < length; i++) {
			String next = i < current.length() ? current.substring(i, i + 1) : "";
			String old = i < previous.length() ? previous.substring(i, i + 1) : "";
			if (next.equals(old)) {
				MsdfText.draw(g, next, newX, top, size, color);
			} else {
				MsdfText.draw(g, old, oldX, top - size * TRAVEL * eased, size, fade(color, 1f - eased));
				MsdfText.draw(g, next, newX, top + size * TRAVEL * (1f - eased), size, fade(color, eased));
			}
			newX += MsdfText.width(next, size);
			oldX += MsdfText.width(old, size);
		}
		g.disableScissor();
		return width;
	}

	private static int fade(int argb, float alpha) {
		return Math.round((argb >>> 24) * Math.max(0f, Math.min(1f, alpha))) << 24 | argb & 0xFFFFFF;
	}
}
