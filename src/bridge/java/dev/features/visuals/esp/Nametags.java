package dev.features.visuals.esp;

import dev.core.event.render.Render2DEvent;
import dev.core.event.render.RenderHudEvent;
import dev.ui.kit.Animation;
import dev.ui.kit.Theme;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.Projector;
import dev.gfx.canvas.Renderer2D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class Nametags extends Module {
    private static final float HEIGHT = 13;
    private static final float GLASS_RADIUS = 4;
    private static final float GLASS_BLUR = 2;
    private static final int GLASS = 0xA8000000;
    private static final int GLASS_EDGE = 0x12000000;
    private static final float GLASS_SHADOW_SIZE = 7;
    private static final int GLASS_SHADOW = 0x99000000;
    private static final float HEAD = 9;
    private static final float TEXT = 8;
    private static final int PING = 0xFF5AA9FF;

    private final MultiModeSetting targets = add(new MultiModeSetting("Targets", "Who gets a plate", List.of("Players", "Hostile", "Passive"), "Players"));
    private final MultiModeSetting show = add(new MultiModeSetting("Show", "What the plate shows",
        List.of("Head", "Health", "Ping", "Armor", "Items"), "Head", "Health", "Ping", "Armor", "Items"));
    private final NumberSetting scale = add(new NumberSetting("Scale", "", 1, 0.5, 2, 0.05));
    private final NumberSetting range = add(new NumberSetting("Range", "How far plates are shown, in blocks", 64, 8, 256, 4));

    private record Plate(LivingEntity entity, float x, float y, float scale, float width, double distance) {
    }

    private static volatile Nametags instance;
    private final Map<Integer, Animation> appear = new HashMap<>();
    private long lastFrame;

    public Nametags() {
        super("Nametags", "Name plates with the head, health, ping, armor and items", Category.RENDER);
        instance = this;
    }

    @Override
    protected void onDisable() {
        appear.clear();
    }

    public static boolean replaces(Entity entity) {
        Nametags module = instance;
        return module != null && module.isEnabled() && entity instanceof LivingEntity living && module.wanted(living);
    }

    private boolean wanted(LivingEntity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (entity == mc.player || entity instanceof ArmorStand || !entity.isAlive() || dev.gfx.world.BeeBus.isEffect(entity)) return false;
        if (entity instanceof Player) return targets.isEnabled("Players");
        if (entity instanceof Enemy) return targets.isEnabled("Hostile");
        return targets.isEnabled("Passive");
    }

    private record Segment(String text, int color) {
    }

    private static List<Segment> segments(LivingEntity entity) {
        List<Segment> out = new java.util.ArrayList<>();
        entity.getDisplayName().visit((style, text) -> {
            if (style.getFont() != null && !style.getFont().equals(net.minecraft.network.chat.FontDescription.DEFAULT)) return java.util.Optional.empty();
            StringBuilder kept = new StringBuilder();
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c >= 0xE000 && c <= 0xF8FF || Character.isSurrogate(c) || c == '§') continue;
                kept.append(c);
            }
            if (kept.length() == 0) return java.util.Optional.empty();
            int color = style.getColor() != null ? 0xFF000000 | style.getColor().getValue() : 0xFFFFFFFF;
            out.add(new Segment(kept.toString(), color));
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        return out;
    }

    private static String name(LivingEntity entity) {
        StringBuilder all = new StringBuilder();
        for (Segment segment : segments(entity)) all.append(segment.text());
        return all.toString().trim();
    }

    private static @Nullable PlayerInfo info(LivingEntity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (!(entity instanceof Player) || mc.getConnection() == null) return null;
        return mc.getConnection().getPlayerInfo(entity.getUUID());
    }

    private static String health(LivingEntity entity) {
        float value = ScoreboardHealth.total(entity);
        return value >= 10 || value == Math.floor(value) ? String.valueOf(Math.round(value)) : String.format(Locale.ROOT, "%.1f", value);
    }

    private static int healthColor(LivingEntity entity) {
        float t = Math.clamp(ScoreboardHealth.health(entity) / Math.max(1, ScoreboardHealth.maxHealth(entity)), 0, 1);
        return t < 0.5f ? Color.lerp(0xFFFF4A4A, 0xFFFFD84A, t * 2) : Color.lerp(0xFFFFD84A, 0xFF5CFF6A, (t - 0.5f) * 2);
    }

    private boolean hasHead(LivingEntity entity) {
        return show.isEnabled("Head") && info(entity) != null;
    }

    private float barWidth(LivingEntity entity) {
        float width = 4 + Theme.MEDIUM.width(name(entity), TEXT) + 4;
        if (hasHead(entity)) width += HEAD + 3;
        if (show.isEnabled("Health")) width += Theme.MEDIUM.width(health(entity), TEXT) + 4;
        PlayerInfo info = info(entity);
        if (show.isEnabled("Ping") && info != null) width += Theme.MEDIUM.width(info.getLatency() + " ms", TEXT) + 4;
        return width;
    }

    private List<Plate> plates(float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        List<Plate> plates = new ArrayList<>();
        if (mc.level == null || mc.player == null) return plates;
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        double max = range.get();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !wanted(living)) continue;
            Vec3 feet = living.getPosition(partialTicks);
            double distance = feet.distanceTo(camera);
            if (distance > max) continue;
            float[] screen = Projector.toScreen(feet.add(0, living.getBbHeight() + 0.4, 0));
            if (screen == null) continue;
            plates.add(new Plate(living, screen[0], screen[1], scale.getFloat(), barWidth(living), distance));
        }
        plates.sort((a, b) -> Double.compare(b.distance, a.distance));
        return plates;
    }

    private static List<ItemStack> items(LivingEntity entity, boolean armor, boolean hands) {
        List<ItemStack> items = new ArrayList<>();
        if (hands && !entity.getMainHandItem().isEmpty()) items.add(entity.getMainHandItem());
        if (armor) {
            for (EquipmentSlot slot : new EquipmentSlot[] { EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET }) {
                ItemStack stack = entity.getItemBySlot(slot);
                if (!stack.isEmpty()) items.add(stack);
            }
        }
        if (hands && !entity.getOffhandItem().isEmpty()) items.add(entity.getOffhandItem());
        return items;
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (!show.isEnabled("Armor") && !show.isEnabled("Items")) return;
        GuiGraphicsExtractor graphics = event.graphics;
        for (Plate plate : plates(event.tickDelta)) {
            List<ItemStack> items = items(plate.entity, show.isEnabled("Armor"), show.isEnabled("Items"));
            if (items.isEmpty()) continue;
            Animation shown = appear.get(plate.entity.getId());
            if (shown == null || shown.get() < 0.3f) continue;
            float itemScale = plate.scale * 0.6f;
            float total = items.size() * 16 * itemScale;
            float left = plate.x - total / 2;
            float top = plate.y - (HEIGHT + 2) * plate.scale - 16 * itemScale;
            graphics.pose().pushMatrix();
            graphics.pose().translate(left, top);
            graphics.pose().scale(itemScale, itemScale);
            for (int i = 0; i < items.size(); i++) {
                graphics.item(items.get(i), i * 16, 0);
                graphics.itemDecorations(Minecraft.getInstance().font, items.get(i), i * 16, 0);
            }
            graphics.pose().popMatrix();
        }
    }

    @EventHandler(priority = dev.core.event.bus.EventPriority.HIGHEST)
    private void onRender(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gui.hud.isHidden()) return;
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;

        List<Plate> plates = plates(event.tickDelta);
        Map<Integer, Boolean> alive = new HashMap<>();
        for (Plate plate : plates) alive.put(plate.entity.getId(), true);
        appear.keySet().removeIf(id -> !alive.containsKey(id));
        for (Plate plate : plates) draw(event.renderer, plate, delta);
    }

    private void draw(Renderer2D r, Plate plate, float delta) {
        LivingEntity entity = plate.entity;
        float in = appear.computeIfAbsent(entity.getId(), k -> new Animation(0)).update(1, delta, 10);
        float s = plate.scale * (0.85f + 0.15f * Animation.easeOutBack(in));
        float w = plate.width;

        r.push();
        r.translate(plate.x, plate.y);
        r.scale(s, s);
        r.translate(-w / 2, -HEIGHT);
        r.pushAlpha(Math.min(1, in * 1.5f));

        r.blur(0, 0, w, HEIGHT, GLASS_RADIUS, GLASS_BLUR);
        r.outerShadow(0, 0, w, HEIGHT, GLASS_RADIUS, GLASS_SHADOW_SIZE, GLASS_SHADOW);
        r.rect(0, 0, w, HEIGHT, GLASS_RADIUS, GLASS);
        r.outline(0, 0, w, HEIGHT, GLASS_RADIUS, 1, GLASS_EDGE);

        float centerY = HEIGHT / 2;
        float cursor = 2;
        PlayerInfo info = info(entity);
        if (hasHead(entity) && info != null) {
            Identifier skin = info.getSkin().body().texturePath();
            float headY = (HEIGHT - HEAD) / 2;
            r.texture(skin, cursor, headY, HEAD, HEAD, 8 / 64f, 8 / 64f, 16 / 64f, 16 / 64f, 1.5f, 0xFFFFFFFF, false);
            r.texture(skin, cursor, headY, HEAD, HEAD, 40 / 64f, 8 / 64f, 48 / 64f, 16 / 64f, 1.5f, 0xFFFFFFFF, false);
            cursor += HEAD + 3;
        } else {
            cursor += 2;
        }
        boolean friend = entity instanceof Player player && dev.game.entity.Friends.isFriend(player.getGameProfile().name());
        List<Segment> parts = segments(entity);
        String plain = name(entity);
        boolean leading = true;
        for (Segment part : parts) {
            String text = dev.features.misc.StreamerMode.filter(leading ? part.text().stripLeading() : part.text());
            if (text.isEmpty()) continue;
            leading = false;
            int color = friend && part.color() == 0xFFFFFFFF ? 0xFF6CFF8A : part.color();
            r.text(Theme.MEDIUM, text, cursor, Theme.textY(Theme.MEDIUM, TEXT, centerY), TEXT, color);
            cursor += Theme.MEDIUM.width(text, TEXT);
        }
        cursor += 4;
        if (plain.isEmpty()) cursor -= 4;
        if (show.isEnabled("Health")) {
            String text = health(entity);
            r.text(Theme.MEDIUM, text, cursor, Theme.textY(Theme.MEDIUM, TEXT, centerY), TEXT, healthColor(entity));
            cursor += Theme.MEDIUM.width(text, TEXT) + 4;
        }
        if (show.isEnabled("Ping") && info != null) {
            r.text(Theme.MEDIUM, info.getLatency() + " ms", cursor, Theme.textY(Theme.MEDIUM, TEXT, centerY), TEXT, PING);
        }

        r.popAlpha();
        r.pop();
    }
}
