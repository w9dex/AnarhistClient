package dev.features.characters;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.features.characters.cosmetic.Cosmetics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Draws a {@link CharacterPack} in place of the player model and moves what hangs on the player (hats, capes,
 * wings, cosmetics, held items) onto it.
 * <p>
 * Every part of the character turns about its own joint the way the matching part of the player model turns, so
 * walking, sneaking, swimming, riding and every pose of the game carry over. A vertex between two parts (shoulder,
 * hip, neck) blends both, so the mesh bends instead of tearing.
 */
public final class CharacterRender {
    private CharacterRender() {
    }

    /**
     * The character to draw for this render state: the one you wear, or for a friend (with Friend Models on) one of
     * the downloaded characters; otherwise null.
     */
    public static @Nullable CharacterPack active(EntityRenderState state) {
        if (!(state instanceof AvatarRenderState avatar)) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return null;
        if (avatar.id == mc.player.getId()) return Characters.worn();
        // a friend, shown as one of the downloaded characters
        String friend = dev.features.combat.FriendsModule.modelFor(avatar.id);
        return friend == null ? null : Characters.forFriend(friend);
    }

    public static ModelPart part(HumanoidModel<?> model, int part) {
        return switch (part) {
            case CharacterPack.HEAD -> model.head;
            case CharacterPack.BODY -> model.body;
            case CharacterPack.RIGHT_ARM -> model.rightArm;
            case CharacterPack.LEFT_ARM -> model.leftArm;
            case CharacterPack.RIGHT_LEG -> model.rightLeg;
            default -> model.leftLeg;
        };
    }

    /** From the vanilla part's resting pivot to the character's joint, in model units. */
    private static void toJoint(PoseStack poseStack, CharacterPack pack, ModelPart part, int index) {
        PartPose rest = part.getInitialPose();
        float[] j = pack.joints[index];
        poseStack.translate(j[0] - rest.x() / 16f, j[1] - rest.y() / 16f, j[2] - rest.z() / 16f);
    }

    /**
     * Moves the pose from the space of the vanilla part (what {@link ModelPart#translateAndRotate} gives) to the
     * matching place on the character, for things drawn as if they hung on the player model.
     */
    public static void fit(PoseStack poseStack, CharacterPack pack, String attachment) {
        CharacterPack.Attachment a = pack.attachments.get(attachment);
        if (a == null) return;
        poseStack.translate(a.ox() / 16f, a.oy() / 16f, a.oz() / 16f);
        poseStack.scale(a.scale(), a.scale(), a.scale());
        poseStack.translate(-a.px() / 16f, -a.py() / 16f, -a.pz() / 16f);
    }

    /** {@link ModelPart#translateAndRotate} of the vanilla part, then the attachment on the character. */
    public static void translateAndFit(PoseStack poseStack, CharacterPack pack, HumanoidModel<?> model, int index, String attachment) {
        ModelPart part = part(model, index);
        toJoint(poseStack, pack, part, index);
        part.translateAndRotate(poseStack);
        fit(poseStack, pack, attachment);
    }

    /**
     * For models drawn whole in the space of the player (cape, elytra) that hang on the body: moves them from the
     * back of the player model to the character's back. The body of the player rests at the origin.
     */
    public static void onBack(PoseStack poseStack, CharacterPack pack) {
        float[] j = pack.joints[CharacterPack.BODY];
        poseStack.translate(j[0], j[1], j[2]);
        fit(poseStack, pack, "back");
    }

    /** What goes before a vanilla {@code translateAndRotate} of this part so it lands on the character's joint. */
    public static void beforePart(PoseStack poseStack, CharacterPack pack, HumanoidModel<?> model, int index) {
        toJoint(poseStack, pack, part(model, index), index);
    }

