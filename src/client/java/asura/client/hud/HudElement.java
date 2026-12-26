package asura.client.hud;

import asura.client.config.ConfigManager;
import asura.client.modules.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public abstract class HudElement {
	public final String id;
	public final Module module;
	public final float defaultX;
	public final float defaultY;

	protected float x;
	protected float y;
	protected float anim;
	private float scale = 1f;

	/** The whole HUD is drawn 15% smaller than its design size; the user's 100% means this size. */
	public static final float BASE_SCALE = 0.85f;
	public static final float MIN_SCALE = 0.5f, MAX_SCALE = 2f, SCALE_STEP = 0.05f;

	protected HudElement(String id, Module module, float defaultX, float defaultY) {
		this.id = id;
		this.module = module;
		this.defaultX = defaultX;
		this.defaultY = defaultY;
		this.x = defaultX;
		this.y = defaultY;
		this.anim = module.enabled ? 1f : 0f;
	}

	public float x() {
		return x;
	}

	public float y() {
		return y;
	}

	public void setPosition(float x, float y) {
		if (Float.compare(this.x, x) != 0 || Float.compare(this.y, y) != 0) {
			this.x = x;
			this.y = y;
			ConfigManager.markDirty();
		}
	}

	public float scale() {
		return scale;
	}

	/** Size of the element, 1 = 100%. Snapped to 5% steps. */
	public void setScale(float value) {
		if (!Float.isFinite(value)) value = 1f;
		float snapped = Math.round(Math.max(MIN_SCALE, Math.min(MAX_SCALE, value)) / SCALE_STEP) * SCALE_STEP;
		if (Float.compare(scale, snapped) != 0) {
			scale = snapped;
			ConfigManager.markDirty();
		}
	}

	public float renderScale() {
		return scale * BASE_SCALE;
	}

	public float scaledWidth() {
		return width() * renderScale();
	}

	public float scaledHeight() {
		return height() * renderScale();
	}

	/** Title shown in the chat size panel. */
	public String title() {
		return module.name;
	}

	public void resetPosition() {
		setPosition(defaultX, defaultY);
		setScale(1f);
	}

	public void snapAnim() {
		this.anim = module.enabled ? 1f : 0f;
	}

	public boolean isVisible() {
		return module.enabled;
	}

	public float clampedX(int screenWidth) {
		return Math.max(0f, Math.min(Math.max(0f, screenWidth - scaledWidth()), x));
	}

	public float clampedY(int screenHeight) {
		return Math.max(0f, Math.min(Math.max(0f, screenHeight - scaledHeight()), y));
	}

	public abstract float width();

	public abstract float height();

	public abstract void render(GuiGraphicsExtractor graphics, float drawX, float drawY, float alpha);

	protected static Minecraft mc() {
		return Minecraft.getInstance();
	}
}
