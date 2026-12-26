package dev.features.visuals.esp;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.core.event.render.RenderOverlayEvent;
import dev.ui.kit.Theme;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.PreviewSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.PlayerPreview;
import dev.gfx.world.Projector;
import dev.gfx.canvas.Renderer2D;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class ESP extends Module {
    private static final int SHADOW = 0xB4000000;
    private static final List<String> SIDES = List.of("Top", "Bottom", "Left", "Right");

    private enum Part { BOX, BAR, NAME, HEALTH, DISTANCE, ARMOR, HAND, OFFHAND }

    private final PreviewSetting preview = add(new PreviewSetting("Preview", 190, new Editor()));

    private final BooleanSetting showBox = hidden(new BooleanSetting("Box Shown", "", true));
    private final ModeSetting box = hidden(new ModeSetting("Box", "How the box is drawn", "Full", List.of("Full", "Corners", "Rounded")));
    private final ColorSetting color = hidden(new ColorSetting("Color", "", 0xFFFFFFFF));
    private final BooleanSetting outline = hidden(new BooleanSetting("Outline", "Thin dark lines outside and inside the box", true));
    private final BooleanSetting fill = hidden(new BooleanSetting("Fill", "Darkens the inside of the box", false));
    private final BooleanSetting healthBar = hidden(new BooleanSetting("Health Bar", "", true));
    private final ModeSetting barColor = hidden(new ModeSetting("Bar Color", "", "Health", List.of("Health", "Custom")));
    private final ColorSetting barCustom = hidden(new ColorSetting("Bar Custom", "", 0xFF5CFF6A));
    private final BooleanSetting healthText = hidden(new BooleanSetting("Health Text", "", false));
    private final ModeSetting healthColor = hidden(new ModeSetting("Health Color", "", "Health", List.of("Health", "Custom")));
    private final ColorSetting healthCustom = hidden(new ColorSetting("Health Custom", "", 0xFFFFFFFF));
    private final BooleanSetting name = hidden(new BooleanSetting("Name", "", true));
    private final ColorSetting nameColor = hidden(new ColorSetting("Name Color", "", 0xFFFFFFFF));
    private final BooleanSetting distance = hidden(new BooleanSetting("Distance", "", false));
    private final ColorSetting distanceColor = hidden(new ColorSetting("Distance Color", "", 0xFFDDDDDD));
    private final BooleanSetting show2d = add(new BooleanSetting("2D", "Box, health, name and items around the player, set on the preview", true));
    private final BooleanSetting show3d = add(new BooleanSetting("3D Box", "A box around the hitbox in 3D", false));
    private final ModeSetting style3d = add(new ModeSetting("3D Style", "Glass with noise in a shader, or plain lines", "Shader", List.of("Shader", "Lines"))
        .visibleWhen(this.show3d::isEnabled));
    private final ColorSetting color3d = add(new ColorSetting("3D Color", "The lines, or the bottom of the glass", 0xFF2F7BFF).visibleWhen(this.show3d::isEnabled));
    private final ColorSetting color3dTop = add(new ColorSetting("3D Top Color", "The top of the glass", 0xFF8FE3FF)
        .visibleWhen(() -> show3d.isEnabled() && style3d.is("Shader")));
    private final dev.core.module.setting.NumberSetting noise3d = add(new dev.core.module.setting.NumberSetting("3D Noise",
        "How much smoke, grain and flicker run over the glass and its edges", 0.8, 0, 1, 0.1)
        .visibleWhen(() -> show3d.isEnabled() && style3d.is("Shader")));
    private final BooleanSetting outline3d = add(new BooleanSetting("3D Outline", "A bright edge on the glass, a dark line under the lines", true).visibleWhen(this.show3d::isEnabled));
    private final dev.gfx.world.EspBoxFx glass = new dev.gfx.world.EspBoxFx();
    private final BooleanSetting showGlow = add(new BooleanSetting("Glow", "A glow around the player through walls", false));
    private final Glow glow = new Glow();
    private final List<dev.ui.clickgui.SettingsPopover.Entry> glowEntries = adopt(glow, showGlow);
    private final BooleanSetting showChams = add(new BooleanSetting("Chams", "Colored models through walls", false));
    private final Chams chams = new Chams();
    private final List<dev.ui.clickgui.SettingsPopover.Entry> chamsEntries = adopt(chams, showChams);
    private final BooleanSetting showSkeleton = add(new BooleanSetting("Skeleton", "Glowing bone lines on players", false));
    private final Skeleton skeleton = new Skeleton();
    private final List<dev.ui.clickgui.SettingsPopover.Entry> skeletonEntries = adopt(skeleton, showSkeleton);
    private final MultiModeSetting targets = add(new MultiModeSetting("Targets", "Who gets the ESP, every kind of it",
        List.of("Players", "Hostile", "Passive", "Self"), "Players"));
    {
        java.util.function.Predicate<Entity> wants = entity -> entity instanceof LivingEntity living && !(entity instanceof ArmorStand)
            && (entity == Minecraft.getInstance().player ? targets.isEnabled("Self") : wanted(living));

        Chams.wants = wants;
        Glow.wants = wants;
    }
    private final ModeSetting barSide = hidden(new ModeSetting("Bar Side", "", "Left", SIDES));
    private final ModeSetting nameSide = hidden(new ModeSetting("Name Side", "", "Top", SIDES));
    private final ModeSetting healthSide = hidden(new ModeSetting("Health Side", "", "Left", SIDES));
    private final ModeSetting distanceSide = hidden(new ModeSetting("Distance Side", "", "Bottom", SIDES));
    private static final List<String> ALIGNS = List.of("Start", "Center", "End");
    private final ModeSetting nameAlign = hidden(new ModeSetting("Name Align", "", "Center", ALIGNS));
    private final ModeSetting healthAlign = hidden(new ModeSetting("Health Align", "", "Start", ALIGNS));
    private final ModeSetting distanceAlign = hidden(new ModeSetting("Distance Align", "", "Center", ALIGNS));
    private final ModeSetting armorAlign = hidden(new ModeSetting("Armor Align", "", "Start", ALIGNS));
    private final ModeSetting handAlign = hidden(new ModeSetting("Main Hand Align", "", "Center", ALIGNS));
    private final ModeSetting offhandAlign = hidden(new ModeSetting("Offhand Align", "", "Center", ALIGNS));
    private final Map<Part, dev.core.module.setting.NumberSetting> orders = new java.util.EnumMap<>(Part.class);
    {
        float initial = 0;
        for (Part part : Part.values()) {
            orders.put(part, hidden(new dev.core.module.setting.NumberSetting(title(part) + " Order", "", initial++, -10000, 10000, 0.01)));
        }
    }
    private final BooleanSetting armor = hidden(new BooleanSetting("Armor", "", false));
    private final ModeSetting armorLayout = hidden(new ModeSetting("Armor Layout", "The armor in a row or in a column", "Column", List.of("Row", "Column")));
    private final ModeSetting armorSide = hidden(new ModeSetting("Armor Side", "", "Right", SIDES));
    private final BooleanSetting hand = hidden(new BooleanSetting("Main Hand", "", false));
    private final ModeSetting handShow = hidden(new ModeSetting("Main Hand Show", "The item as an icon, its name, or both", "Icon and Name", List.of("Icon and Name", "Icon", "Name")));
    private final ModeSetting handSide = hidden(new ModeSetting("Main Hand Side", "", "Bottom", SIDES));
    private final BooleanSetting offhand = hidden(new BooleanSetting("Offhand", "", false));
    private final ModeSetting offhandShow = hidden(new ModeSetting("Offhand Show", "The item as an icon, its name, or both", "Icon", List.of("Icon and Name", "Icon", "Name")));
    private final ModeSetting offhandSide = hidden(new ModeSetting("Offhand Side", "", "Bottom", SIDES));

    private final float[][] hits = new float[Part.values().length][4];
    private boolean recording;

    private final Map<Integer, float[]> boxes = new HashMap<>();
    private final Map<Integer, Float> healths = new HashMap<>();
    private long lastFrame;

    public ESP() {
        super("ESP", "Flat 2D boxes like in CS, set them up on the preview", Category.RENDER);
    }

    private final Map<Part, dev.core.module.setting.NumberSetting> sizes = new java.util.EnumMap<>(Part.class);
    private final Map<Part, BooleanSetting> shadows = new java.util.EnumMap<>(Part.class);
    {
        for (Part part : new Part[] { Part.NAME, Part.HEALTH, Part.DISTANCE, Part.ARMOR, Part.HAND, Part.OFFHAND }) {
            sizes.put(part, hidden(new dev.core.module.setting.NumberSetting(title(part) + " Size", "How big it is", 7, 5, 12, 0.5)));
            if (part != Part.ARMOR) shadows.put(part, hidden(new BooleanSetting(title(part) + " Shadow", "A dark shadow under the text", true)));
        }
    }
    private Part current;

    private float text() {
        dev.core.module.setting.NumberSetting size = current == null ? null : sizes.get(current);
        return size == null ? 7 : size.getFloat();
    }

    private <S extends dev.core.module.setting.Setting<?>> S hidden(S setting) {
        setting.visibleWhen(() -> false);
        return add(setting);
    }

    private List<dev.ui.clickgui.SettingsPopover.Entry> adopt(Module part, BooleanSetting on) {
        List<dev.ui.clickgui.SettingsPopover.Entry> entries = new ArrayList<>();
        for (dev.core.module.setting.Setting<?> setting : part.getSettings()) {
            if (setting == part.bindMode) continue;
            java.util.function.BooleanSupplier was = setting.visibility();
            entries.add(new dev.ui.clickgui.SettingsPopover.Entry(setting, was));
            setting.visibleWhen(() -> on.isEnabled() && was.getAsBoolean());
            add(setting);
        }
        return entries;
    }

    {
        Chams.active = () -> isEnabled() && showChams.isEnabled();
        Glow.active = () -> isEnabled() && showGlow.isEnabled();
    }

    private BooleanSetting toggle(Part part) {
        return switch (part) {
            case BOX -> showBox;
            case BAR -> healthBar;
            case NAME -> name;
            case HEALTH -> healthText;
            case DISTANCE -> distance;
            case ARMOR -> armor;
            case HAND -> hand;
            case OFFHAND -> offhand;
        };
    }

    private ModeSetting side(Part part) {
        return switch (part) {
            case BAR -> barSide;
            case NAME -> nameSide;
            case HEALTH -> healthSide;
            case ARMOR -> armorSide;
            case HAND -> handSide;
            case OFFHAND -> offhandSide;
            default -> distanceSide;
        };
    }

    private ModeSetting align(Part part) {
        return switch (part) {
            case NAME -> nameAlign;
            case HEALTH -> healthAlign;
            case DISTANCE -> distanceAlign;
            case ARMOR -> armorAlign;
            case HAND -> handAlign;
            default -> offhandAlign;
        };
    }

    private static String title(Part part) {
        return switch (part) {
            case BOX -> "Box";
            case BAR -> "Health Bar";
            case NAME -> "Name";
            case HEALTH -> "Health";
            case DISTANCE -> "Distance";
            case ARMOR -> "Armor";
            case HAND -> "Main Hand";
            case OFFHAND -> "Offhand";
        };
    }

    private boolean wanted(LivingEntity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (entity instanceof ArmorStand || !entity.isAlive() || dev.gfx.world.BeeBus.isEffect(entity)) return false;
        if (entity == mc.player) return targets.isEnabled("Self") && mc.gameRenderer.mainCamera().isDetached();
        if (entity instanceof Player) return targets.isEnabled("Players");
        if (entity instanceof Enemy) return targets.isEnabled("Hostile");
        return targets.isEnabled("Passive");
    }

    @EventHandler
    private void onWorldSkeleton(dev.core.event.render.WorldRenderEvent event) {
        if (!showSkeleton.isEnabled()) return;
        skeleton.render(event, entity -> entity instanceof LivingEntity living
            && (entity == Minecraft.getInstance().player ? targets.isEnabled("Self") : wanted(living)));
    }

    @EventHandler
    private void onWorldGlass(dev.core.event.render.WorldRenderEvent event) {
        if (!show3d.isEnabled() || !style3d.is("Shader")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !wanted(living)) continue;
            Vec3 pos = living.getPosition(event.partialTicks);
            AABB bb = living.getBoundingBox().move(pos.subtract(living.position())).inflate(0.04, 0.02, 0.04);
            glass.add(bb, color3d.getColor(), color3dTop.getColor(), outline3d.isEnabled(), noise3d.getFloat());
        }
        glass.submit(event.world);
    }

    @EventHandler
    private void onRender(dev.core.event.render.RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gui.hud.isHidden()) return;
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        float boxFollow = 1 - (float) Math.exp(-delta * 28);
        float hpFollow = 1 - (float) Math.exp(-delta * 10);
        Set<Integer> seen = new HashSet<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !wanted(living)) continue;
            float[] rect = screenBox(living, event.tickDelta);
            if (rect == null) continue;
            seen.add(living.getId());
            if (show3d.isEnabled() && style3d.is("Lines")) box3d(event.renderer, LAST_CORNERS, color3d.getColor(), outline3d.isEnabled());
            float[] shown = boxes.computeIfAbsent(living.getId(), id -> rect.clone());
            for (int i = 0; i < 4; i++) shown[i] += (rect[i] - shown[i]) * boxFollow;
            if (!Float.isFinite(shown[0] + shown[1] + shown[2] + shown[3])) System.arraycopy(rect, 0, shown, 0, 4);
            float hp = ScoreboardHealth.total(living);
            float target = Math.clamp(ScoreboardHealth.health(living) / Math.max(1, ScoreboardHealth.maxHealth(living)), 0, 1);
            float health = healths.merge(living.getId(), target, (old, next) -> old + (next - old) * hpFollow);
            if (show2d.isEnabled()) draw(event.renderer, null, living, shown[0], shown[1], shown[2], shown[3], health, hp,
                living.getDisplayName().getString(), living.getPosition(event.tickDelta).distanceTo(camera), null);
        }
        boxes.keySet().retainAll(seen);
        healths.keySet().retainAll(seen);
    }

    @EventHandler
    private void onRender2D(dev.core.event.render.Render2DEvent event) {
        if (!show2d.isEnabled() || !armor.isEnabled() && !hand.isEnabled() && !offhand.isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gui.hud.isHidden()) return;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !wanted(living)) continue;
            float[] shown = boxes.get(living.getId());
            if (shown == null) continue;
            float health = healths.getOrDefault(living.getId(), 1f);
            draw(null, event.graphics, living, shown[0], shown[1], shown[2], shown[3], health, ScoreboardHealth.total(living),
                living.getDisplayName().getString(), 0, null);
        }
    }

    @Override
    protected void onDisable() {
        boxes.clear();
        healths.clear();
        lastFrame = 0;
    }

    private static float[] screenBox(LivingEntity entity, float partialTicks) {
        Vec3 pos = entity.getPosition(partialTicks);
        return screenBox(entity.getBoundingBox().move(pos.subtract(entity.position())));
    }

    private static float[] screenBox(AABB bb) {
        float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            float[] p = Projector.toScreen(new Vec3((i & 1) == 0 ? bb.minX : bb.maxX, (i & 2) == 0 ? bb.minY : bb.maxY, (i & 4) == 0 ? bb.minZ : bb.maxZ));
            if (p == null || !Float.isFinite(p[0]) || !Float.isFinite(p[1])) return null;
            LAST_CORNERS[i * 2] = p[0];
            LAST_CORNERS[i * 2 + 1] = p[1];
            left = Math.min(left, p[0]);
            top = Math.min(top, p[1]);
            right = Math.max(right, p[0]);
            bottom = Math.max(bottom, p[1]);
        }
        return new float[] { left, top, right, bottom };
    }

    private static final float[] LAST_CORNERS = new float[16];

    private static void box3d(Renderer2D r, float[] p, int color, boolean dark) {
        int[][] edges = { {0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7} };
        if (dark) {
            for (int[] e : edges) r.line(p[e[0] * 2], p[e[0] * 2 + 1], p[e[1] * 2], p[e[1] * 2 + 1], 3, SHADOW);
        }
        for (int[] e : edges) r.line(p[e[0] * 2], p[e[0] * 2 + 1], p[e[1] * 2], p[e[1] * 2 + 1], 1.4f, color);
    }

    private static int healthGradient(float t) {
        return t < 0.5f ? Color.lerp(0xFFFF4A4A, 0xFFFFD84A, t * 2) : Color.lerp(0xFFFFD84A, 0xFF5CFF6A, (t - 0.5f) * 2);
    }

    private void draw(Renderer2D r, net.minecraft.client.gui.GuiGraphicsExtractor g, LivingEntity entity, float x1, float y1, float x2, float y2,
                      float health, float hp, String label, double meters, Part dragged) {
        float w = x2 - x1;
        float h = y2 - y1;
        if (!(w >= 1 && h >= 1) || w > 4000 || h > 4000) return;

        if (r != null && showBox.isEnabled() && dragged != Part.BOX) {
            int c = color.getColor();
            if (fill.isEnabled()) r.rect(x1, y1, w, h, 0x30000000);
            boolean dark = outline.isEnabled();
            float min = Math.min(w, h);
            if (box.is("Rounded")) {
                if (dark) r.outline(x1 - 1, y1 - 1, w + 2, h + 2, 5, 1, SHADOW);
                if (dark && w > 4 && h > 4) r.outline(x1 + 2, y1 + 2, w - 4, h - 4, 2, 1, SHADOW);
                r.outline(x1, y1, w, h, 4, 2, c);
            } else if (box.is("Corners") && min >= 8) {
                float len = Math.clamp(min * 0.25f, 3, Math.min(18, min * 0.45f));
                if (dark) corners(r, x1 - 1, y1 - 1, w + 2, h + 2, len + 1, 1, SHADOW);
                corners(r, x1, y1, w, h, len, 2, c);
                if (dark && w > 4 && h > 4) corners(r, x1 + 2, y1 + 2, w - 4, h - 4, Math.max(0, len - 2), 1, SHADOW);
            } else {
                if (dark) edges(r, x1 - 1, y1 - 1, w + 2, h + 2, 1, SHADOW);
                edges(r, x1, y1, w, h, 2, c);
                if (dark && w > 4 && h > 4) edges(r, x1 + 2, y1 + 2, w - 4, h - 4, 1, SHADOW);
            }
        }
        if (recording) {
            float[] hit = hits[Part.BOX.ordinal()];
            hit[0] = x1;
            hit[1] = y1;
            hit[2] = x2;
            hit[3] = y2;
        }

        float[] used = { 2, 2, 2, 2 };
        float[] slotUsed = new float[12];
        List<Part> order = new ArrayList<>(List.of(Part.values()));
        order.sort((a, b) -> a == Part.BAR || b == Part.BAR ? Boolean.compare(b == Part.BAR, a == Part.BAR)
            : Double.compare(orders.get(a).get(), orders.get(b).get()));
        for (Part part : order) {
            current = part;
            if (part == Part.BOX || !toggle(part).isEnabled() || part == dragged) continue;
            int side = SIDES.indexOf(side(part).get());
            float[] hit = recording ? hits[part.ordinal()] : new float[4];
            if (part == Part.BAR) {
                int fillColor = barColor.is("Custom") ? barCustom.getColor() : healthGradient(health);
                if (r != null) bar(r, side, x1, y1, x2, y2, used[side], health, fillColor, hit);
                used[side] += 7;
                continue;
            }
            List<ItemStack> items = List.of();
            String text = "";
            float tw;
            float th;
            float icon = Math.round(text() * 1.35f);
            boolean showIcon = false;
            boolean showName = true;
            if (part == Part.ARMOR || part == Part.HAND || part == Part.OFFHAND) {
                items = items(entity, part);
                if (items.isEmpty()) continue;
                if (part == Part.ARMOR) {
                    boolean row = armorLayout.is("Row");
                    float length = items.size() * (icon + 1) - 1;
                    tw = row ? length : icon;
                    th = row ? icon : length;
                } else {
                    String show = (part == Part.HAND ? handShow : offhandShow).get();
                    showIcon = !show.equals("Name");
                    showName = !show.equals("Icon");
                    text = items.getFirst().getHoverName().getString();
                    tw = (showIcon ? icon : 0) + (showIcon && showName ? 2 : 0) + (showName ? Theme.MEDIUM.width(text, text()) : 0);
                    th = showIcon ? Math.max(icon, text()) : text();
                }
            } else {
                text = switch (part) {
                    case NAME -> label;
                    case HEALTH -> String.valueOf(Math.round(hp));
                    default -> String.format(Locale.ROOT, "%.0fm", meters);
                };
                tw = Theme.MEDIUM.width(text, text());
                th = text();
            }
            int textColor = switch (part) {
                case HEALTH -> healthColor.is("Custom") ? healthCustom.getColor() : healthGradient(health);
                case DISTANCE -> distanceColor.getColor();
                case NAME -> nameColor.getColor();
                default -> 0xFFFFFFFF;
            };
            float tx;
            float ty;
            int alignIndex = ALIGNS.indexOf(align(part).get());
            int slot = side * 3 + alignIndex;
            if (side < 2) {
                tx = alignIndex == 0 ? x1 : alignIndex == 1 ? x1 + w / 2 - tw / 2 : x2 - tw;
                if (side == 0) ty = y1 - used[0] - slotUsed[slot] - th - 1;
                else ty = y2 + used[1] + slotUsed[slot] + 1;
            } else {
                tx = side == 2 ? x1 - used[2] - tw - 1 : x2 + used[3] + 1;
                ty = alignIndex == 0 ? y1 + slotUsed[slot] : alignIndex == 1 ? (y1 + y2) / 2 - th / 2 + slotUsed[slot] : y2 - th - slotUsed[slot];
            }
            slotUsed[slot] += th + 2;
            if (part == Part.ARMOR) {
                boolean row = armorLayout.is("Row");
                for (int i = 0; i < items.size(); i++) {
                    float offset = i * (icon + 1);
                    item(r, g, items.get(i), row ? tx + offset : tx, row ? ty : ty + offset, icon);
                }
            } else if (part == Part.HAND || part == Part.OFFHAND) {
                float cursor = tx;
                if (showIcon) {
                    item(r, g, items.getFirst(), cursor, ty + (th - icon) / 2, icon);
                    cursor += icon + 2;
                }
                if (showName && r != null) label(r, text, cursor, ty + (th - text()) / 2, textColor);
            } else if (r != null) {
                label(r, text, tx, ty, textColor);
            }
            hit[0] = tx;
            hit[1] = ty;
            hit[2] = tx + tw;
            hit[3] = ty + th;
        }
    }

    private static void bar(Renderer2D r, int side, float x1, float y1, float x2, float y2, float offset, float health, int fillColor, float[] hit) {
        float w = x2 - x1;
        float h = y2 - y1;
        if (side >= 2) {
            float bx = side == 2 ? x1 - offset - 4 - 1 : x2 + offset + 1;
            r.rect(bx, y1 - 1, 4, h + 2, SHADOW);
            float filled = h * health;
            r.rect(bx + 1, y2 - filled, 2, filled, fillColor);
            hit[0] = bx - 1;
            hit[1] = y1;
            hit[2] = bx + 5;
            hit[3] = y2;
        } else {
            float by = side == 0 ? y1 - offset - 4 - 1 : y2 + offset + 1;
            r.rect(x1 - 1, by, w + 2, 4, SHADOW);
            r.rect(x1, by + 1, w * health, 2, fillColor);
            hit[0] = x1;
            hit[1] = by - 1;
            hit[2] = x2;
            hit[3] = by + 5;
        }
    }

    private void label(Renderer2D r, String text, float x, float y, int c) {
        BooleanSetting shadow = current == null ? null : shadows.get(current);
        if (shadow == null || shadow.isEnabled()) r.text(Theme.MEDIUM, text, x + 0.6f, y + 0.6f, text(), 0xC0000000);
        r.text(Theme.MEDIUM, text, x, y, text(), c);
    }

    private List<ItemStack> items(LivingEntity entity, Part part) {
        LivingEntity source = entity != null ? entity : Minecraft.getInstance().player;
        List<ItemStack> list = new ArrayList<>();
        if (part == Part.ARMOR) {
            if (source != null) {
                for (net.minecraft.world.entity.EquipmentSlot slot : new net.minecraft.world.entity.EquipmentSlot[] {
                    net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST,
                    net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET }) {
                    ItemStack stack = source.getItemBySlot(slot);
                    if (!stack.isEmpty()) list.add(stack);
                }
            }
            if (list.isEmpty() && entity == null) {
                list.add(new ItemStack(net.minecraft.world.item.Items.DIAMOND_HELMET));
                list.add(new ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE));
                list.add(new ItemStack(net.minecraft.world.item.Items.DIAMOND_LEGGINGS));
                list.add(new ItemStack(net.minecraft.world.item.Items.DIAMOND_BOOTS));
            }
            return list;
        }
        ItemStack stack = source == null ? ItemStack.EMPTY : part == Part.HAND ? source.getMainHandItem() : source.getOffhandItem();
        if (stack.isEmpty() && entity == null) {
            stack = new ItemStack(part == Part.HAND ? net.minecraft.world.item.Items.DIAMOND_SWORD : net.minecraft.world.item.Items.TOTEM_OF_UNDYING);
        }
        if (!stack.isEmpty()) list.add(stack);
        return list;
    }

    private void item(Renderer2D r, net.minecraft.client.gui.GuiGraphicsExtractor g, ItemStack stack, float x, float y, float size) {
        if (g != null) {
            g.pose().pushMatrix();
            g.pose().translate(x, y);
            g.pose().scale(size / 16, size / 16);
            g.item(stack, 0, 0);
            g.itemDecorations(Minecraft.getInstance().font, stack, 0, 0);
            g.pose().popMatrix();
        } else if (r != null && recording) {
            net.minecraft.resources.Identifier texture = itemTexture(stack);
            if (texture != null) {
                r.texture(texture, x, y, size, size, 0, 0, 1, 1, 0, 0xFFFFFFFF, false);
                return;
            }
            r.rect(x, y, size, size, 2, 0x55000000);
            r.rect(x + 0.5f, y + 0.5f, size - 1, size - 1, 2, 0x26FFFFFF);
            String letter = stack.getHoverName().getString().substring(0, 1);
            float ls = size * 0.6f;
            r.text(Theme.MEDIUM, letter, x + size / 2 - Theme.MEDIUM.width(letter, ls) / 2, Theme.textY(Theme.MEDIUM, ls, y + size / 2), ls, 0xCCFFFFFF);
        }
    }

    private static final Map<net.minecraft.world.item.Item, java.util.Optional<net.minecraft.resources.Identifier>> TEXTURES = new HashMap<>();

    private static net.minecraft.resources.Identifier itemTexture(ItemStack stack) {
        return TEXTURES.computeIfAbsent(stack.getItem(), item -> {
            net.minecraft.resources.Identifier key = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
            net.minecraft.resources.Identifier path = net.minecraft.resources.Identifier.fromNamespaceAndPath(key.getNamespace(), "textures/item/" + key.getPath() + ".png");
            return Minecraft.getInstance().getResourceManager().getResource(path).isPresent() ? java.util.Optional.of(path) : java.util.Optional.empty();
        }).orElse(null);
    }

    private static void edges(Renderer2D r, float x, float y, float w, float h, float t, int c) {
        r.rect(x, y, t, h, c);
        r.rect(x + t, y, w - t * 2, t, c);
        r.rect(x + w - t, y, t, h, c);
        r.rect(x + t, y + h - t, w - t * 2, t, c);
    }

    private static void corners(Renderer2D r, float x, float y, float w, float h, float len, float t, int c) {
        if (len <= 0) return;
        r.rect(x, y, len, t, c);
        r.rect(x, y, t, len, c);
        r.rect(x + w - len, y, len, t, c);
        r.rect(x + w - t, y, t, len, c);
        r.rect(x, y + h - t, len, t, c);
        r.rect(x, y + h - len, t, len, c);
        r.rect(x + w - len, y + h - t, len, t, c);
        r.rect(x + w - t, y + h - len, t, len, c);
    }

    private List<dev.ui.clickgui.SettingsPopover.Entry> entries(Part part) {
        List<dev.ui.clickgui.SettingsPopover.Entry> list = new ArrayList<>();
        java.util.function.BooleanSupplier always = () -> true;
        switch (part) {
            case BOX -> {
                list.add(new dev.ui.clickgui.SettingsPopover.Entry(box, always));
                list.add(new dev.ui.clickgui.SettingsPopover.Entry(outline, always));
                list.add(new dev.ui.clickgui.SettingsPopover.Entry(fill, always));
                list.add(new dev.ui.clickgui.SettingsPopover.Entry(color, always));
            }
            case BAR -> {
                list.add(new dev.ui.clickgui.SettingsPopover.Entry(barColor, always));
                list.add(new dev.ui.clickgui.SettingsPopover.Entry(barCustom, () -> barColor.is("Custom")));
            }
            case NAME -> {
                list.add(new dev.ui.clickgui.SettingsPopover.Entry(nameColor, always));
            }
            case HEALTH -> {
                list.add(new dev.ui.clickgui.SettingsPopover.Entry(healthColor, always));
                list.add(new dev.ui.clickgui.SettingsPopover.Entry(healthCustom, () -> healthColor.is("Custom")));
            }
            case ARMOR -> list.add(new dev.ui.clickgui.SettingsPopover.Entry(armorLayout, always));
            case HAND -> list.add(new dev.ui.clickgui.SettingsPopover.Entry(handShow, always));
            case OFFHAND -> list.add(new dev.ui.clickgui.SettingsPopover.Entry(offhandShow, always));
            case DISTANCE -> {
                list.add(new dev.ui.clickgui.SettingsPopover.Entry(distanceColor, always));
            }
        }
        if (sizes.containsKey(part)) list.add(new dev.ui.clickgui.SettingsPopover.Entry(sizes.get(part), always));
        if (shadows.containsKey(part)) list.add(new dev.ui.clickgui.SettingsPopover.Entry(shadows.get(part), always));
        return list;
    }

    private final class Editor implements PreviewSetting.Painter {
        private static final float TRAY = 20;

        private Part dragged;
        private final List<float[]> bits = new ArrayList<>();
        private long lastPaint;
        private dev.ui.clickgui.PopoverHost host;

        @Override
        public void host(dev.ui.clickgui.PopoverHost host) {
            this.host = host;
        }
        private Part held;
        private float pressX, pressY;
        private float boxX1, boxY1, boxX2, boxY2;
        private float trayY;
        private float areaX, areaY, areaW, areaH;
        private final float[][] chips = new float[Part.values().length][2];

        @Override
        public void paint(Renderer2D r, float x, float y, float width, float height, float time, float mouseX, float mouseY) {
            areaX = x;
            areaY = y;
            areaW = width;
            areaH = height;
            float modelH = height - TRAY - 4 - TABS;
            float cx = x + width / 2;
            float cy = y + TABS + modelH / 2 + 4;
            float size = (modelH - 66) / 1.8f;

            int texW = Math.round(width);
            int texH = Math.round(modelH);
            PlayerPreview.request(texW, texH, size, -22, 0);
            GpuTextureView view = PlayerPreview.view();
            float glowOn = tabShow(2, showGlow);
            if (glowOn > 0) {
                float pulse = 0.85f + 0.15f * (float) Math.sin(time * 2);
                int glowColor = glow.previewColor();
                r.shadow(cx - 0.3f * size, cy - 0.85f * size, 0.6f * size, 1.7f * size, 10, 26, Color.withAlpha(glowColor, 0.3f * pulse * glowOn));
                if (view != null) {
                    var glowSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
                    float top = cy - texH / 2f;
                    float[] rings = { 3.5f, 2.4f, 1.3f };
                    for (int ring = 0; ring < rings.length; ring++) {
                        float alpha = (0.07f + ring * 0.06f) * pulse * glowOn;
                        int tint = Color.withAlpha(Color.lerp(glowColor, 0xFFFFFFFF, 0.35f), alpha);
                        for (int k = 0; k < 12; k++) {
                            double a = Math.PI * 2 * k / 12;
                            r.texture(view, glowSampler, x + (float) Math.cos(a) * rings[ring], top + (float) Math.sin(a) * rings[ring], texW, texH, 0, 1, 1, 0, 0, tint);
                        }
                    }
                }
            }
            if (view != null) {
                var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
                r.texture(view, sampler, x, cy - texH / 2f, texW, texH, 0, 1, 1, 0, 0, 0xFFFFFFFF);
                float chamsOn = tabShow(3, showChams);
                if (chamsOn > 0) {
                    r.texture(view, sampler, x, cy - texH / 2f, texW, texH, 0, 1, 1, 0, 0,
                        Color.withAlpha(chams.previewColor(), Math.max(0.15f, chams.previewOpacity()) * chamsOn));
                }
            } else {
                String hint = "join a world to see your player";
                r.text(Theme.REGULAR, hint, cx - Theme.REGULAR.width(hint, 7) / 2, cy - 4, 7, 0x60FFFFFF);
            }

            boxX1 = cx - 0.42f * size;
            boxX2 = cx + 0.42f * size;
            boxY1 = cy - 0.9f * size - 2;
            boxY2 = cy + 0.9f * size + 1;
            trayY = y + height - TRAY;
            if (show3d.isEnabled()) paint3d(r, time);
            if (!show2d.isEnabled()) {
                held = null;
                dragged = null;
                return;
            }
            if (held != null && dragged == null && Math.hypot(mouseX - pressX, mouseY - pressY) > 3) dragged = held;
            boolean overTray = dragged != null && mouseY >= trayY - 4;

            if (dragged != null && dragged != Part.BOX && !overTray) {
                int side = nearestSide(mouseX, mouseY);
                int spot = dragged == Part.BAR ? -1 : nearestAlign(side, mouseX, mouseY);
                float t = 6;
                int glow = 0x26FFFFFF;
                float bw = boxX2 - boxX1;
                float bh = boxY2 - boxY1;
                float along0 = side < 2 ? boxX1 : boxY1;
                float length = side < 2 ? bw : bh;
                float from = spot < 0 ? along0 : along0 + length * spot / 3;
                float span = spot < 0 ? length : length / 3;
                switch (side) {
                    case 0 -> r.rect(from, boxY1 - t - 2, span, t, 2, glow);
                    case 1 -> r.rect(from, boxY2 + 2, span, t, 2, glow);
                    case 2 -> r.rect(boxX1 - t - 2, from, t, span, 2, glow);
                    default -> r.rect(boxX2 + 2, from, t, span, 2, glow);
                }
            }

            float health = 0.55f + 0.45f * (float) Math.cos(time * 0.8);
            for (float[] hit : hits) Arrays.fill(hit, -1);
            recording = true;
            draw(r, null, null, boxX1, boxY1, boxX2, boxY2, health, 20 * health, "Player", 12, dragged);
            recording = false;
            current = null;

            paintTray(r, x, width, overTray);
            paintBits(r);

            if (dragged != null) {
                String text = title(dragged);
                float tw = Theme.MEDIUM.width(text, text()) + 10;
                r.rect(mouseX - tw / 2, mouseY - 7, tw, 14, 3, 0xE61C1C21);
                r.text(Theme.MEDIUM, text, mouseX - tw / 2 + 5, Theme.textY(Theme.MEDIUM, text(), mouseY), text(), 0xFFFFFFFF);
            }
        }

        private static final float TABS = 0;
        private float tabShow(int index, BooleanSetting on) {
            return on.isEnabled() ? 1 : 0;
        }

        private void paint3d(Renderer2D r, float time) {
            float size = (boxY2 - boxY1 - 3) / 1.8f;
            float cx = (boxX1 + boxX2) / 2;
            float feet = boxY2 - 1;
            double yaw = Math.toRadians(22);
            double pitch = Math.toRadians(12);
            float[] p = new float[16];
            for (int i = 0; i < 8; i++) {
                double bx = (i & 1) != 0 ? 0.3 : -0.3;
                double by = (i & 2) != 0 ? 1.8 : 0;
                double bz = (i & 4) != 0 ? 0.3 : -0.3;
                double rx = bx * Math.cos(yaw) - bz * Math.sin(yaw);
                double rz = bx * Math.sin(yaw) + bz * Math.cos(yaw);
                double ry = (by - 0.9) * Math.cos(pitch) - rz * Math.sin(pitch) + 0.9;
                p[i * 2] = cx + (float) rx * size;
                p[i * 2 + 1] = feet - (float) ry * size;
            }
            if (style3d.is("Shader")) glassPreview(r, p, time);
            else box3d(r, p, color3d.getColor(), outline3d.isEnabled());
        }

        private void glassPreview(Renderer2D r, float[] p, float time) {
            int bottom = color3d.getColor();
            int top = color3dTop.getColor();
            float noise = noise3d.getFloat();
            int[] ring = { 0, 1, 5, 4 };
            face(r, p, 2, 3, 6, Color.withAlpha(top, 0.1f), Color.withAlpha(top, 0.1f));
            for (int k = 0; k < 4; k++) {
                int a = ring[k];
                int b = ring[(k + 1) % 4];
                float breath = 1 + noise * 0.25f * (float) Math.sin(time * 1.7 + k * 1.3);
                face(r, p, a | 2, b | 2, a, Color.withAlpha(top, 0.07f * breath), Color.withAlpha(bottom, 0.36f * breath));
            }
            face(r, p, 0, 1, 4, Color.withAlpha(bottom, 0.3f), Color.withAlpha(bottom, 0.3f));

            float y = (time * 0.32f) % 1;
            float bandAlpha = Math.min(1, y / 0.15f) * Math.min(1, (1 - y) / 0.2f) * 0.55f;
            for (int k = 0; k < 4; k++) {
                int a = ring[k];
                int b = ring[(k + 1) % 4];
                float ax = p[a * 2] + (p[(a | 2) * 2] - p[a * 2]) * y;
                float ay = p[a * 2 + 1] + (p[(a | 2) * 2 + 1] - p[a * 2 + 1]) * y;
                float bx = p[b * 2] + (p[(b | 2) * 2] - p[b * 2]) * y;
                float by = p[b * 2 + 1] + (p[(b | 2) * 2 + 1] - p[b * 2 + 1]) * y;
                r.line(ax, ay, bx, by, 3, Color.withAlpha(Color.lerp(bottom, top, y), bandAlpha * 0.35f));
                r.line(ax, ay, bx, by, 1, Color.withAlpha(Color.lerp(0xFFFFFFFF, Color.lerp(bottom, top, y), 0.5f), bandAlpha));
            }
            if (!outline3d.isEnabled()) return;

            int[][] edges = { {0, 1}, {1, 5}, {5, 4}, {4, 0}, {2, 3}, {3, 7}, {7, 6}, {6, 2}, {0, 2}, {1, 3}, {4, 6}, {5, 7} };
            for (int e = 0; e < edges.length; e++) {
                int a = edges[e][0];
                int b = edges[e][1];
                int pieces = 8;
                for (int s = 0; s < pieces; s++) {
                    float t0 = s / (float) pieces;
                    float t1 = (s + 1) / (float) pieces;
                    float mid = (t0 + t1) / 2;
                    float h = (a & 2) != (b & 2) ? mid : (a & 2) != 0 ? 1 : 0;
                    float run = 0.5f + 0.5f * (float) Math.sin((h * 2.2f + e * 0.37f + (a & 2) * 0.3f) * 6 - time * 3.2f);
                    float glow = 1 - noise * 0.55f + noise * 0.75f * run * run;
                    int c = Color.lerp(Color.lerp(bottom, top, h), 0xFFFFFFFF, 0.45f);
                    float x0 = p[a * 2] + (p[b * 2] - p[a * 2]) * t0, y0 = p[a * 2 + 1] + (p[b * 2 + 1] - p[a * 2 + 1]) * t0;
                    float x1 = p[a * 2] + (p[b * 2] - p[a * 2]) * t1, y1 = p[a * 2 + 1] + (p[b * 2 + 1] - p[a * 2 + 1]) * t1;
                    r.line(x0, y0, x1, y1, 4, Color.withAlpha(c, Math.min(1, 0.16f * glow)));
                    r.line(x0, y0, x1, y1, 1.3f, Color.withAlpha(c, Math.min(1, 0.9f * glow)));
                }
            }
        }

        private void face(Renderer2D r, float[] p, int o, int along, int down, int topColor, int bottomColor) {
            float ox = p[o * 2], oy = p[o * 2 + 1];
            float ax = p[along * 2] - ox, ay = p[along * 2 + 1] - oy;
            float dx = p[down * 2] - ox, dy = p[down * 2 + 1] - oy;
            float la = (float) Math.hypot(ax, ay);
            float ld = (float) Math.hypot(dx, dy);
            if (la < 0.5f || ld < 0.5f) return;
            r.push();
            r.transform(ax / la, ay / la, dx / ld, dy / ld, ox, oy);
            r.gradient(0, 0, la, ld, 0, topColor, topColor, bottomColor, bottomColor);
            r.pop();
        }

        private void paintTray(Renderer2D r, float x, float width, boolean overTray) {
            if (overTray) r.rect(x, trayY - 2, width, TRAY + 2, 0, 0, 6, 6, 0x22FF5A5A);
            r.rect(x + 8, trayY - 2, width - 16, 1, overTray ? 0x60FF5A5A : 0x12FFFFFF);
            float chipX = x + 8;
            boolean any = false;
            for (Part part : Part.values()) {
                chips[part.ordinal()][0] = -1;
                if (toggle(part).isEnabled() || part == dragged) continue;
                String text = title(part);
                float tw = Theme.MEDIUM.width(text, text() - 0.5f) + 12;
                float chipY = trayY + 3;
                r.rect(chipX, chipY, tw, TRAY - 7, 3, 0x14FFFFFF);
                r.text(Theme.MEDIUM, text, chipX + 6, Theme.textY(Theme.MEDIUM, text() - 0.5f, chipY + (TRAY - 7) / 2), text() - 0.5f, 0x99FFFFFF);
                chips[part.ordinal()][0] = chipX;
                chips[part.ordinal()][1] = chipX + tw;
                chipX += tw + 4;
                any = true;
            }
            if (!any) {
                String hint = dragged != null ? "release to hide" : "drag here to hide";
                r.text(Theme.REGULAR, hint, x + width / 2 - Theme.REGULAR.width(hint, 6.5f) / 2,
                    Theme.textY(Theme.REGULAR, 6.5f, trayY + TRAY / 2 + 0.5f), 6.5f, overTray ? 0x99FF8A8A : 0x40FFFFFF);
            }
        }

        private void burst(Part part, float mouseX, float mouseY) {
            String text = title(part);
            float w = Theme.MEDIUM.width(text, text()) + 10;
            float h = 14;
            int tone = part == Part.BOX ? ESP.this.color.getColor() : part == Part.BAR ? 0xFF5CFF6A : part == Part.NAME ? nameColor.getColor()
                : part == Part.DISTANCE ? distanceColor.getColor() : 0xFFFFFFFF;
            java.util.concurrent.ThreadLocalRandom random = java.util.concurrent.ThreadLocalRandom.current();
            int count = Math.min(60, (int) (w * h / 6));
            for (int i = 0; i < count; i++) {
                float px = mouseX - w / 2 + random.nextFloat() * w;
                float py = mouseY - h / 2 + random.nextFloat() * h;
                float angle = (float) Math.atan2(py - mouseY, px - mouseX) + (random.nextFloat() - 0.5f) * 0.8f;
                float speed = 20 + random.nextFloat() * 50;
                int tint = random.nextFloat() < 0.5f ? tone : 0xFF2A2A30;
                bits.add(new float[] { px, py, (float) Math.cos(angle) * speed, (float) Math.sin(angle) * speed - 15, 0,
                    0.45f + random.nextFloat() * 0.4f, 1 + random.nextFloat() * 1.6f, Float.intBitsToFloat(tint) });
            }
        }

        private void paintBits(Renderer2D r) {
            long now = System.nanoTime();
            float delta = lastPaint == 0 ? 0 : Math.min((now - lastPaint) / 1.0e9f, 0.05f);
            lastPaint = now;
            bits.removeIf(bit -> (bit[4] += delta) >= bit[5]);
            for (float[] bit : bits) {
                bit[2] *= 1 - delta * 2.5f;
                bit[3] += 90 * delta;
                bit[0] += bit[2] * delta;
                bit[1] += bit[3] * delta;
                float t = bit[4] / bit[5];
                float size = bit[6] * (1 - t * 0.6f);
                r.rect(bit[0] - size / 2, bit[1] - size / 2, size, size, Color.multiplyAlpha(Float.floatToRawIntBits(bit[7]), 1 - t * t));
            }
        }

        private int nearestAlign(int side, float mouseX, float mouseY) {
            float t = side < 2 ? (mouseX - boxX1) / Math.max(1, boxX2 - boxX1) : (mouseY - boxY1) / Math.max(1, boxY2 - boxY1);
            return t < 1 / 3f ? 0 : t > 2 / 3f ? 2 : 1;
        }

        private int nearestSide(float mouseX, float mouseY) {
            float cx = (boxX1 + boxX2) / 2;
            float cy = (boxY1 + boxY2) / 2;
            float dx = (mouseX - cx) / Math.max(1, boxX2 - boxX1);
            float dy = (mouseY - cy) / Math.max(1, boxY2 - boxY1);
            if (Math.abs(dx) > Math.abs(dy)) return dx < 0 ? 2 : 3;
            return dy < 0 ? 0 : 1;
        }

        private boolean inside(float[] hit, float mouseX, float mouseY, float grow) {
            return hit[2] >= 0 && mouseX >= hit[0] - grow && mouseX <= hit[2] + grow && mouseY >= hit[1] - grow && mouseY <= hit[3] + grow;
        }

        private Part partAt(float mouseX, float mouseY) {
            for (Part part : Part.values()) {
                if (part != Part.BOX && toggle(part).isEnabled() && inside(hits[part.ordinal()], mouseX, mouseY, 2)) return part;
            }
            if (showBox.isEnabled() && inside(hits[Part.BOX.ordinal()], mouseX, mouseY, 2)) return Part.BOX;
            return null;
        }

        @Override
        public boolean press(float mouseX, float mouseY, int button) {
            if (!show2d.isEnabled()) return false;
            if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) {
                Part part = partAt(mouseX, mouseY);
                if (part == null || host == null) return false;
                host.toggle(new dev.ui.clickgui.SettingsPopover(part, title(part), entries(part), mouseX, mouseY));
                return true;
            }
            if (button != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return false;
            Part part = null;
            for (Part each : Part.values()) {
                float[] chip = chips[each.ordinal()];
                if (chip[0] >= 0 && mouseX >= chip[0] && mouseX <= chip[1] && mouseY >= trayY && mouseY <= trayY + TRAY) part = each;
            }
            if (part == null) part = partAt(mouseX, mouseY);
            if (part == null) return false;
            held = part;
            pressX = mouseX;
            pressY = mouseY;
            return true;
        }

        @Override
        public void release(float mouseX, float mouseY) {
            if (held == null) return;
            if (dragged == null) {
                held = null;
                return;
            }
            if (mouseY >= trayY - 4) {
                burst(dragged, mouseX, mouseY);
                toggle(dragged).set(false);
            } else {
                if (dragged != Part.BOX) {
                    int side = nearestSide(mouseX, mouseY);
                    side(dragged).set(SIDES.get(side));
                    if (dragged != Part.BAR) {
                        align(dragged).set(ALIGNS.get(nearestAlign(side, mouseX, mouseY)));
                        double out = switch (side) {
                            case 0 -> boxY1 - mouseY;
                            case 1 -> mouseY - boxY2;
                            default -> mouseY - boxY1;
                        };
                        orders.get(dragged).set(out);
                        for (Part other : Part.values()) {
                            if (other == dragged || other == Part.BOX || other == Part.BAR || !toggle(other).isEnabled()) continue;
                            if (!side(other).get().equals(side(dragged).get()) || !align(other).get().equals(align(dragged).get())) continue;
                            float[] hit = hits[other.ordinal()];
                            if (hit[2] < 0) continue;
                            float midY = (hit[1] + hit[3]) / 2;
                            orders.get(other).set((double) switch (side) {
                                case 0 -> boxY1 - midY;
                                case 1 -> midY - boxY2;
                                default -> midY - boxY1;
                            });
                        }
                    }
                }
                toggle(dragged).set(true);
            }
            dragged = null;
            held = null;
        }
    }
}
