package dev.features.pizza.visuals;

import dev.core.event.render.RenderHudEvent;
import dev.ui.kit.Theme;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.Projector;
import dev.gfx.canvas.Renderer2D;
import dev.features.pizza.logic.CherryPlayers;
import dev.features.pizza.logic.CherryWeapons;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class CherryESP extends Module {
    private static final int SHADOW = 0xB4000000;

    private enum Part { BOX, NAME, WEAPON, DISTANCE, BOMB }
    private static final java.util.List<String> SIDES = java.util.List.of("Top", "Bottom", "Left", "Right");
    private static final java.util.List<String> ALIGNS = java.util.List.of("Start", "Center", "End");

    private final dev.core.module.setting.PreviewSetting preview = add(new dev.core.module.setting.PreviewSetting("Preview", 190, new Editor()));
    private final ColorSetting enemyColor = hidden(new ColorSetting("Enemy Color", "", 0xFFFF5A5A));
    private final BooleanSetting showBox = hidden(new BooleanSetting("Box Shown", "", true));
    private final BooleanSetting teammates = add(new BooleanSetting("Teammates", "Boxes on your teammates too", false));
    private final ColorSetting teammateColor = add(new ColorSetting("Teammate Color", "", 0xFF5AB4FF).visibleWhen(this.teammates::isEnabled));
    private final dev.core.module.setting.ModeSetting box = hidden(new dev.core.module.setting.ModeSetting("Box", "How the box is drawn", "Full",
        java.util.List.of("Full", "Corners", "Rounded")));
    private final NumberSetting rounding = hidden(new NumberSetting("Rounding", "How round the corners of the box are", 3, 1, 10, 0.5));
    private final BooleanSetting chams = add(new BooleanSetting("Chams", "The whole body glows filled in its color, through walls", false));
    private final NumberSetting chamsFill = add(new NumberSetting("Chams Fill", "How much the body is filled", 0.55, 0, 1, 0.05).visibleWhen(this.chams::isEnabled));
    private final NumberSetting chamsGlow = add(new NumberSetting("Chams Glow", "How far the glow around the body reaches", 0.3, 0, 1, 0.05).visibleWhen(this.chams::isEnabled));
    private final BooleanSetting skeleton = add(new BooleanSetting("Skeleton", "Lines between the bones of the body", false));
    private final BooleanSetting outline = hidden(new BooleanSetting("Outline", "Thin dark lines around the box", true));
    private final BooleanSetting name = hidden(new BooleanSetting("Name", "The name over a teammate", true));
    private final BooleanSetting weapon = hidden(new BooleanSetting("Weapon", "What the player holds", true));
    private final BooleanSetting distance = hidden(new BooleanSetting("Distance", "Meters to the player", false));
    private final BooleanSetting bomb = hidden(new BooleanSetting("Bomb", "Bomb over the player carrying the C4", true));
    private final NumberSetting textSize = hidden(new NumberSetting("Text Size", "How big the texts are", 7, 5, 12, 0.5));
    private final dev.core.module.setting.ModeSetting nameSide = hidden(new dev.core.module.setting.ModeSetting("Name Side", "", "Top", SIDES));
    private final dev.core.module.setting.ModeSetting weaponSide = hidden(new dev.core.module.setting.ModeSetting("Weapon Side", "", "Bottom", SIDES));
    private final dev.core.module.setting.ModeSetting distanceSide = hidden(new dev.core.module.setting.ModeSetting("Distance Side", "", "Bottom", SIDES));
    private final dev.core.module.setting.ModeSetting bombSide = hidden(new dev.core.module.setting.ModeSetting("Bomb Side", "", "Top", SIDES));
    private final dev.core.module.setting.ModeSetting nameAlign = hidden(new dev.core.module.setting.ModeSetting("Name Align", "", "Center", ALIGNS));
    private final dev.core.module.setting.ModeSetting weaponAlign = hidden(new dev.core.module.setting.ModeSetting("Weapon Align", "", "Center", ALIGNS));
    private final dev.core.module.setting.ModeSetting distanceAlign = hidden(new dev.core.module.setting.ModeSetting("Distance Align", "", "Center", ALIGNS));
    private final dev.core.module.setting.ModeSetting bombAlign = hidden(new dev.core.module.setting.ModeSetting("Bomb Align", "", "End", ALIGNS));

    private final float[][] hits = new float[Part.values().length][4];
    private boolean recording;

    private <S extends dev.core.module.setting.Setting<?>> S hidden(S setting) {
        setting.visibleWhen(() -> false);
        return add(setting);
    }

    private BooleanSetting toggle(Part part) {
        return switch (part) {
            case BOX -> showBox;
            case NAME -> name;
            case WEAPON -> weapon;
            case DISTANCE -> distance;
            case BOMB -> bomb;
        };
    }

    private dev.core.module.setting.ModeSetting side(Part part) {
        return switch (part) {
            case BOX, NAME -> nameSide;
            case WEAPON -> weaponSide;
            case DISTANCE -> distanceSide;
            case BOMB -> bombSide;
        };
    }

    private dev.core.module.setting.ModeSetting align(Part part) {
        return switch (part) {
            case BOX, NAME -> nameAlign;
            case WEAPON -> weaponAlign;
            case DISTANCE -> distanceAlign;
            case BOMB -> bombAlign;
        };
    }

    private java.util.List<dev.ui.clickgui.SettingsPopover.Entry> entries(Part part) {
        java.util.function.BooleanSupplier always = () -> true;
        if (part == Part.BOX) {
            return java.util.List.of(
                new dev.ui.clickgui.SettingsPopover.Entry(box, always),
                new dev.ui.clickgui.SettingsPopover.Entry(rounding, () -> box.is("Rounded")),
                new dev.ui.clickgui.SettingsPopover.Entry(outline, always),
                new dev.ui.clickgui.SettingsPopover.Entry(enemyColor, always));
        }
        return java.util.List.of(new dev.ui.clickgui.SettingsPopover.Entry(textSize, always));
    }

    private static String title(Part part) {
        return switch (part) {
            case BOX -> "Box";
            case NAME -> "Name";
            case WEAPON -> "Weapon";
            case DISTANCE -> "Distance";
            case BOMB -> "Bomb";
        };
    }

    private final Map<Integer, float[]> boxes = new HashMap<>();
    private long lastFrame;

    public CherryESP() {
        super("CherryESP", "CherryPizza: boxes on enemies and teammates with their weapon", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        boxes.clear();
    }

    @EventHandler
    private void onWorld(dev.core.event.render.WorldRenderEvent event) {
        if (!skeleton.isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        dev.gfx.world.World3D.Mesh lines = event.world.mesh(dev.gfx.world.World3D.Layer.GLOW_XRAY);
        Vec3 camera = event.world.camera();
        for (CherryPlayers.Rig rig : CherryPlayers.get().rigs()) {
            if (!rig.alive || rig.teammate && !teammates.isEnabled()) continue;
            int color = rig.teammate ? teammateColor.getColor() : enemyColor.getColor();
            java.util.List<CherryPlayers.Part> parts = rig.parts;
            for (int i = 1; i < parts.size(); i++) {
                Vec3 from = parts.get(i).offset();
                int best = -1;
                double bestDistance = 0.7 * 0.7;
                for (int j = 0; j < i; j++) {
                    double d = parts.get(j).offset().distanceToSqr(from);
                    if (d < bestDistance) {
                        bestDistance = d;
                        best = j;
                    }
                }
                if (best < 0) continue;
                Vec3 a = rig.feet.add(from);
                Vec3 b = rig.feet.add(parts.get(best).offset());
                dev.gfx.world.JapanFx.streak(lines, camera, a, b, 0.045, Color.withAlpha(color, 0.35f), Color.withAlpha(color, 0.35f));
                dev.gfx.world.JapanFx.streak(lines, camera, a, b, 0.018, color, color);
            }
        }
        lines.submit();
    }

    public static int chamsColor(net.minecraft.world.entity.Entity entity) {
        if (!(entity instanceof net.minecraft.world.entity.Display.ItemDisplay)) return 0;
        CherryESP module = dev.boot.Ruhtles.MODULES == null ? null : dev.boot.Ruhtles.MODULES.get(CherryESP.class);
        if (module == null || !module.isEnabled() || !module.chams.isEnabled() || !CherryPlayers.active()) return 0;
        for (CherryPlayers.Rig rig : CherryPlayers.get().rigs()) {
            boolean part = rig.weapon != null && rig.weapon.entity() == entity;
            for (CherryPlayers.Part bone : rig.parts) part |= bone.entity() == entity;
            if (!part) continue;
            if (!rig.alive || rig.teammate && !module.teammates.isEnabled()) return 0;
            int color = rig.teammate ? module.teammateColor.getColor() : module.enemyColor.getColor();
            return 0xFF000000 | color;
        }
        return 0;
    }

    @EventHandler
    private void onRender(RenderHudEvent event) {
        if (chams.isEnabled()) dev.features.visuals.esp.Glow.overrideParams(1.2f, chamsGlow.getFloat(), chamsFill.getFloat(), 0.9f);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gui.hud.isHidden()) return;
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        float follow = 1 - (float) Math.exp(-delta * 28);
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        Set<Integer> seen = new HashSet<>();
        for (CherryPlayers.Rig rig : CherryPlayers.get().rigs()) {
            if (!rig.alive || rig.teammate && !teammates.isEnabled()) continue;
            float[] rect = screenBox(rig.box());
            if (rect == null) continue;
            int id = rig.root.getId();
            seen.add(id);
            float[] shown = boxes.computeIfAbsent(id, k -> rect.clone());
            for (int i = 0; i < 4; i++) shown[i] += (rect[i] - shown[i]) * follow;
            if (!Float.isFinite(shown[0] + shown[1] + shown[2] + shown[3])) System.arraycopy(rect, 0, shown, 0, 4);
            draw(event.renderer, rig, shown, rig.feet.distanceTo(camera));
        }
        boxes.keySet().retainAll(seen);
    }

    private void draw(Renderer2D r, CherryPlayers.Rig rig, float[] b, double meters) {
        draw(r, b, rig.teammate, rig.name, CherryWeapons.name(rig.weaponModel()), meters, rig);
    }

    private void draw(Renderer2D r, float[] b, boolean teammate, String playerName, String held, double meters, CherryPlayers.Rig rig) {
        float w = b[2] - b[0];
        float h = b[3] - b[1];
        if (!(w >= 1 && h >= 1) || w > 4000 || h > 4000) return;
        int c = teammate ? teammateColor.getColor() : enemyColor.getColor();
        boolean dark = outline.isEnabled();
        if (!showBox.isEnabled() || dragging == Part.BOX) {
        } else if (box.is("Rounded")) {
            float round = Math.min(rounding.getFloat(), Math.min(w, h) / 3);
            if (dark) r.outline(b[0] - 1, b[1] - 1, w + 2, h + 2, round + 1, 1, SHADOW);
            if (dark && w > 4 && h > 4) r.outline(b[0] + 2, b[1] + 2, w - 4, h - 4, Math.max(0, round - 2), 1, SHADOW);
            r.outline(b[0], b[1], w, h, round, 2, c);
        } else if (box.is("Corners") && Math.min(w, h) >= 8) {
            float len = Math.clamp(Math.min(w, h) * 0.25f, 3, Math.min(18, Math.min(w, h) * 0.45f));
            if (dark) corners(r, b[0] - 1, b[1] - 1, w + 2, h + 2, len + 1, 1, SHADOW);
            corners(r, b[0], b[1], w, h, len, 2, c);
            if (dark && w > 4 && h > 4) corners(r, b[0] + 2, b[1] + 2, w - 4, h - 4, Math.max(0, len - 2), 1, SHADOW);
        } else {
            if (dark) edges(r, b[0] - 1, b[1] - 1, w + 2, h + 2, 1, SHADOW);
            edges(r, b[0], b[1], w, h, 2, c);
            if (dark && w > 4 && h > 4) edges(r, b[0] + 2, b[1] + 2, w - 4, h - 4, 1, SHADOW);
        }

        if (recording) {
            float[] hit = hits[Part.BOX.ordinal()];
            hit[0] = b[0];
            hit[1] = b[1];
            hit[2] = b[2];
            hit[3] = b[3];
        }
        float size = textSize.getFloat();
        float[] slotUsed = new float[12];
        for (Part part : Part.values()) {
            if (part == Part.BOX || !toggle(part).isEnabled() || part == dragging) continue;
            String text = switch (part) {
                case NAME -> playerName;
                case WEAPON -> held;
                case BOMB -> rig == null || rig.carriesBomb() ? "Bomb" : "";
                default -> String.format(Locale.ROOT, "%.0fm", meters);
            };
            if (text.isEmpty()) continue;
            int color = part == Part.NAME ? 0xFFFFFFFF : part == Part.WEAPON ? 0xFFE6E6E6 : 0xFFBBBBBB;
            float tw = Theme.MEDIUM.width(text, size);
            float th = size;
            int side = SIDES.indexOf(side(part).get());
            int spot = ALIGNS.indexOf(align(part).get());
            int slot = side * 3 + spot;
            float tx;
            float ty;
            if (side < 2) {
                tx = spot == 0 ? b[0] : spot == 1 ? b[0] + w / 2 - tw / 2 : b[2] - tw;
                ty = side == 0 ? b[1] - slotUsed[slot] - th - 3 : b[3] + slotUsed[slot] + 3;
            } else {
                tx = side == 2 ? b[0] - tw - 4 : b[2] + 4;
                ty = spot == 0 ? b[1] + slotUsed[slot] : spot == 1 ? (b[1] + b[3]) / 2 - th / 2 + slotUsed[slot] : b[3] - th - slotUsed[slot];
            }
            slotUsed[slot] += th + 2;
            label(r, text, tx + tw / 2, ty, size, color);
            if (recording) {
                float[] hit = hits[part.ordinal()];
                hit[0] = tx;
                hit[1] = ty;
                hit[2] = tx + tw;
                hit[3] = ty + th;
            }
        }
    }

    private Part dragging;

    private final class Editor implements dev.core.module.setting.PreviewSetting.Painter {
        private static final float TRAY = 20;
        private Part held;
        private dev.ui.clickgui.PopoverHost host;

        @Override
        public void host(dev.ui.clickgui.PopoverHost host) {
            this.host = host;
        }

        private Part under(float mouseX, float mouseY) {
            for (Part each : Part.values()) {
                if (each == Part.BOX || !toggle(each).isEnabled()) continue;
                float[] hit = hits[each.ordinal()];
                if (hit[2] >= 0 && mouseX >= hit[0] - 2 && mouseX <= hit[2] + 2 && mouseY >= hit[1] - 2 && mouseY <= hit[3] + 2) return each;
            }
            float[] box = hits[Part.BOX.ordinal()];
            if (showBox.isEnabled() && box[2] >= 0 && mouseX >= box[0] - 2 && mouseX <= box[2] + 2 && mouseY >= box[1] - 2 && mouseY <= box[3] + 2) {
                return Part.BOX;
            }
            return null;
        }
        private float pressX, pressY;
        private float boxX1, boxY1, boxX2, boxY2;
        private float trayY;
        private final float[][] chips = new float[Part.values().length][2];

        @Override
        public void paint(Renderer2D r, float x, float y, float width, float height, float time, float mouseX, float mouseY) {
            float modelH = height - TRAY - 4;
            float cx = x + width / 2;
            float cy = y + modelH / 2 + 4;
            float size = (modelH - 56) / 1.8f;
            int texW = Math.round(width);
            int texH = Math.round(modelH);
            boolean theirs = dev.features.pizza.logic.CherryModel.available();
            if (theirs) dev.features.pizza.logic.CherryModel.draw(r, cx, cy + 0.9f * size + 1, size, 200, 8);
            if (!theirs) dev.gfx.world.PlayerPreview.request(texW, texH, size, -22, 0);
            com.mojang.renderpearl.api.textures.GpuTextureView view = theirs ? null : dev.gfx.world.PlayerPreview.view();
            if (theirs) {
            } else if (view != null) {
                r.texture(view, com.mojang.blaze3d.systems.RenderSystem.getSamplerCache().getClampToEdge(com.mojang.renderpearl.api.textures.FilterMode.NEAREST),
                    x, cy - texH / 2f, texW, texH, 0, 1, 1, 0, 0, 0xFFFFFFFF);
            } else {
                String hint = "join a world to see your player";
                r.text(Theme.REGULAR, hint, cx - Theme.REGULAR.width(hint, 7) / 2, cy - 4, 7, 0x60FFFFFF);
            }
            boxX1 = cx - 0.42f * size;
            boxX2 = cx + 0.42f * size;
            boxY1 = cy - 0.9f * size - 2;
            boxY2 = cy + 0.9f * size + 1;
            trayY = y + height - TRAY;
            if (held != null && dragging == null && Math.hypot(mouseX - pressX, mouseY - pressY) > 3) dragging = held;
            boolean overTray = dragging != null && mouseY >= trayY - 4;

            if (dragging != null && !overTray) {
                int side = nearestSide(mouseX, mouseY);
                int spot = nearestSpot(side, mouseX, mouseY);
                float t = 6;
                float length = side < 2 ? boxX2 - boxX1 : boxY2 - boxY1;
                float from = (side < 2 ? boxX1 : boxY1) + length * spot / 3;
                switch (side) {
                    case 0 -> r.rect(from, boxY1 - t - 2, length / 3, t, 2, 0x26FFFFFF);
                    case 1 -> r.rect(from, boxY2 + 2, length / 3, t, 2, 0x26FFFFFF);
                    case 2 -> r.rect(boxX1 - t - 2, from, t, length / 3, 2, 0x26FFFFFF);
                    default -> r.rect(boxX2 + 2, from, t, length / 3, 2, 0x26FFFFFF);
                }
            }

            for (float[] hit : hits) java.util.Arrays.fill(hit, -1);
            boolean mate = teammates.isEnabled() && (int) (time / 3) % 2 == 1;
            recording = true;
            draw(r, new float[] { boxX1, boxY1, boxX2, boxY2 }, mate, mate ? "Teammate" : "Name", "Rifle", 18, null);
            recording = false;

            if (overTray) r.rect(x, trayY - 2, width, TRAY + 2, 0, 0, 6, 6, 0x22FF5A5A);
            r.rect(x + 8, trayY - 2, width - 16, 1, overTray ? 0x60FF5A5A : 0x12FFFFFF);
            float chipX = x + 8;
            boolean any = false;
            for (Part part : Part.values()) {
                chips[part.ordinal()][0] = -1;
                if (toggle(part).isEnabled() || part == dragging) continue;
                String text = title(part);
                float tw = Theme.MEDIUM.width(text, 6.5f) + 12;
                r.rect(chipX, trayY + 3, tw, TRAY - 7, 3, 0x14FFFFFF);
                r.text(Theme.MEDIUM, text, chipX + 6, Theme.textY(Theme.MEDIUM, 6.5f, trayY + 3 + (TRAY - 7) / 2), 6.5f, 0x99FFFFFF);
                chips[part.ordinal()][0] = chipX;
                chips[part.ordinal()][1] = chipX + tw;
                chipX += tw + 4;
                any = true;
            }
            if (!any) {
                String hint = dragging != null ? "release to hide" : "drag here to hide";
                r.text(Theme.REGULAR, hint, x + width / 2 - Theme.REGULAR.width(hint, 6.5f) / 2,
                    Theme.textY(Theme.REGULAR, 6.5f, trayY + TRAY / 2 + 0.5f), 6.5f, overTray ? 0x99FF8A8A : 0x40FFFFFF);
            }
            if (dragging != null) {
                String text = title(dragging);
                float tw = Theme.MEDIUM.width(text, 7) + 10;
                r.rect(mouseX - tw / 2, mouseY - 7, tw, 14, 3, 0xE61C1C21);
                r.text(Theme.MEDIUM, text, mouseX - tw / 2 + 5, Theme.textY(Theme.MEDIUM, 7, mouseY), 7, 0xFFFFFFFF);
            }
        }

        private int nearestSide(float mouseX, float mouseY) {
            float dx = (mouseX - (boxX1 + boxX2) / 2) / Math.max(1, boxX2 - boxX1);
            float dy = (mouseY - (boxY1 + boxY2) / 2) / Math.max(1, boxY2 - boxY1);
            if (Math.abs(dx) > Math.abs(dy)) return dx < 0 ? 2 : 3;
            return dy < 0 ? 0 : 1;
        }

        private int nearestSpot(int side, float mouseX, float mouseY) {
            float t = side < 2 ? (mouseX - boxX1) / Math.max(1, boxX2 - boxX1) : (mouseY - boxY1) / Math.max(1, boxY2 - boxY1);
            return t < 1 / 3f ? 0 : t > 2 / 3f ? 2 : 1;
        }

        @Override
        public boolean press(float mouseX, float mouseY, int button) {
            if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) {
                Part under = under(mouseX, mouseY);
                if (under == null || host == null) return false;
                host.toggle(new dev.ui.clickgui.SettingsPopover(under, title(under), entries(under), mouseX, mouseY));
                return true;
            }
            if (button != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return false;
            Part part = null;
            for (Part each : Part.values()) {
                if (each == Part.BOX) continue;
                float[] chip = chips[each.ordinal()];
                if (chip[0] >= 0 && mouseX >= chip[0] && mouseX <= chip[1] && mouseY >= trayY && mouseY <= trayY + TRAY) part = each;
                float[] hit = hits[each.ordinal()];
                if (part == null && toggle(each).isEnabled() && hit[2] >= 0
                    && mouseX >= hit[0] - 2 && mouseX <= hit[2] + 2 && mouseY >= hit[1] - 2 && mouseY <= hit[3] + 2) part = each;
            }
            if (part == null) {
                float[] chip = chips[Part.BOX.ordinal()];
                if (chip[0] >= 0 && mouseX >= chip[0] && mouseX <= chip[1] && mouseY >= trayY && mouseY <= trayY + TRAY) part = Part.BOX;
                else if (under(mouseX, mouseY) == Part.BOX) part = Part.BOX;
            }
            if (part == null) return false;
            held = part;
            pressX = mouseX;
            pressY = mouseY;
            return true;
        }

        @Override
        public void release(float mouseX, float mouseY) {
            if (held == null) return;
            if (dragging != null) {
                if (mouseY >= trayY - 4) {
                    toggle(dragging).set(false);
                } else if (dragging == Part.BOX) {
                    toggle(dragging).set(true);
                } else {
                    int side = nearestSide(mouseX, mouseY);
                    side(dragging).set(SIDES.get(side));
                    align(dragging).set(ALIGNS.get(nearestSpot(side, mouseX, mouseY)));
                    toggle(dragging).set(true);
                }
            }
            dragging = null;
            held = null;
        }
    }

    private static void label(Renderer2D r, String text, float centerX, float y, float size, int color) {
        float x = centerX - Theme.MEDIUM.width(text, size) / 2;
        r.text(Theme.MEDIUM, text, x + 0.6f, y + 0.6f, size, 0xC0000000);
        r.text(Theme.MEDIUM, text, x, y, size, color);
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

    private static void edges(Renderer2D r, float x, float y, float w, float h, float t, int c) {
        r.rect(x, y, t, h, c);
        r.rect(x + t, y, w - t * 2, t, c);
        r.rect(x + w - t, y, t, h, c);
        r.rect(x + t, y + h - t, w - t * 2, t, c);
    }

    private static float[] screenBox(AABB bb) {
        float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            float[] p = Projector.toScreen(new Vec3((i & 1) == 0 ? bb.minX : bb.maxX, (i & 2) == 0 ? bb.minY : bb.maxY, (i & 4) == 0 ? bb.minZ : bb.maxZ));
            if (p == null || !Float.isFinite(p[0]) || !Float.isFinite(p[1])) return null;
            left = Math.min(left, p[0]);
            top = Math.min(top, p[1]);
            right = Math.max(right, p[0]);
            bottom = Math.max(bottom, p[1]);
        }
        return new float[] { left, top, right, bottom };
    }
}
