package dev.features.visuals.esp;

import dev.core.event.render.RenderHudEvent;
import dev.ui.kit.Animation;
import dev.ui.kit.Theme;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.game.entity.Friends;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.Projector;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;

public class Arrows extends Module {
    private static final int FRIEND = 0xFF55FF55;

    private final dev.core.module.setting.ModeSetting image = add(new dev.core.module.setting.ModeSetting("Image", "Which arrow picture is drawn", "1",
        java.util.List.of("1", "2", "3")));
    private static final net.minecraft.resources.Identifier[] ARROWS = {
        net.minecraft.resources.Identifier.fromNamespaceAndPath("ruhtles", "textures/arrows/arrow.png"),
        net.minecraft.resources.Identifier.fromNamespaceAndPath("ruhtles", "textures/arrows/arrow2.png"),
        net.minecraft.resources.Identifier.fromNamespaceAndPath("ruhtles", "textures/arrows/arrow3.png"),
    };
    private final BooleanSetting offScreen = add(new BooleanSetting("Only Off Screen", "Only players you can not see on the screen", false));
    private final BooleanSetting onlyArmored = add(new BooleanSetting("Ignore Naked", "Skips players without any armor", false));
    private final BooleanSetting distance = add(new BooleanSetting("Distance", "The distance under the arrow", true));
    private final BooleanSetting names = add(new BooleanSetting("Name", "The name under the arrow", true));
    private final NumberSetting size = add(new NumberSetting("Size", "How big the arrows are", 30, 12, 80, 1));
    private final NumberSetting radius = add(new NumberSetting("Radius", "How far from the crosshair the arrows are", 50, 20, 80, 1));
    private final NumberSetting textSize = add(new NumberSetting("Text Size", "How big the text is", 6, 4, 10, 0.5));
    private final NumberSetting textOffset = add(new NumberSetting("Text Offset", "The gap between the arrow and the text", 3, 0, 16, 1));

    private final Animation spread = new Animation(0);
    private long lastFrame;

    public Arrows() {
        super("Arrows", "Arrows around the crosshair pointing to players", Category.RENDER);
    }

    private static boolean hasArmor(AbstractClientPlayer player) {
        return !player.getItemBySlot(EquipmentSlot.HEAD).isEmpty() || !player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
            || !player.getItemBySlot(EquipmentSlot.LEGS).isEmpty() || !player.getItemBySlot(EquipmentSlot.FEET).isEmpty();
    }

    private static boolean onScreen(Vec3 at, float width, float height) {
        float[] screen = Projector.toScreen(at);
        return screen != null && screen[0] >= 0 && screen[0] <= width && screen[1] >= 0 && screen[1] <= height;
    }

    @EventHandler
    private void onHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.options.getCameraType().isFirstPerson()) return;

        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        float wide = spread.update(mc.player.isSprinting() ? 1 : mc.gui.screen() != null ? 6 : 0, delta, 6);

        Renderer2D r = event.renderer;
        float width = mc.getWindow().getGuiScaledWidth();
        float height = mc.getWindow().getGuiScaledHeight();
        float middleX = width / 2;
        float middleY = height / 2;
        float scale = dev.boot.Ruhtles.MODULES.get(dev.features.visuals.screen.ClickGui.class).scale.getFloat();
        float arrow = size.getFloat() / 4 * scale;
        float offset = (radius.getFloat() + radius.getFloat() / 4 * wide) * scale - arrow / 2;
        float partialTicks = event.tickDelta;
        Vec3 self = mc.player.getPosition(partialTicks);
        float cameraYaw = mc.gameRenderer.mainCamera().yRot();
        float fontSize = textSize.getFloat() * scale;

        for (AbstractClientPlayer player : mc.level.players()) {
            if (player == mc.player || player.isSpectator()) continue;
            if (onlyArmored.isEnabled() && !hasArmor(player)) continue;
            Vec3 at = player.getPosition(partialTicks);
            if (offScreen.isEnabled() && onScreen(at.add(0, player.getBbHeight() / 2, 0), width, height)) continue;

            float yaw = (float) -Math.toDegrees(Math.atan2(at.x - self.x, at.z - self.z)) - cameraYaw;
            float rad = yaw * Mth.DEG_TO_RAD;
            float cx = middleX + offset * Mth.sin(rad);
            float cy = middleY - offset * Mth.cos(rad);
            int color = Friends.isFriend(player.getGameProfile().name()) ? FRIEND : Theme.accentNow();

            r.push();
            r.rotate(yaw, cx, cy);
            r.texture(ARROWS[Math.clamp(Integer.parseInt(image.get()) - 1, 0, 2)], cx - arrow / 2, cy - arrow / 2, arrow, arrow,
                0, 0, 1, 1, 0, color, true);
            r.pop();

            float textY = cy + arrow / 2 + textOffset.getFloat() * scale;
            if (distance.isEnabled()) {
                r.centeredText(Theme.MEDIUM, Math.round(mc.player.distanceTo(player)) + "m", cx, textY, fontSize, Color.withAlpha(color, 0.9f));
                textY += fontSize + 1;
            }
            if (names.isEnabled()) r.centeredText(Theme.MEDIUM, player.getName().getString(), cx, textY, fontSize, Color.withAlpha(color, 0.9f));
        }
    }
}
