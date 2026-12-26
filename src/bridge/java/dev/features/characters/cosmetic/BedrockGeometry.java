package dev.features.characters.cosmetic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class BedrockGeometry {
    public final float textureWidth;
    public final float textureHeight;
    public final List<Bone> roots = new ArrayList<>();
    public final Map<String, Bone> bones = new HashMap<>();

    public static final class Bone {
        public final String name;
        public final float pivotX;
        public final float pivotY;
        public final float pivotZ;
        public final float rotX;
        public final float rotY;
        public final float rotZ;
        public final List<Cube> cubes = new ArrayList<>();
        public final List<Bone> children = new ArrayList<>();

        Bone(String name, float[] pivot, float[] rotation) {
            this.name = name;
            pivotX = -pivot[0];
            pivotY = pivot[1];
            pivotZ = pivot[2];
            rotX = (float) Math.toRadians(-rotation[0]);
            rotY = (float) Math.toRadians(-rotation[1]);
            rotZ = (float) Math.toRadians(rotation[2]);
        }
    }

    public static final class Cube {
        public final float pivotX;
        public final float pivotY;
        public final float pivotZ;
        public final float rotX;
        public final float rotY;
        public final float rotZ;
        public final boolean rotated;
        public final List<Quad> quads = new ArrayList<>(6);

        Cube(float[] pivot, float[] rotation) {
            pivotX = -pivot[0];
            pivotY = pivot[1];
            pivotZ = pivot[2];
            rotX = (float) Math.toRadians(-rotation[0]);
            rotY = (float) Math.toRadians(-rotation[1]);
            rotZ = (float) Math.toRadians(rotation[2]);
            rotated = rotX != 0 || rotY != 0 || rotZ != 0;
        }
    }

    public record Quad(float[] vertices, float normalX, float normalY, float normalZ) {
    }

    private BedrockGeometry(float textureWidth, float textureHeight) {
        this.textureWidth = textureWidth;
        this.textureHeight = textureHeight;
    }

    public static BedrockGeometry parse(JsonObject json) {
        JsonObject description = json.has("description") ? json.getAsJsonObject("description") : new JsonObject();
        float width = description.has("texture_width") ? description.get("texture_width").getAsFloat() : 64;
        float height = description.has("texture_height") ? description.get("texture_height").getAsFloat() : 64;
        BedrockGeometry geometry = new BedrockGeometry(width, height);

        List<String> parents = new ArrayList<>();
        List<Bone> order = new ArrayList<>();
        if (json.has("bones")) {
            for (JsonElement element : json.getAsJsonArray("bones")) {
                JsonObject bone = element.getAsJsonObject();
                Bone parsed = new Bone(bone.get("name").getAsString(), vec(bone, "pivot", 0), vec(bone, "rotation", 0));
                if (bone.has("cubes")) {
                    for (JsonElement cube : bone.getAsJsonArray("cubes")) parsed.cubes.add(geometry.cube(cube.getAsJsonObject()));
                }
                geometry.bones.put(parsed.name, parsed);
                order.add(parsed);
                parents.add(bone.has("parent") ? bone.get("parent").getAsString() : null);
            }
        }
        for (int i = 0; i < order.size(); i++) {
            Bone parent = parents.get(i) == null ? null : geometry.bones.get(parents.get(i));
            if (parent != null && parent != order.get(i)) parent.children.add(order.get(i));
            else geometry.roots.add(order.get(i));
        }
        return geometry;
    }

    private Cube cube(JsonObject json) {
        float[] origin = vec(json, "origin", 0);
        float[] size = vec(json, "size", 0);
        float inflate = json.has("inflate") ? json.get("inflate").getAsFloat() : 0;
        float[] pivot = json.has("pivot") ? vec(json, "pivot", 0) : new float[] { origin[0] + size[0] / 2, origin[1] + size[1] / 2, origin[2] + size[2] / 2 };
        Cube cube = new Cube(pivot, vec(json, "rotation", 0));

        float x0 = -(origin[0] + size[0]) - inflate;
        float x1 = -origin[0] + inflate;
        float y0 = origin[1] - inflate;
        float y1 = origin[1] + size[1] + inflate;
        float z0 = origin[2] - inflate;
        float z1 = origin[2] + size[2] + inflate;

        Map<String, float[]> faces = faces(json.get("uv"), size);
        for (Map.Entry<String, float[]> face : faces.entrySet()) {
            float[] uv = face.getValue();
            float[][] corners;
            float nx = 0, ny = 0, nz = 0;
            switch (face.getKey()) {
                case "north" -> {
                    corners = new float[][] { { x1, y1, z0 }, { x0, y1, z0 }, { x0, y0, z0 }, { x1, y0, z0 } };
                    nz = -1;
                }
                case "south" -> {
                    corners = new float[][] { { x0, y1, z1 }, { x1, y1, z1 }, { x1, y0, z1 }, { x0, y0, z1 } };
                    nz = 1;
                }
                case "east" -> {
                    corners = new float[][] { { x1, y1, z1 }, { x1, y1, z0 }, { x1, y0, z0 }, { x1, y0, z1 } };
                    nx = 1;
                }
                case "west" -> {
                    corners = new float[][] { { x0, y1, z0 }, { x0, y1, z1 }, { x0, y0, z1 }, { x0, y0, z0 } };
                    nx = -1;
                }
                case "up" -> {
                    corners = new float[][] { { x0, y1, z0 }, { x1, y1, z0 }, { x1, y1, z1 }, { x0, y1, z1 } };
                    ny = 1;
                }
                case "down" -> {
                    corners = new float[][] { { x0, y0, z1 }, { x1, y0, z1 }, { x1, y0, z0 }, { x0, y0, z0 } };
                    ny = -1;
                }
                default -> {
                    continue;
                }
            }
            float u1 = uv[0], v1 = uv[1], u2 = uv[0] + uv[2], v2 = uv[1] + uv[3];
            float[][] uvCorners = { { u1, v1 }, { u2, v1 }, { u2, v2 }, { u1, v2 } };
            int shift = Math.floorMod(Math.round(uv[4] / 90), 4);
            float[] vertices = new float[20];
            for (int i = 0; i < 4; i++) {
                float[] c = corners[i];
                float[] t = uvCorners[Math.floorMod(i - shift, 4)];
                vertices[i * 5] = c[0];
                vertices[i * 5 + 1] = c[1];
                vertices[i * 5 + 2] = c[2];
                vertices[i * 5 + 3] = t[0] / textureWidth;
                vertices[i * 5 + 4] = t[1] / textureHeight;
            }
            cube.quads.add(new Quad(vertices, nx, ny, nz));
        }
        return cube;
    }

    private static Map<String, float[]> faces(@Nullable JsonElement uv, float[] size) {
        Map<String, float[]> faces = new HashMap<>();
        if (uv == null) return faces;
        if (uv.isJsonArray()) {
            JsonArray box = uv.getAsJsonArray();
            float u = box.get(0).getAsFloat();
            float v = box.get(1).getAsFloat();
            float sx = (float) Math.floor(size[0]);
            float sy = (float) Math.floor(size[1]);
            float sz = (float) Math.floor(size[2]);
            faces.put("east", new float[] { u, v + sz, sz, sy, 0 });
            faces.put("north", new float[] { u + sz, v + sz, sx, sy, 0 });
            faces.put("west", new float[] { u + sz + sx, v + sz, sz, sy, 0 });
            faces.put("south", new float[] { u + 2 * sz + sx, v + sz, sx, sy, 0 });
            faces.put("up", new float[] { u + sz + sx, v + sz, -sx, -sz, 0 });
            faces.put("down", new float[] { u + 2 * sz + sx, v, -sx, sz, 0 });
            return faces;
        }
        for (Map.Entry<String, JsonElement> entry : uv.getAsJsonObject().entrySet()) {
            JsonObject face = entry.getValue().getAsJsonObject();
            if (!face.has("uv")) continue;
            float[] start = vec(face, "uv", 0);
            float[] extent = face.has("uv_size") ? vec(face, "uv_size", 0) : new float[] { 0, 0 };
            float rotation = face.has("uv_rotation") ? face.get("uv_rotation").getAsFloat() : 0;
            faces.put(entry.getKey().toLowerCase(Locale.ROOT), new float[] { start[0], start[1], extent[0], extent[1], rotation });
        }
        return faces;
    }

    static float[] vec(JsonObject json, String key, float fallback) {
        float[] out = { fallback, fallback, fallback };
        if (!json.has(key)) return out;
        JsonElement element = json.get(key);
        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (int i = 0; i < Math.min(3, array.size()); i++) out[i] = array.get(i).getAsFloat();
            if (array.size() == 2) out = new float[] { out[0], out[1] };
        } else if (element.isJsonPrimitive()) {
            float value = element.getAsFloat();
            out = new float[] { value, value, value };
        }
        return out;
    }
}
