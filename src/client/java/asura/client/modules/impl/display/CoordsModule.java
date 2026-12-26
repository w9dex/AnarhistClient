package asura.client.modules.impl.display;

import asura.Asura;
import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.hud.HudElement;
import asura.client.render.font.MsdfText;
import asura.client.render.font.RollingText;
import asura.client.render.sdf.SdfRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;

public final class CoordsModule extends Module {
	private static final float HEIGHT = 17.5f, MARGIN = 6f, CHAT_MARGIN = 18f;

	private final RollingText[] values = {new RollingText(), new RollingText(), new RollingText()};
	private float margin = MARGIN;
	private long lastNanos = System.nanoTime();

	public CoordsModule() {
		super("Coords", "Player coordinates", Category.DISPLAY);
		HudElementRegistry.addLast(Asura.id("coords"), (g, delta) -> draw(g));
	}

	// fixed in the bottom right corner, moves up while the chat is open
	private void draw(GuiGraphicsExtractor g) {
		long now = System.nanoTime();
		float dt = Math.min(0.1f, (now - lastNanos) / 1e9f);
		lastNanos = now;
		float target = mc.gui.screen() instanceof ChatScreen ? CHAT_MARGIN : MARGIN;
		margin += (target - margin) * (1f - (float) Math.exp(-dt * 16f));
		if (!enabled || mc.player == null || mc.gui.hud.isHidden()) {
			return;
		}
		String[] parts = {Integer.toString(mc.player.getBlockX()), Integer.toString(mc.player.getBlockY()),
			Integer.toString(mc.player.getBlockZ())};
		float size = 7.5f;
		float width = MsdfText.width("XYZ  " + String.join(", ", parts), size) + 13f;
		float x = g.guiWidth() - width - MARGIN;
		float y = g.guiHeight() - HEIGHT - margin;
		// same 15% reduction as the rest of the HUD, anchored to the corner
		g.pose().pushMatrix();
		g.pose().translate(x + width, y + HEIGHT);
		g.pose().scale(HudElement.BASE_SCALE, HudElement.BASE_SCALE);
		g.pose().translate(-(x + width), -(y + HEIGHT));
		SdfRenderer.shadow(g, x, y, width, HEIGHT, 4.5f, 0x6E000000);
		SdfRenderer.glass(g, x, y, width, HEIGHT, 4.5f, 0xB808080B, 1f);
		SdfRenderer.rect(g, x, y, width, HEIGHT, 4.5f, 0x26000000);
		float midY = y + HEIGHT / 2f;
		float textY = midY - 0.45f * size;
		float cursor = x + 6.5f;
		MsdfText.draw(g, "XYZ  ", cursor, textY, size, 0xFFF2F2F5);
		cursor += MsdfText.width("XYZ  ", size);
		for (int i = 0; i < parts.length; i++) {
			if (i > 0) {
				MsdfText.draw(g, ", ", cursor, textY, size, 0xFFF2F2F5);
				cursor += MsdfText.width(", ", size);
			}
			cursor += values[i].draw(g, parts[i], cursor, midY, size, 0xFFF2F2F5);
		}
		g.pose().popMatrix();
	}
}
