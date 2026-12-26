package dev.features.characters.cosmetic;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CosmeticModel {
    private static final float BLEND = 0.25f;

    public enum Anchor { HEAD, BODY }

    public enum Motion {
        IDLE("idle", "main", "anim", "animation"),
        MOVING("walking", "walk", "moving", "run"),
        SNEAKING("sneak"),
        SWIMMING("swimming", "swimmings", "swim", "water", "water_deep", "water_surface"),
        FLYING("elytra", "flying", "fly");

        final String[] names;

        Motion(String... names) {
            this.names = names;
        }
    }

    public final Cosmetic cosmetic;
    public final Identifier texture;
    public final Anchor anchor;
    public final float x, y, z, yaw, pitch, roll, scale;
    private final int frames;
    private final int frameTime;
    private final BedrockGeometry geometry;
    private final Map<String, BedrockAnimation> animations = new LinkedHashMap<>();

    private final long start = System.nanoTime();
    private @Nullable BedrockAnimation current;
    private @Nullable BedrockAnimation previous;
    private float currentStart;
    private float previousStart;
    private float switchedAt = -10;

    private final Map<String, float[]> pose = new HashMap<>();
    private final Matrix4f matrix = new Matrix4f();
    private final Matrix3f normal = new Matrix3f();
    private final Vector3f vector = new Vector3f();

    CosmeticModel(Cosmetic cosmetic, JsonObject json) {
        this.cosmetic = cosmetic;
        this.texture = cosmetic.texture();
        anchor = "head".equals(string(json, "anchor")) ? Anchor.HEAD : Anchor.BODY;
        x = number(json, "x", 0);
        y = number(json, "y", 0);
        z = number(json, "z", 0);
        yaw = number(json, "yaw", 0);
        pitch = number(json, "pitch", 0);
        roll = number(json, "roll", 0);
        scale = number(json, "scale", 1);
        frames = Math.max(1, (int) number(json, "frames", 1));
        frameTime = Math.max(1, (int) number(json, "frameTime", 1));
        geometry = BedrockGeometry.parse(json.getAsJsonObject("geometry"));
        if (json.has("animations")) {
            for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject("animations").entrySet()) {
                BedrockAnimation animation = BedrockAnimation.parse(entry.getKey(), entry.getValue().getAsJsonObject());
                animations.putIfAbsent(animation.name, animation);
            }
        }
    }

    private @Nullable Boolean front;

    public boolean isFront() {
        if (front == null) {
            double sum = 0;
            int count = 0;
            for (BedrockGeometry.Bone bone : geometry.roots) {
                java.util.ArrayDeque<BedrockGeometry.Bone> stack = new java.util.ArrayDeque<>();
                stack.push(bone);
                while (!stack.isEmpty()) {
                    BedrockGeometry.Bone b = stack.pop();
                    for (BedrockGeometry.Cube cube : b.cubes) {
                        for (BedrockGeometry.Quad quad : cube.quads) {
                            float[] v = quad.vertices();
                            for (int i = 0; i < 4; i++) sum += v[i * 5 + 2];
                            count += 4;
                        }
                    }
                    b.children.forEach(stack::push);
                }
            }
            front = count > 0 && sum / count + z < -1;
        }
        return front;
    }

    private float seconds() {
        return (System.nanoTime() - start) / 1.0e9f;
    }

    private @Nullable BedrockAnimation pick(Motion motion) {
        Motion[] order = switch (motion) {
            case FLYING, SWIMMING -> new Motion[] { motion, Motion.MOVING, Motion.IDLE };
            case SNEAKING, MOVING -> new Motion[] { motion, Motion.IDLE };
            case IDLE -> new Motion[] { Motion.IDLE };
        };
        for (Motion m : order) {
            for (String name : m.names) {
                BedrockAnimation animation = animations.get(name);
                if (animation != null) return animation;
            }
        }
        for (BedrockAnimation animation : animations.values()) {
            if (!animation.name.equals("gui") && !animation.name.equals("afk")) return animation;
        }
        return null;
    }

    public void render(Matrix4f base, VertexConsumer consumer, int light, Motion motion) {
        render(base, consumer, light, motion, null);
    }

    public void render(Matrix4f base, VertexConsumer consumer, int light, Motion motion, @Nullable Map<String, float[]> extra) {
        float now = seconds();
        BedrockAnimation wanted = pick(motion);
        if (wanted != current) {
            previous = current;
            previousStart = currentStart;
            current = wanted;
            currentStart = now;
            switchedAt = now;
        }

        pose.clear();
        float blend = Math.min(1, (now - switchedAt) / BLEND);
        if (previous != null && blend < 1) previous.apply(previous.localTime(now - previousStart), 1 - blend, pose);
        if (current != null) current.apply(current.localTime(now - currentStart), previous == null ? 1 : blend, pose);

        if (extra != null) {
            for (Map.Entry<String, float[]> entry : extra.entrySet()) {
                float[] p = pose.computeIfAbsent(entry.getKey(), k -> new float[] { 0, 0, 0, 0, 0, 0, 1, 1, 1 });
                for (int i = 0; i < 3; i++) p[i] += entry.getValue()[i];
            }
        }

        float vOffset = frames > 1 ? (int) (now * 20 / frameTime) % frames / (float) frames : 0;
        for (BedrockGeometry.Bone bone : geometry.roots) renderBone(bone, base, consumer, light, vOffset);
    }

    private void renderBone(BedrockGeometry.Bone bone, Matrix4f parent, VertexConsumer consumer, int light, float vOffset) {
        float[] p = pose.get(bone.name);
        Matrix4f m = new Matrix4f(parent);
        if (p != null) m.translate(p[3], p[4], p[5]);
        m.translate(bone.pivotX, bone.pivotY, bone.pivotZ);
        float rx = bone.rotX + (p == null ? 0 : p[0]);
        float ry = bone.rotY + (p == null ? 0 : p[1]);
        float rz = bone.rotZ + (p == null ? 0 : p[2]);
        if (rz != 0) m.rotateZ(rz);
        if (ry != 0) m.rotateY(ry);
        if (rx != 0) m.rotateX(rx);
        if (p != null && (p[6] != 1 || p[7] != 1 || p[8] != 1)) {
            if (p[6] == 0 && p[7] == 0 && p[8] == 0) return;
            m.scale(p[6], p[7], p[8]);
        }
        m.translate(-bone.pivotX, -bone.pivotY, -bone.pivotZ);

        for (BedrockGeometry.Cube cube : bone.cubes) {
            matrix.set(m);
            if (cube.rotated) {
                matrix.translate(cube.pivotX, cube.pivotY, cube.pivotZ);
                if (cube.rotZ != 0) matrix.rotateZ(cube.rotZ);
                if (cube.rotY != 0) matrix.rotateY(cube.rotY);
                if (cube.rotX != 0) matrix.rotateX(cube.rotX);
                matrix.translate(-cube.pivotX, -cube.pivotY, -cube.pivotZ);
            }
            matrix.normal(normal);
            emit(cube.quads, consumer, light, vOffset);
        }
        for (BedrockGeometry.Bone child : bone.children) renderBone(child, m, consumer, light, vOffset);
    }

    private void emit(List<BedrockGeometry.Quad> quads, VertexConsumer consumer, int light, float vOffset) {
        for (BedrockGeometry.Quad quad : quads) {
            normal.transform(quad.normalX(), quad.normalY(), quad.normalZ(), vector);
            if (vector.lengthSquared() > 0) vector.normalize();
            float nx = vector.x, ny = vector.y, nz = vector.z;
            float[] v = quad.vertices();
            for (int i = 0; i < 4; i++) {
                matrix.transformPosition(v[i * 5], v[i * 5 + 1], v[i * 5 + 2], vector);
                consumer.addVertex(vector.x, vector.y, vector.z, 0xFFFFFFFF, v[i * 5 + 3], v[i * 5 + 4] + vOffset, OverlayTexture.NO_OVERLAY, light, nx, ny, nz);
            }
        }
    }

    private static float number(JsonObject json, String key, float fallback) {
        return json.has(key) ? json.get(key).getAsFloat() : fallback;
    }

    private static @Nullable String string(JsonObject json, String key) {
        return json.has(key) ? json.get(key).getAsString() : null;
    }
}
