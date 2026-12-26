package dev.gfx.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.math.Transformation;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.io.Reader;
import java.util.Optional;

public final class WeaponPreview {
    private static int width, height;
    private static float size, yaw, pitch;
    private static long requested;
    private static @Nullable String model;
    private static Display.@Nullable ItemDisplay entity;
    private static final Vector3f center = new Vector3f();
    private static float extent = 1;
    private static @Nullable EntityRenderState ours;
    private static @Nullable GpuTextureView view;

    private WeaponPreview() {
    }

    public static void request(String model, int width, int height, float size, float yaw, float pitch) {
        WeaponPreview.width = Math.max(1, width);
        WeaponPreview.height = Math.max(1, height);
        WeaponPreview.size = size;
        WeaponPreview.yaw = yaw;
        WeaponPreview.pitch = pitch;
        if (!model.equals(WeaponPreview.model)) {
            WeaponPreview.model = model;
            view = null;
            fit(model);
            if (entity != null) entity.setItemStack(stack(model));
        }
        requested = System.nanoTime();
    }

    public static Display.@Nullable ItemDisplay entity() {
        return entity;
    }

    private static ItemStack stack(String model) {
        ItemStack stack = new ItemStack(Items.STICK);
        stack.set(DataComponents.ITEM_MODEL, Identifier.withDefaultNamespace(model));
        return stack;
    }

    private static final java.util.Map<String, Integer> SIZES = new java.util.HashMap<>();

    public static @Nullable String pick(java.util.List<String> models) {
        String best = null;
        int most = -1;
        for (String m : models) {
            int n = SIZES.computeIfAbsent(m, WeaponPreview::elements);
            if (n > most) {
                most = n;
                best = m;
            }
        }
        return best;
    }

    private static int elements(String model) {
        try {
            Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(Identifier.withDefaultNamespace("models/item/" + model + ".json"));
            if (resource.isEmpty()) return 0;
            try (Reader reader = resource.get().openAsReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                return json.has("elements") ? json.getAsJsonArray("elements").size() : 0;
            }
        } catch (Exception e) {
            return 0;
        }
    }

    public static void extract(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || model == null || System.nanoTime() - requested > 200_000_000L) {
            ours = null;
            if (mc.level == null) entity = null;
            return;
        }
        if (entity == null || entity.level() != mc.level) {
            entity = new Display.ItemDisplay(net.minecraft.world.entity.EntityTypes.ITEM_DISPLAY, mc.level);
            entity.setItemStack(stack(model));
        }
        Vector3f middle = new Vector3f(-center.x, center.y, -center.z);
        Quaternionf turn = new Quaternionf().rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(yaw));
        float s = 1 / Math.max(0.01f, extent);
        Vector3f translation = turn.transform(new Vector3f(middle).mul(s)).negate();
        entity.setTransformation(new Transformation(translation, turn, new Vector3f(s, s, s), null));
        entity.tick();
        if (entity.renderState() == null) return;
        EntityRenderState state = mc.getEntityRenderDispatcher().getRenderer(entity).createRenderState(entity, 1.0F);
        state.shadowPieces.clear();
        state.outlineColor = 0;
        ours = state;
        Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI);
        graphics.entity(state, Math.round(size), new Vector3f(), rotation, null, 0, 0, width, height);
    }

    public static boolean capture(EntityRenderState state, GpuTextureView texture) {
        if (state != ours || ours == null) return false;
        view = texture;
        return true;
    }

    public static @Nullable GpuTextureView view() {
        return Minecraft.getInstance().level == null || System.nanoTime() - requested > 300_000_000L ? null : view;
    }

    private static void fit(String model) {
        center.set(0);
        extent = 1;
        try {
            Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(Identifier.withDefaultNamespace("models/item/" + model + ".json"));
            if (resource.isEmpty()) return;
            JsonObject json;
            try (Reader reader = resource.get().openAsReader()) {
                json = JsonParser.parseReader(reader).getAsJsonObject();
            }
            if (!json.has("elements")) return;
            Matrix4f transform = new Matrix4f();
            if (json.has("display") && json.getAsJsonObject("display").has("none")) {
                JsonObject none = json.getAsJsonObject("display").getAsJsonObject("none");
                Vector3f t = vector(none, "translation", 0).mul(0.0625f);
                Vector3f r = vector(none, "rotation", 0);
                Vector3f sc = vector(none, "scale", 1);
                transform.translate(t).rotate(new Quaternionf().rotationXYZ((float) Math.toRadians(r.x), (float) Math.toRadians(r.y), (float) Math.toRadians(r.z))).scale(sc);
            }
            transform.translate(-0.5f, -0.5f, -0.5f);
            Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE);
            for (JsonElement element : json.getAsJsonArray("elements")) {
                JsonObject e = element.getAsJsonObject();
                Vector3f from = vector(e, "from", 0).mul(1 / 16f), to = vector(e, "to", 0).mul(1 / 16f);
                for (int i = 0; i < 8; i++) {
                    Vector3f corner = new Vector3f((i & 1) == 0 ? from.x : to.x, (i & 2) == 0 ? from.y : to.y, (i & 4) == 0 ? from.z : to.z);
                    transform.transformPosition(corner);
                    min.min(corner);
                    max.max(corner);
                }
            }
            if (min.x > max.x) return;
            center.set(min).add(max).mul(0.5f);
            extent = Math.max(max.x - min.x, Math.max(max.y - min.y, max.z - min.z));
        } catch (Exception ignored) {
        }
    }

    private static Vector3f vector(JsonObject json, String key, float fallback) {
        if (!json.has(key)) return new Vector3f(fallback);
        JsonArray array = json.getAsJsonArray(key);
        return new Vector3f(array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat());
    }
}
