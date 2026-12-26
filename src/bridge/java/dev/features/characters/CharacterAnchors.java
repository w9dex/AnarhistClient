package dev.features.characters;

import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

public final class CharacterAnchors {
    public record Snapshot(long nanos, Vec3 headTop, Vec3 neck, Vec3 pelvis, Vec3 rightShoulder, Vec3 leftShoulder, Vec3 rightHand,
                           Vec3 leftHand, Vec3 rightHip, Vec3 leftHip, Vec3 rightFoot, Vec3 leftFoot, Vec3 back, Vec3 lowerBack,
                           double headHeight, double headScale) {
    }

    private static final float MODEL_SCALE = 0.9375f;
    private static final float MODEL_Y = 1.501f;
    private static final long FRESH_NANOS = 300_000_000L;

    private static final java.util.Map<Integer, Snapshot> LAST = new java.util.concurrent.ConcurrentHashMap<>();

    private CharacterAnchors() {
    }

    public static @Nullable Snapshot current(int entity) {
        Snapshot s = LAST.get(entity);
        if (s == null || System.nanoTime() - s.nanos > FRESH_NANOS) return null;
        net.minecraft.client.player.LocalPlayer self = net.minecraft.client.Minecraft.getInstance().player;
        if (self != null && entity == self.getId() && Characters.worn() == null) return null;
        return s;
    }

    static void record(CharacterPack pack, Matrix4f[] parts, AvatarRenderState state) {
        float drop = state.isCrouching ? 2 / 16f : 0;
        Vector3f q = new Vector3f();
        float[][] j = pack.joints;

        CharacterPack.Attachment head = pack.attachments.get("head");
        float headScale = head != null ? head.scale() : 1;
        float[] neckRest = j[CharacterPack.HEAD];
        float[] topRest = head != null
            ? new float[]{neckRest[0] + head.ox() / 16, neckRest[1] + (head.oy() - 4 * headScale) / 16, neckRest[2] + head.oz() / 16}
            : new float[]{neckRest[0], neckRest[1] - 0.5f, neckRest[2]};

        float hipY = (j[CharacterPack.RIGHT_LEG][1] + j[CharacterPack.LEFT_LEG][1]) / 2;
        float[] pelvisRest = {(j[CharacterPack.RIGHT_LEG][0] + j[CharacterPack.LEFT_LEG][0]) / 2, hipY,
            (j[CharacterPack.RIGHT_LEG][2] + j[CharacterPack.LEFT_LEG][2]) / 2};
        CharacterPack.Attachment back = pack.attachments.get("back");
        float[] body = j[CharacterPack.BODY];
        float[] backRest = back != null ? new float[]{body[0] + back.ox() / 16, body[1] + back.oy() / 16, body[2] + back.oz() / 16}
            : new float[]{body[0], body[1] + 0.1f, body[2] + 0.12f};
        backRest[2] = Math.min(backRest[2], body[2] + 0.25f);
        float[] lowerBackRest = {backRest[0], hipY, backRest[2]};

        if (LAST.size() > 64) LAST.clear();
        LAST.put(state.id, new Snapshot(System.nanoTime(),
            local(parts[CharacterPack.HEAD], topRest, drop, q),
            local(parts[CharacterPack.HEAD], neckRest, drop, q),
            local(parts[CharacterPack.BODY], pelvisRest, drop, q),
            local(parts[CharacterPack.RIGHT_ARM], j[CharacterPack.RIGHT_ARM], drop, q),
            local(parts[CharacterPack.LEFT_ARM], j[CharacterPack.LEFT_ARM], drop, q),
            local(parts[CharacterPack.RIGHT_FOREARM], hand(pack, true), drop, q),
            local(parts[CharacterPack.LEFT_FOREARM], hand(pack, false), drop, q),
            local(parts[CharacterPack.RIGHT_LEG], j[CharacterPack.RIGHT_LEG], drop, q),
            local(parts[CharacterPack.LEFT_LEG], j[CharacterPack.LEFT_LEG], drop, q),
            local(parts[CharacterPack.RIGHT_SHIN], foot(j[CharacterPack.RIGHT_SHIN]), drop, q),
            local(parts[CharacterPack.LEFT_SHIN], foot(j[CharacterPack.LEFT_SHIN]), drop, q),
            local(parts[CharacterPack.BODY], backRest, drop, q),
            local(parts[CharacterPack.BODY], lowerBackRest, drop, q),
            (neckRest[1] - topRest[1]) * MODEL_SCALE, headScale));
    }

    static float[] hand(CharacterPack pack, boolean right) {
        float[] sh = pack.joints[right ? CharacterPack.RIGHT_ARM : CharacterPack.LEFT_ARM];
        float[] el = pack.joints[right ? CharacterPack.RIGHT_FOREARM : CharacterPack.LEFT_FOREARM];
        CharacterPack.Attachment a = pack.attachments.get(right ? "right_hand" : "left_hand");
        if (a != null) return new float[]{sh[0] + a.ox() / 16, sh[1] + a.oy() / 16 - 1 / 16f, sh[2] + a.oz() / 16};
        return new float[]{el[0] + (el[0] - sh[0]) * 0.9f, el[1] + (el[1] - sh[1]) * 0.9f, el[2] + (el[2] - sh[2]) * 0.9f};
    }

    private static float[] foot(float[] knee) {
        return new float[]{knee[0], 1.5f - 0.03f, knee[2]};
    }

    private static Vec3 local(Matrix4f part, float[] p, float drop, Vector3f q) {
        part.transformPosition(p[0], p[1], p[2], q);
        return new Vec3(-q.x * MODEL_SCALE, (MODEL_Y - q.y) * MODEL_SCALE - drop, -q.z * MODEL_SCALE);
    }
}
