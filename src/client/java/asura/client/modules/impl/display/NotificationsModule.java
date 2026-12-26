package asura.client.modules.impl.display;

import asura.client.hud.HudElement;
import asura.client.hud.HudManager;
import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.modules.ModuleManager;
import asura.client.render.font.MsdfText;
import asura.client.render.sdf.SdfRenderer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;

public final class NotificationsModule extends Module {
	private static final long LIFE = 2000, FADE = 250;
	private static final int MAX = 5;
	private static final float HEIGHT = 17.5f, GAP = 2f, SIZE = 7f;
	private static final int TEXT = 0xFFF2F2F5, GREEN = 0xFF55E07A, RED = 0xFFFF5A5A;

	private record Note(String label, String state, int color, long time) {
	}

	private final List<Note> notes = new ArrayList<>();

	public NotificationsModule() {
		super("Notifications", "Shows modules toggled by a bind", Category.DISPLAY);
		HudManager.register(new Hud(this));
	}

	@Override
	protected boolean defaultEnabled() {
		return true;
	}

	public static void push(Module module) {
		NotificationsModule mod = ModuleManager.get(NotificationsModule.class);
		if (mod == null || !mod.enabled) return;
		mod.add("Module \"" + module.name + "\"", module.enabled ? "Enabled" : "Disabled", module.enabled ? GREEN : RED);
	}

	/** A free-form card, used by the bridged source features. */
	public static void message(String title, String message, boolean error) {
		NotificationsModule mod = ModuleManager.get(NotificationsModule.class);
		if (mod == null || !mod.enabled) return;
		mod.add(title, " " + message, error ? RED : GREEN);
	}

	private void add(String label, String state, int color) {
		notes.add(new Note(label, state, color, System.currentTimeMillis()));
		if (notes.size() > MAX) notes.remove(0);
	}

	private List<Note> shownNotes() {
		long now = System.currentTimeMillis();
		notes.removeIf(n -> now - n.time() >= LIFE);
		if (notes.isEmpty() && mc.gui.screen() instanceof ChatScreen) {
			return List.of(new Note("Module \"Example\"", "Enabled", GREEN, now - FADE), new Note("Module \"Example\"", "Disabled", RED, now - FADE));
		}
		return notes;
	}

	private static float rowWidth(Note note) {
		return MsdfText.width(note.label(), SIZE) + MsdfText.width(note.state(), SIZE) + 24f;
	}

	private static int fade(int argb, float alpha) {
		return Math.round((argb >>> 24) * Math.clamp(alpha, 0f, 1f)) << 24 | argb & 0xFFFFFF;
	}

	private final class Hud extends HudElement {
		// negative position means "not moved yet": centered under the crosshair
		private Hud(Module module) {
			super("notifications", module, -1f, -1f);
		}

		@Override
		public float clampedX(int screenWidth) {
			return x() < 0 ? (screenWidth - scaledWidth()) / 2f : super.clampedX(screenWidth);
		}

		@Override
		public float clampedY(int screenHeight) {
			return y() < 0 ? screenHeight / 2f + 45f : super.clampedY(screenHeight);
		}

		@Override
		public boolean isVisible() {
			return module.enabled && !shownNotes().isEmpty();
		}

		@Override
		public float width() {
			float width = 130f;
			for (Note note : shownNotes()) width = Math.max(width, rowWidth(note));
			return width;
		}

		@Override
		public float height() {
			int rows = Math.max(1, shownNotes().size());
			return rows * (HEIGHT + GAP) - GAP;
		}

		@Override
		public void render(GuiGraphicsExtractor g, float x, float y, float alpha) {
			long now = System.currentTimeMillis();
			float total = width();
			for (Note note : shownNotes()) {
				long age = now - note.time();
				float a = alpha * Math.clamp(Math.min(age, LIFE - age) / (float) FADE, 0f, 1f);
				float width = rowWidth(note);
				float left = x + (total - width) / 2f;
				float textY = y + HEIGHT / 2f - 0.45f * SIZE;
				SdfRenderer.shadow(g, left, y, width, HEIGHT, 4.5f, fade(0x6E000000, a));
				SdfRenderer.glass(g, left, y, width, HEIGHT, 4.5f, 0xB808080B, a);
				SdfRenderer.rect(g, left, y, width, HEIGHT, 4.5f, fade(0x26000000, a));
				MsdfText.draw(g, note.label(), left + 7f, textY, SIZE, fade(TEXT, a));
				MsdfText.draw(g, note.state(), left + width - 7f - MsdfText.width(note.state(), SIZE), textY, SIZE,
						fade(note.color(), a));
				y += HEIGHT + GAP;
			}
		}
	}
}