    /** The upper limb's matrix turned about a joint (elbow or knee) of the resting model, around X. */
    static Matrix4f bend(Matrix4f upper, float[] joint, float angle) {
        if (angle == 0) return upper;
        return new Matrix4f(upper).translate(joint[0], joint[1], joint[2]).rotateX(angle).translate(-joint[0], -joint[1], -joint[2]);
    }

    /**
     * For things held in a hand: after {@code translateToHand} of the vanilla arm, follows the bend of the elbow
     * and puts the item into the character's hand.
     */
    public static void fitHand(PoseStack poseStack, CharacterPack pack, boolean right) {
        int arm = right ? CharacterPack.RIGHT_ARM : CharacterPack.LEFT_ARM;
        int forearm = right ? CharacterPack.RIGHT_FOREARM : CharacterPack.LEFT_FOREARM;
        float angle = -(right ? CharacterAnimator.elbowRight : CharacterAnimator.elbowLeft);
        if (angle != 0) {
            float[] s = pack.joints[arm];
            float[] e = pack.joints[forearm];
            // the pose is in the space of the arm with its origin on the character's shoulder joint
            poseStack.translate(e[0] - s[0], e[1] - s[1], e[2] - s[2]);
            poseStack.mulPose(new Matrix4f().rotationX(angle));
            poseStack.translate(s[0] - e[0], s[1] - e[1], s[2] - e[2]);
        }
        fit(poseStack, pack, right ? "right_hand" : "left_hand");
    }

    /** Where a part of the character is this frame, from the vertices at rest, in model space. */
    static Matrix4f skin(CharacterPack pack, ModelPart part, int index) {
        PoseStack poseStack = new PoseStack();
        toJoint(poseStack, pack, part, index);
        part.translateAndRotate(poseStack);
        float[] j = pack.joints[index];
        poseStack.translate(-j[0], -j[1], -j[2]);
        return new Matrix4f(poseStack.last().pose());
    }

    /**
     * Submits the character, posed like the player model is now. Call it after the model was set up, from a layer
     * of the player renderer.
     */
    public static void submit(CharacterPack pack, HumanoidModel<?> model, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay) {
        submit(pack, model, null, poseStack, collector, light, overlay);
    }

