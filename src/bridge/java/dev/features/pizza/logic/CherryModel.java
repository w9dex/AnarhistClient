package dev.features.pizza.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.gfx.canvas.Renderer2D;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class CherryModel {
    public record Bone(String model, float tx, float ty, float tz, float qx, float qy, float qz, float qw, float scale) {
    }

    private static final Bone[] BONES = {
        new Bone("20ef2a2aedcbb520", 0.06f, 1.11f, 0.49f, -0.53451717f, 0.70423067f, 0.20717561f, 0.41884232f, 16),
        new Bone("513d2b01e70b5edb", 0.07f, 1.14f, 0.07f, 0.09807729f, 0.4806452f, -0.032373417f, 0.8708117f, 16),
        new Bone("ec5ec4a7d7ef0212", -0.04f, 1.2f, 0.34f, -0.45621866f, 0.6586919f, -0.035950147f, 0.5972412f, 16),
        new Bone("65930d257f0176cd", 0.08f, 0.68f, -0.15f, 0.21156593f, 0.2665998f, -0.019947324f, 0.94008857f, 16),
        new Bone("27dd84e93103714a", 0.03f, 0.38f, -0.26f, 0.35314637f, 0.2603929f, -0.060571305f, 0.8965569f, 16),
        new Bone("5ada1935d635b117", 0.31f, 1.0f, 0.51f, -0.53451717f, 0.70423067f, 0.20717561f, 0.41884232f, 16),
        new Bone("e205313919e723f8", 0.0f, 0.69f, 0.0f, 0.09087809f, 0.34417495f, -0.045978073f, 0.9333653f, 16),
        new Bone("c3a80799d57e24a7", 0.11f, 1.37f, 0.1f, 0.05373816f, 0.74132407f, 0.012725118f, 0.6688714f, 16),
        new Bone("9bd2a0afdd6ab7b2", -0.06f, 0.45f, 0.34f, 0.1614144f, 0.12416808f, -0.0505709f, 0.9777373f, 16),
        new Bone("ec47ec6de65e2229", 0.32f, 1.05f, -0.24f, -0.4660185f, 0.20269062f, 0.3119889f, 0.80274916f, 16),
        new Bone("2de3f4eec7feeb07", 0.25f, 1.19f, -0.13f, 0.095455356f, 0.39445868f, 0.26701048f, 0.8740687f, 16),
        new Bone("d0b96b2e750f5ce7", -0.07f, 0.68f, 0.17f, -0.25252104f, 0.106614195f, -0.0071587237f, 0.9616732f, 16),
        new Bone("aacdfe10545c5a53", 0.03f, 0.91f, 0.03f, 0.096081346f, 0.4362941f, -0.03710811f, 0.8938897f, 16),
        new Bone("b7ec359790d5d06c", 0.48f, 0.94f, -0.06f, -0.4660185f, 0.20269062f, 0.3119889f, 0.80274916f, 16),
        new Bone("cf1bee32be4f3e7f", 0.4f, 0.99f, 0.44f, -0.081794456f, 0.6444616f, -0.35147098f, 0.6741269f, 0.4f),
    };

    public static java.util.List<Bone> pose() {
        return java.util.List.of(BONES);
    }

    private record Face(Vector3f tl, Vector3f tr, Vector3f bl, Identifier texture, float u0, float v0, float u1, float v1) {
    }

    private static @Nullable List<Face> faces;
    private static boolean failed;
    private static Object loadedWith;

    private CherryModel() {
    }

    public static boolean available() {
        return faces() != null;
    }

    private static @Nullable List<Face> faces() {
        Minecraft mc = Minecraft.getInstance();
        Object resources = mc.getResourceManager();
        if (resources != loadedWith) {
            loadedWith = resources;
            failed = false;
            faces = null;
        }
        if (faces == null && !failed) {
            try {
                faces = build();
            } catch (Exception e) {
                failed = true;
            }
        }
        return faces;
    }

    private static List<Face> build() throws Exception {
        List<Face> list = new ArrayList<>();
        for (Bone bone : BONES) {
            JsonObject model = read(Identifier.withDefaultNamespace("models/item/" + bone.model() + ".json"));
            if (model == null) throw new IllegalStateException("no " + bone.model());
            JsonObject textures = model.getAsJsonObject("textures");
            Quaternionf turn = new Quaternionf(bone.qx(), bone.qy(), bone.qz(), bone.qw());
            for (JsonElement element : model.getAsJsonArray("elements")) {
                JsonObject cube = element.getAsJsonObject();
                float[] f = floats(cube.getAsJsonArray("from"));
                float[] t = floats(cube.getAsJsonArray("to"));
                JsonObject rotation = cube.has("rotation") ? cube.getAsJsonObject("rotation") : null;
                JsonObject facesJson = cube.getAsJsonObject("faces");
                for (String side : facesJson.keySet()) {
                    JsonObject face = facesJson.getAsJsonObject(side);
                    float[][] corners = corners(side, f, t);
                    int steps = face.has("rotation") ? (face.get("rotation").getAsInt() / 90) & 3 : 0;
                    float[] uv = face.has("uv") ? floats(face.getAsJsonArray("uv")) : new float[] { 0, 0, 16, 16 };
                    String ref = face.get("texture").getAsString();
                    if (ref.startsWith("#")) ref = textures.get(ref.substring(1)).getAsString();
                    Identifier id = Identifier.parse(ref.contains(":") ? ref : "minecraft:" + ref);
                    Identifier texture = Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/" + id.getPath() + ".png");
                    float[] tl = corners[steps];
                    float[] tr = corners[(steps + 1) & 3];
                    float[] bl = corners[(steps + 3) & 3];
                    list.add(new Face(place(tl, rotation, bone, turn), place(tr, rotation, bone, turn), place(bl, rotation, bone, turn),
                        texture, uv[0] / 16, uv[1] / 16, uv[2] / 16, uv[3] / 16));
                }
            }
        }
        return list;
    }

    private static float[][] corners(String side, float[] f, float[] t) {
        return switch (side) {
            case "north" -> new float[][] { {t[0], t[1], f[2]}, {f[0], t[1], f[2]}, {f[0], f[1], f[2]}, {t[0], f[1], f[2]} };
            case "south" -> new float[][] { {f[0], t[1], t[2]}, {t[0], t[1], t[2]}, {t[0], f[1], t[2]}, {f[0], f[1], t[2]} };
            case "west" -> new float[][] { {f[0], t[1], f[2]}, {f[0], t[1], t[2]}, {f[0], f[1], t[2]}, {f[0], f[1], f[2]} };
            case "east" -> new float[][] { {t[0], t[1], t[2]}, {t[0], t[1], f[2]}, {t[0], f[1], f[2]}, {t[0], f[1], t[2]} };
            case "up" -> new float[][] { {f[0], t[1], f[2]}, {t[0], t[1], f[2]}, {t[0], t[1], t[2]}, {f[0], t[1], t[2]} };
            default -> new float[][] { {f[0], f[1], t[2]}, {t[0], f[1], t[2]}, {t[0], f[1], f[2]}, {f[0], f[1], f[2]} };
        };
    }

    private static Vector3f place(float[] corner, @Nullable JsonObject rotation, Bone bone, Quaternionf turn) {
        Vector3f p = new Vector3f(corner[0], corner[1], corner[2]);
        if (rotation != null) {
            float[] origin = floats(rotation.getAsJsonArray("origin"));
            float angle = (float) Math.toRadians(rotation.get("angle").getAsFloat());
            p.sub(origin[0], origin[1], origin[2]);
            switch (rotation.get("axis").getAsString()) {
                case "x" -> p.rotateX(angle);
                case "y" -> p.rotateY(angle);
                default -> p.rotateZ(angle);
            }
            p.add(origin[0], origin[1], origin[2]);
        }
        p.div(16).sub(0.5f, 0.5f, 0.5f);
        p.set(-p.x, p.y, -p.z);
        p.mul(bone.scale());
        turn.transform(p);
        p.add(bone.tx(), bone.ty(), bone.tz());
        return p;
    }

    private static float[] floats(JsonArray array) {
        float[] out = new float[array.size()];
        for (int i = 0; i < out.length; i++) out[i] = array.get(i).getAsFloat();
        return out;
    }

    private static @Nullable JsonObject read(Identifier id) throws Exception {
        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(id);
        if (resource.isEmpty()) return null;
        try (Reader reader = resource.get().openAsReader()) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    public static void draw(Renderer2D r, float feetX, float feetY, float scale, float yaw, float pitch) {
        List<Face> list = faces();
        if (list == null) return;
        double cy = Math.cos(Math.toRadians(yaw));
        double sy = Math.sin(Math.toRadians(yaw));
        double cp = Math.cos(Math.toRadians(pitch));
        double sp = Math.sin(Math.toRadians(pitch));
        record Shown(float[] tl, float[] tr, float[] bl, float depth, Face face) {
        }
        List<Shown> shown = new ArrayList<>(list.size());
        for (Face face : list) {
            float[] tl = project(face.tl(), feetX, feetY, scale, cy, sy, cp, sp);
            float[] tr = project(face.tr(), feetX, feetY, scale, cy, sy, cp, sp);
            float[] bl = project(face.bl(), feetX, feetY, scale, cy, sy, cp, sp);
            float cross = (tr[0] - tl[0]) * (bl[1] - tl[1]) - (tr[1] - tl[1]) * (bl[0] - tl[0]);
            if (cross <= 0) continue;
            shown.add(new Shown(tl, tr, bl, (tl[2] + tr[2] + bl[2]) / 3, face));
        }
        shown.sort((a, b) -> Float.compare(a.depth(), b.depth()));
        for (Shown s : shown) {
            float ux = s.tr()[0] - s.tl()[0];
            float uy = s.tr()[1] - s.tl()[1];
            float vx = s.bl()[0] - s.tl()[0];
            float vy = s.bl()[1] - s.tl()[1];
            float w = Math.max(0.5f, (float) Math.hypot(ux, uy));
            float h = Math.max(0.5f, (float) Math.hypot(vx, vy));
            Face f = s.face();
            r.push();
            r.transform(ux / w, uy / w, vx / h, vy / h, s.tl()[0], s.tl()[1]);
            r.texture(f.texture(), 0, 0, w, h, f.u0(), f.v0(), f.u1(), f.v1(), 0, 0xFFFFFFFF, false);
            r.pop();
        }
    }

    private static float[] project(Vector3f p, float feetX, float feetY, float scale, double cy, double sy, double cp, double sp) {
        double x = p.x * cy + p.z * sy;
        double z = -p.x * sy + p.z * cy;
        double y = p.y * cp - z * sp;
        double depth = p.y * sp + z * cp;
        return new float[] { feetX + (float) x * scale, feetY - (float) y * scale, (float) depth };
    }
}
