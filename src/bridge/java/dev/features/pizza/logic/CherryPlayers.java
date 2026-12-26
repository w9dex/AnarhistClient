package dev.features.pizza.logic;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class CherryPlayers {
    public record Part(Display.ItemDisplay entity, String model, Vec3 offset, float scale) {
    }

    public static final class Rig {
        public final Display.ItemDisplay root;
        public final List<Part> parts = new ArrayList<>();
        public @Nullable Part weapon;
        public @Nullable Shulker hitbox;
        public String name = "";
        public int nameColor = 0xFFFFFFFF;
        public float health = -1;
        public boolean alive;
        public boolean teammate;
        public Vec3 feet = Vec3.ZERO;
        public float height = 1.8f;
        public float top;
        public boolean corpse;

        private Rig(Display.ItemDisplay root) {
            this.root = root;
        }

        public @Nullable Part head() {
            return parts.isEmpty() ? null : parts.getFirst();
        }

        public String weaponModel() {
            return weapon == null ? "" : weapon.model();
        }

        public boolean carriesBomb() {
            if (weapon != null && CherryWeapons.isBomb(weapon.model())) return true;
            for (Part part : parts) if (CherryWeapons.isBomb(part.model())) return true;
            for (net.minecraft.world.entity.Entity passenger : root.getPassengers()) {
                if (passenger instanceof Display.ItemDisplay display && display.itemRenderState() != null) {
                    var model = display.itemRenderState().itemStack().get(net.minecraft.core.component.DataComponents.ITEM_MODEL);
                    if (model != null && CherryWeapons.isBomb(model.getPath())) return true;
                }
            }
            return false;
        }

        public AABB box() {
            return new AABB(feet.x - 0.3, feet.y, feet.z - 0.3, feet.x + 0.3, feet.y + height, feet.z + 0.3);
        }
    }

    private static final CherryPlayers INSTANCE = new CherryPlayers();

    private List<Rig> rigs = List.of();
    private long scannedTick = -1;

    private CherryPlayers() {
    }

    public static CherryPlayers get() {
        return INSTANCE;
    }

    public List<Rig> rigs() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return List.of();
        long tick = mc.level.getGameTime();
        if (tick != scannedTick) {
            scannedTick = tick;
            rigs = scan(mc);
        }
        return rigs;
    }

    public @Nullable Rig rigOf(Entity entity) {
        for (Rig rig : rigs()) {
            if (rig.hitbox == entity || rig.root == entity) return rig;
            for (Part part : rig.parts) if (part.entity() == entity) return rig;
        }
        return null;
    }

    public static boolean active() {
        return dev.boot.Ruhtles.MODULES != null && dev.boot.Ruhtles.MODULES.get(dev.features.visuals.screen.ClickGui.class).mode.is("CherryPizza");
    }

    private static String model(ItemStack stack) {
        Identifier id = stack.get(DataComponents.ITEM_MODEL);
        return id == null ? "" : id.getPath();
    }

    private static List<Rig> scan(Minecraft mc) {
        List<Rig> found = new ArrayList<>();
        List<Shulker> hitboxes = new ArrayList<>();
        List<Display.TextDisplay> texts = new ArrayList<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Shulker shulker && shulker.isInvisible()) hitboxes.add(shulker);
            else if (entity instanceof Display.TextDisplay text) texts.add(text);
            else if (entity instanceof Display.ItemDisplay root && root.getVehicle() == null && root.getPassengers().size() >= 6) {
                Rig rig = build(root);
                if (rig != null) found.add(rig);
            }
        }
        for (Rig rig : found) {
            double best = 0.6 * 0.6;
            for (Shulker shulker : hitboxes) {
                double dx = shulker.getX() - rig.feet.x;
                double dz = shulker.getZ() - rig.feet.z;
                double d = dx * dx + dz * dz;
                if (d < best && Math.abs(shulker.getY() - rig.feet.y) < 1.5) {
                    best = d;
                    rig.hitbox = shulker;
                }
            }
            readTexts(rig, texts);
            rig.alive = !rig.corpse;
            rig.teammate = !rig.name.isEmpty();
        }
        return Collections.unmodifiableList(found);
    }

    private static @Nullable Rig build(Display.ItemDisplay root) {
        Rig rig = new Rig(root);
        float top = 0;
        for (Entity passenger : root.getPassengers()) {
            if (!(passenger instanceof Display.ItemDisplay display)) continue;
            Display.ItemDisplay.ItemRenderState item = display.itemRenderState();
            Display.RenderState render = display.renderState();
            if (item == null || render == null) continue;
            String model = model(item.itemStack());
            if (model.isEmpty()) continue;
            var transformation = render.transformation().get(1);
            Vec3 offset = new Vec3(transformation.translation().x(), transformation.translation().y(), transformation.translation().z());
            if (Math.abs(offset.y) > 50) return null;
            float scale = transformation.scale().y();
            Part part = new Part(display, model, offset, scale);
            if (scale < 4) {
                rig.weapon = part;
            } else {
                rig.parts.add(part);
                top = Math.max(top, (float) offset.y);
            }
        }
        if (rig.parts.size() < 6) return null;
        rig.parts.sort((a, b) -> Double.compare(b.offset().y, a.offset().y));
        rig.feet = root.position();
        rig.height = Math.max(1.2f, top + 0.45f);
        rig.top = top;
        rig.corpse = top < 1.0f;
        return rig;
    }

    private static boolean lying(Display.ItemDisplay bone) {
        Display.RenderState render = bone.renderState();
        if (render == null) return false;
        var transformation = render.transformation().get(1);
        org.joml.Vector3f up = new org.joml.Vector3f(0, 1, 0);
        transformation.leftRotation().transform(up);
        transformation.rightRotation().transform(up);
        double pitch = Math.toRadians(bone.getXRot());
        float upY = (float) (up.y * Math.cos(pitch) - up.z * Math.sin(pitch));
        return Math.abs(upY) < 0.5f;
    }

    private static void readTexts(Rig rig, List<Display.TextDisplay> texts) {
        for (Display.TextDisplay text : texts) {
            double dx = text.getX() - rig.feet.x;
            double dz = text.getZ() - rig.feet.z;
            double dy = text.getY() - rig.feet.y;
            if (dx * dx + dz * dz > 0.8 * 0.8 || dy < 0.5 || dy > 4) continue;
            Display.TextDisplay.TextRenderState state = text.textRenderState();
            Component component = state == null ? null : state.text();
            if (component == null) continue;
            String plain = component.getString().strip();
            if (plain.isEmpty()) continue;
            if (plain.endsWith("%")) {
                try {
                    rig.health = Math.clamp(Float.parseFloat(plain.substring(0, plain.length() - 1).strip()) / 100f, 0, 1);
                } catch (NumberFormatException ignored) {
                }
            } else {
                rig.name = plain;
                TextColor color = firstColor(component);
                if (color != null) rig.nameColor = 0xFF000000 | color.getValue();
            }
        }
    }

    private static @Nullable TextColor firstColor(Component component) {
        if (component.getStyle().getColor() != null) return component.getStyle().getColor();
        for (Component sibling : component.getSiblings()) {
            TextColor color = firstColor(sibling);
            if (color != null) return color;
        }
        return null;
    }
}