    /** As above, with the render state so hair and cloth can swing with the movement of the player. */
    public static void submit(CharacterPack pack, HumanoidModel<?> model, @Nullable AvatarRenderState state, PoseStack poseStack,
                              SubmitNodeCollector collector, int light, int overlay) {
        Matrix4f[] parts = new Matrix4f[CharacterPack.PARTS];
        for (int p = 0; p < 6; p++) parts[p] = skin(pack, part(model, p), p);
        // the forearms bend forward at the elbow, the shins backward at the knee, both in the space of the limb
        parts[CharacterPack.RIGHT_FOREARM] = bend(parts[CharacterPack.RIGHT_ARM], pack.joints[CharacterPack.RIGHT_FOREARM], -CharacterAnimator.elbowRight);
        parts[CharacterPack.LEFT_FOREARM] = bend(parts[CharacterPack.LEFT_ARM], pack.joints[CharacterPack.LEFT_FOREARM], -CharacterAnimator.elbowLeft);
        parts[CharacterPack.RIGHT_SHIN] = bend(parts[CharacterPack.RIGHT_LEG], pack.joints[CharacterPack.RIGHT_SHIN], CharacterAnimator.kneeRight);
        parts[CharacterPack.LEFT_SHIN] = bend(parts[CharacterPack.LEFT_LEG], pack.joints[CharacterPack.LEFT_SHIN], CharacterAnimator.kneeLeft);
        // the model parts are shared by every player, so the pose is worked out now and drawn whenever the
        // collector gets to it
        Skinned skinned = Skinned.of(pack, parts, null);
        // hair and cloth on spring bones (packs of version 3)
        SpringBones springs = SpringBones.of(pack, state != null ? state.id : -1);
        if (springs != null) {
            springs.update(parts, state);
            springs.deform(skinned.positions, skinned.normals, parts);
        } else {
            // older packs keep the hair on the head: below the neck it hangs and sways instead of tipping with it
            HairSway sway = HairSway.of(pack, state != null ? state.id : -1);
            if (sway != null) sway.apply(skinned.positions, skinned.normals, parts, model.head.yRot, state);
        }
        SoftBody soft = SoftBody.of(pack, state != null ? state.id : -1);
        if (soft != null) soft.apply(skinned.positions, parts, state);
        for (int c = 0; c < pack.chunks.size(); c++) {
            CharacterPack.Chunk chunk = pack.chunks.get(c);
            if (Cosmetics.isLayerHidden(pack.id(), chunk.texture())) continue;
            Identifier texture = pack.texture(chunk.texture());
            if (texture == null) continue;
            RenderType type = chunk.mode() == CharacterPack.TRANSLUCENT ? RenderTypes.entityTranslucent(texture) : RenderTypes.entityCutout(texture);
            int runStart = -1, runEnd = -1;
            for (int i = pack.chunkPieces[c]; i < pack.chunkPieces[c + 1]; i++) {
                CharacterPack.Piece piece = pack.pieces.get(i);
                if (Cosmetics.isLayerHidden(pack.id(), piece.key())) continue;
                if (piece.start() != runEnd) {
                    if (runStart >= 0) submitRun(skinned, state, texture, type, poseStack, collector, light, overlay, runStart, runEnd - runStart);
                    runStart = piece.start();
                }
                runEnd = piece.start() + piece.count();
            }
            if (runStart >= 0) submitRun(skinned, state, texture, type, poseStack, collector, light, overlay, runStart, runEnd - runStart);
        }
        // where the joints are, for the effects that hang on the body; the inventory preview fakes the rotation
        if (state != null && Math.abs(state.bodyRot - 180 - state.yRot) > 1e-3f) CharacterAnchors.record(pack, parts, state);
    }

    private static void submitRun(Skinned skinned, @Nullable AvatarRenderState state, Identifier texture, RenderType type, PoseStack poseStack,
                                  SubmitNodeCollector collector, int light, int overlay, int start, int count) {
        int[] indices = skinned.pack.indices;
        collector.submitCustomGeometry(poseStack, type, (pose, consumer) -> skinned.emit(pose, consumer, light, overlay, indices, start, count));
        if (state == null) return;
        dev.features.visuals.esp.Chams.forCustom(state, texture, (chamsType, color) ->
            collector.submitCustomGeometry(poseStack, chamsType, (pose, consumer) -> skinned.emit(pose, consumer, light, overlay, indices, start, count, color)));
    }

    /**
     * Submits the arm of the character for the first person view, in the pose the game set for the vanilla arm.
     *
     * @param right the right arm, else the left
     */
    public static void submitArm(CharacterPack pack, ModelPart arm, boolean right, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay) {
        int index = right ? CharacterPack.RIGHT_ARM : CharacterPack.LEFT_ARM;
        int[][] perPiece = pack.armIndices[right ? 0 : 1];
        int total = 0;
        for (int[] list : perPiece) total += list.length;
        if (total == 0) return;
        int[] all = new int[total];
        int at = 0;
        for (int[] list : perPiece) {
            System.arraycopy(list, 0, all, at, list.length);
            at += list.length;
        }
        PoseStack local = new PoseStack();
        arm.translateAndRotate(local);
        // the character's arms are thinner than the vanilla ones, a little bigger reads better on screen
        local.scale(1.15f, 1.15f, 1.15f);
        float[] j = pack.joints[index];
        local.translate(-j[0], -j[1], -j[2]);
        Matrix4f m = new Matrix4f(local.last().pose());
        Matrix4f[] parts = new Matrix4f[CharacterPack.PARTS];
        java.util.Arrays.fill(parts, m);
        Skinned skinned = Skinned.of(pack, parts, all);
        for (int c = 0; c < pack.pieces.size(); c++) {
            CharacterPack.Piece piece = pack.pieces.get(c);
            CharacterPack.Chunk chunk = pack.chunks.get(piece.chunk());
            int[] own = perPiece[c];
            if (own.length == 0 || Cosmetics.isLayerHidden(pack.id(), chunk.texture()) || Cosmetics.isLayerHidden(pack.id(), piece.key())) continue;
            Identifier texture = pack.texture(chunk.texture());
            if (texture == null) continue;
            RenderType type = chunk.mode() == CharacterPack.TRANSLUCENT ? RenderTypes.entityTranslucent(texture) : RenderTypes.entityCutout(texture);
            collector.submitCustomGeometry(poseStack, type, (pose, consumer) -> skinned.emit(pose, consumer, light, overlay, own, 0, own.length));
        }
    }

    /** The vertices of a pack posed for one frame, in model space. */
    private static final class Skinned {
        final CharacterPack pack;
        final float[] positions;
        final float[] normals;

        private Skinned(CharacterPack pack, float[] positions, float[] normals) {
            this.pack = pack;
            this.positions = positions;
            this.normals = normals;
        }

        static Skinned of(CharacterPack pack, Matrix4f[] parts, int @Nullable [] only) {
            int n = pack.share.length;
            float[] out = new float[n * 3];
            float[] outNormals = new float[n * 3];
            Vector3f a = new Vector3f();
            Vector3f b = new Vector3f();
            float[] p = pack.positions;
            float[] nr = pack.normals;
            boolean[] needed = null;
            if (only != null) {
                needed = new boolean[n];
                for (int i : only) needed[i] = true;
            }
            for (int v = 0; v < n; v++) {
                if (needed != null && !needed[v]) continue;
                int i3 = v * 3;
                float w = pack.share[v];
                Matrix4f ma = parts[pack.partA[v]];
                ma.transformPosition(p[i3], p[i3 + 1], p[i3 + 2], a);
                if (w < 0.999f) {
                    parts[pack.partB[v]].transformPosition(p[i3], p[i3 + 1], p[i3 + 2], b);
                    a.lerp(b, 1 - w);
                }
                out[i3] = a.x;
                out[i3 + 1] = a.y;
                out[i3 + 2] = a.z;
                ma.transformDirection(nr[i3], nr[i3 + 1], nr[i3 + 2], a);
                if (w < 0.999f) {
                    parts[pack.partB[v]].transformDirection(nr[i3], nr[i3 + 1], nr[i3 + 2], b);
                    a.lerp(b, 1 - w);
                }
                outNormals[i3] = a.x;
                outNormals[i3 + 1] = a.y;
                outNormals[i3 + 2] = a.z;
            }
            return new Skinned(pack, out, outNormals);
        }

        void emit(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay, int[] indices, int start, int count) {
            emit(pose, consumer, light, overlay, indices, start, count, 0xFFFFFFFF);
        }

        void emit(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay, int[] indices, int start, int count, int color) {
            Matrix4f m = pose.pose();
            Matrix3f normal = pose.normal();
            Vector3f v = new Vector3f();
            Vector3f n = new Vector3f();
            float[] uv = pack.uvs;
            int end = Math.min(indices.length, start + count);
            for (int t = start; t + 2 < end; t += 3) {
                // the entity render types draw quads: the third corner twice makes a triangle
                for (int k = 0; k < 4; k++) {
                    int i = indices[t + Math.min(k, 2)];
                    int i3 = i * 3;
                    m.transformPosition(positions[i3], positions[i3 + 1], positions[i3 + 2], v);
                    normal.transform(normals[i3], normals[i3 + 1], normals[i3 + 2], n);
                    float len = n.length();
                    if (len > 1e-6f) n.div(len);
                    consumer.addVertex(v.x, v.y, v.z, color, uv[i * 2], uv[i * 2 + 1], overlay, light, n.x, n.y, n.z);
                }
            }
        }
    }
}
