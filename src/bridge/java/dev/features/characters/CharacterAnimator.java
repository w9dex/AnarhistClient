package dev.features.characters;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Poses a worn character like a body instead of a wooden doll: the vanilla model swings stiff arms and legs
 * ±80 degrees, here the legs take human sized steps with the knees bending as a leg comes forward, the elbows
 * stay soft, the body bobs with the steps, a jump tucks a knee, a fall spreads the arms, a landing sinks into the
 * knees, sneaking crouches and a rider sits. The arms glide into every pose instead of snapping, and after a few
 * seconds standing still the character starts to play: random clips of waving, swaying, folding its hands,
 * stretching, looking around and stepping from foot to foot.
 * <p>
 * Runs right after the vanilla {@code setupAnim} of the player model and changes its parts, so held items, hats,
 * capes and the like follow the new pose. The elbow and knee bends it works out are read by {@link CharacterRender}
 * for the forearms and the shins, which the vanilla model does not have.
 */
public final class CharacterAnimator {
    /** Bends of the frame, radians: the forearms forward, the shins backward. */
    public static float elbowRight, elbowLeft, kneeRight, kneeLeft;

    private static long lastNanos;
    private static float air;          // 0 on the ground, 1 in the air, eased
    private static float lastVy;
    private static boolean wasOnGround = true;
    private static float land;         // how deep the landing sinks in, fades out
    private static float landVelocity;
    private static float fallTime;     // seconds falling, for the flailing
    private static float sprint;       // 0 walking, 1 sprinting, eased
    private static float lastYaw = Float.NaN;
    private static float yawSpeed;     // degrees per second the body turns, smoothed
    private static float forward, lastForward, forwardAccel; // blocks per tick ahead, smoothed, and its change per second
    // the arms hang loose: they lag behind turns and starts and swing a little past when it stops
    private static float swayX, swayXv, swayZ, swayZv;
    private static float crouch;       // 0 standing, 1 crouched, eased
    private static float turnStep, turnPhase; // stepping on the spot while turning

    private CharacterAnimator() {
    }

    public static void apply(HumanoidModel<?> model, AvatarRenderState state) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        // the springs, jumps and landings follow your own movement; a friend shown as a character gets the rest
        boolean self = player != null && state.id == player.getId();
        float dt = 0;
        if (self) {
            long now = System.nanoTime();
            dt = lastNanos == 0 ? 0 : Math.min((now - lastNanos) / 1.0e9f, 0.1f);
            lastNanos = now;
        }
        float time = state.ageInTicks / 20f;

        float s = Mth.clamp(state.walkAnimationSpeed, 0, 1);
        float phase = state.walkAnimationPos * 0.6662f;
        float speedValue = state.speedValue <= 0 ? 1 : state.speedValue;
        boolean special = state.isPassenger || state.isFallFlying || state.swimAmount > 0 || state.isVisuallySwimming
            || state.isAutoSpinAttack || state.pose == net.minecraft.world.entity.Pose.SLEEPING;

        float elbowR = 0.22f, elbowL = 0.22f, kneeR = 0.04f, kneeL = 0.04f;
        float gaitBob = 0, gaitSide = 0, legSide = 0;
        if (self) {
            inertia(player, dt, special);
            // the crouch eases in and out, a little quicker going down
            float target = state.isCrouching && !special ? 1 : 0;
            crouch += (target - crouch) * Math.min(1, dt * (target > crouch ? 16 : 11));
            if (Math.abs(target - crouch) < 0.002f) crouch = target;
            // steps on the spot while the body turns standing
            float stepping = Mth.clamp((Math.abs(yawSpeed) - 40) / 160, 0, 1) * (1 - Mth.clamp(state.walkAnimationSpeed * 3, 0, 1));
            if (!player.onGround() || special) stepping = 0;
            turnStep += (stepping - turnStep) * Math.min(1, dt * 8);
            if (turnStep > 0.01f) turnPhase += dt * (5 + 5 * turnStep);
        }
        float sprint = self ? CharacterAnimator.sprint : 0;

        if (state.isPassenger) {
            // sitting: the thighs are already forward, the shins hang down
            kneeR = kneeL = 1.25f;
            elbowR = elbowL = 0.35f;
        } else if (state.isVisuallySwimming || state.swimAmount > 0) {
            kneeR = 0.35f + 0.3f * Mth.sin(time * 9);
            kneeL = 0.35f + 0.3f * Mth.sin(time * 9 + Mth.PI);
            elbowR = elbowL = 0.35f;
        } else if (state.isFallFlying) {
            kneeR = kneeL = 0.12f;
            elbowR = elbowL = 0.18f;
        } else if (!special) {
            // a real step instead of a sine: each leg is on the ground for 60% of the cycle, the thigh going back at
            // the pace of the body, then swings forward quickly in the other 40%; the knee gives a little as the
            // foot lands and folds deep while the leg swings through. u is 0 when that heel strikes the ground
            float stride = 0.5f * s + 0.3f * s * s + 0.22f * sprint * s;
            float uRight = gaitPhase(phase), uLeft = frac(uRight + 0.5f);
            model.rightLeg.xRot = thigh(uRight, stride);
            model.leftLeg.xRot = thigh(uLeft, stride);
            float kneeLift = 1.05f + 0.45f * sprint;
            kneeR = 0.04f + s * knee(uRight, kneeLift);
            kneeL = 0.04f + s * knee(uLeft, kneeLift);
            // the body is lowest just after a heel strikes and highest over the standing leg, twice a cycle; it
            // shifts its weight over the standing leg (Y points down, the right side is -X)
            gaitBob = (0.5f + 0.5f * Mth.cos(Mth.TWO_PI * (2 * uRight - 0.2f))) * s * (0.55f + 0.5f * sprint);
            gaitSide = -Mth.cos(Mth.TWO_PI * (uRight - 0.3f)) * 0.45f * s * (1 - 0.5f * sprint);
            // the feet go with it while walking; standing they stay planted and only the hips move
            legSide = gaitSide;

            // the arms swing less, and the elbow bends as the arm comes forward
            float armStride = 0.55f * s + 0.3f * sprint * s;
            swingArm(model.rightArm, state.rightArmPose, Mth.cos(phase + Mth.PI) * s / speedValue, Mth.cos(phase + Mth.PI) * armStride);
            swingArm(model.leftArm, state.leftArmPose, Mth.cos(phase) * s / speedValue, Mth.cos(phase) * armStride);
            // a runner carries the forearms up at about a right angle
            float run = sprint * s;
            elbowR = elbowFor(state.rightArmPose, 0.2f + s * (0.2f + 0.45f * Math.max(0, -Mth.cos(phase + Mth.PI))) + run * 0.95f);
            elbowL = elbowFor(state.leftArmPose, 0.2f + s * (0.2f + 0.45f * Math.max(0, -Mth.cos(phase))) + run * 0.95f);

            // the shoulders turn against the hips: the left shoulder comes forward with the right leg
            boolean swinging = state.swingAnimation > 0 && state.currentSwing != null;
            if (!swinging && !state.isCrouching) {
                float twist = -Mth.cos(phase) * (0.07f + 0.07f * sprint) * s;
                model.body.yRot += twist;
                model.rightArm.yRot += twist;
                model.leftArm.yRot += twist;
                model.rightArm.z += Mth.sin(twist) * 5;
                model.leftArm.z -= Mth.sin(twist) * 5;
            }

            // sprinting leans into the run from the hips
            if (run > 0.01f && !state.isCrouching) {
                float lean = 0.2f * run;
                model.body.xRot += lean;
                float back = Mth.sin(lean) * 12, up = (1 - Mth.cos(lean)) * 12;
                model.rightLeg.z += back;
                model.leftLeg.z += back;
                model.rightLeg.y -= up;
                model.leftLeg.y -= up;
                model.rightLeg.xRot -= lean;
                model.leftLeg.xRot -= lean;
            }

            // standing still the arms never stop quite dead
            float idle = 1 - s;
            if (canMoveArm(state.rightArmPose)) model.rightArm.xRot += 0.03f * Mth.sin(time * 0.83f + 1.1f) * idle;
            if (canMoveArm(state.leftArmPose)) model.leftArm.xRot += 0.03f * Mth.sin(time * 0.71f + 2.6f) * idle;

            // breathing at rest
            float breath = Mth.sin(time * 1.7f) * (1 - s);
            model.rightArm.zRot += 0.015f * breath;
            model.leftArm.zRot -= 0.015f * breath;
            elbowR += 0.03f * breath;
            elbowL += 0.03f * breath;

            // standing, the weight rests on one leg and wanders slowly to the other, the free knee loose
            float weight = (Mth.sin(time * 0.35f) * 0.7f + Mth.sin(time * 0.13f + 1.7f) * 0.3f) * idle;
            gaitSide -= 0.6f * weight;
            if (weight > 0) {
                kneeL += 0.2f * weight;
                model.leftLeg.xRot -= 0.06f * weight;
            } else {
                kneeR -= 0.2f * weight;
                model.rightLeg.xRot += 0.06f * weight;
            }

            // turning on the spot: small steps, one foot after the other
            if (self && turnStep > 0.01f) {
                float a = Math.max(0, Mth.sin(turnPhase)), b = Math.max(0, Mth.sin(turnPhase + Mth.PI));
                model.rightLeg.xRot -= 0.2f * turnStep * a;
                model.leftLeg.xRot -= 0.2f * turnStep * b;
                kneeR += 0.5f * turnStep * a;
                kneeL += 0.5f * turnStep * b;
            }

            // the vanilla crouch leans the body, the legs bend to carry it, eased in and out (see below)
            float c = self ? crouch : state.isCrouching ? 1 : 0;
            model.rightLeg.xRot -= 0.3f * c;
            model.leftLeg.xRot -= 0.3f * c;
            kneeR += 0.55f * c;
            kneeL += 0.55f * c;
        }

        // the vanilla crouch snaps in one frame: for you it eases in and out, the body sinking and leaning by the
        // eased amount instead of all at once (the renderer's two pixel drop included)
        if (self && !special) {
            float d = crouch - (state.isCrouching ? 1 : 0);
            if (d != 0) {
                model.body.xRot += 0.5f * d;
                model.rightArm.xRot += 0.4f * d;
                model.leftArm.xRot += 0.4f * d;
                model.rightLeg.z += 4 * d;
                model.leftLeg.z += 4 * d;
                model.head.y += 4.2f * d;
                model.body.y += 3.2f * d;
                model.rightArm.y += 3.2f * d;
                model.leftArm.y += 3.2f * d;
                float drop = 2 / 0.9375f * d;
                model.head.y += drop;
                model.body.y += drop;
                model.rightArm.y += drop;
                model.leftArm.y += drop;
                model.rightLeg.y += drop;
                model.leftLeg.y += drop;
            }
        }

        // a swing of the arm: the elbow cocks back and snaps straight, the other arm pulls back for balance
        if (!special && state.swingAnimation > 0 && state.currentSwing != null) {
            float sw = state.swingAnimation;
            boolean rightSwings = state.currentSwing.hand().asArm(state.mainArm) == net.minecraft.world.entity.HumanoidArm.RIGHT;
            float cock = 0.95f * Mth.sin(Mth.sqrt(sw) * Mth.PI) * (1 - sw * 0.5f);
            float pull = Mth.sin(sw * Mth.PI);
            if (rightSwings) {
                elbowR += cock;
                if (canMoveArm(state.leftArmPose)) model.leftArm.xRot += 0.35f * pull;
                elbowL += 0.3f * pull;
            } else {
                elbowL += cock;
                if (canMoveArm(state.rightArmPose)) model.rightArm.xRot += 0.35f * pull;
                elbowR += 0.3f * pull;
            }
        }

        // the loose arms
        if (!special && self) {
            if (canMoveArm(state.rightArmPose)) {
                model.rightArm.xRot += swayX;
                model.rightArm.zRot += swayZ;
            }
            if (canMoveArm(state.leftArmPose)) {
                model.leftArm.xRot += swayX;
                model.leftArm.zRot += swayZ;
            }
            elbowR += Math.abs(swayX) * 0.4f;
            elbowL += Math.abs(swayX) * 0.4f;
        }

        // jumping, falling and landing come from the movement of the local player
        float bob = 0;
        if (self && !special && !player.onClimbable()) {
            Vec3 motion = player.getDeltaMovement();
            float vy = (float) motion.y;
            boolean onGround = player.onGround();
            if (onGround && !wasOnGround && lastVy < -0.25f) {
                landVelocity = 0;
                land = Math.min(1, (-lastVy - 0.2f) * 1.3f);
            }
            wasOnGround = onGround;
            lastVy = vy;
            air += ((onGround ? 0 : 1) - air) * Math.min(1, dt * 12);
            fallTime = !onGround && vy < -0.1f ? fallTime + dt : 0;

            // the landing springs back up
            landVelocity += (-land * 70 - landVelocity * 11) * dt;
            land = Math.max(0, land + landVelocity * dt);

            if (air > 0.01f) {
                float rising = Mth.clamp(vy / 0.3f, 0, 1);
                float falling = Mth.clamp(-vy / 0.7f, 0, 1);
                float apex = Mth.clamp(1 - Math.abs(vy) / 0.25f, 0, 1) * (1 - rising);
                float a = air;
                // up: one knee pulls up hard, the other trails; the top: both knees folded; down: the legs reach for
                // the ground and the arms spread
                model.rightLeg.xRot = Mth.lerp(a, model.rightLeg.xRot, -0.85f * rising - 0.4f * apex - 0.15f * falling);
                model.leftLeg.xRot = Mth.lerp(a, model.leftLeg.xRot, 0.25f * rising - 0.1f * apex + 0.1f * falling);
                kneeR = Mth.lerp(a, kneeR, 1.55f * rising + 0.75f * apex + 0.35f * falling + 0.15f);
                kneeL = Mth.lerp(a, kneeL, 0.8f * rising + 0.6f * apex + 0.3f * falling + 0.1f);
                if (canMoveArm(state.rightArmPose)) {
                    model.rightArm.xRot = Mth.lerp(a, model.rightArm.xRot, -0.35f * rising - 0.25f * falling);
                    model.rightArm.zRot += a * (0.12f + 0.75f * falling);
                }
                if (canMoveArm(state.leftArmPose)) {
                    model.leftArm.xRot = Mth.lerp(a, model.leftArm.xRot, -0.2f * rising - 0.25f * falling);
                    model.leftArm.zRot -= a * (0.12f + 0.75f * falling);
                }
                elbowR = Mth.lerp(a, elbowR, elbowFor(state.rightArmPose, 0.45f));
                elbowL = Mth.lerp(a, elbowL, elbowFor(state.leftArmPose, 0.45f));
                // a long fall flails
                float flail = Mth.clamp((fallTime - 0.6f) * 1.5f, 0, 1) * a;
                if (flail > 0) {
                    float t = time * 11;
                    if (canMoveArm(state.rightArmPose)) model.rightArm.xRot += Mth.sin(t) * 0.45f * flail;
                    if (canMoveArm(state.leftArmPose)) model.leftArm.xRot += Mth.sin(t + 2) * 0.45f * flail;
                    model.rightLeg.xRot += Mth.sin(t + 1) * 0.3f * flail;
                    model.leftLeg.xRot += Mth.sin(t + 3) * 0.3f * flail;
                }
            }

            if (land > 0.001f) {
                // sink into the knees, the hips fold, the arms come forward for balance
                model.rightLeg.xRot -= 0.55f * land;
                model.leftLeg.xRot -= 0.55f * land;
                kneeR += 1.1f * land;
                kneeL += 1.1f * land;
                if (canMoveArm(state.rightArmPose)) model.rightArm.xRot -= 0.35f * land;
                if (canMoveArm(state.leftArmPose)) model.leftArm.xRot -= 0.35f * land;
                elbowR += 0.3f * land;
                elbowL += 0.3f * land;
                bob += 1.7f * land;
            }
        }

        // the body rises and sinks with the steps and shifts its weight from leg to leg
        if (!special) bob += gaitBob;
        if (bob != 0) {
            model.head.y += bob;
            model.body.y += bob;
            model.rightArm.y += bob;
            model.leftArm.y += bob;
            model.rightLeg.y += bob;
            model.leftLeg.y += bob;
        }
        if (!special && gaitSide != 0) {
            model.head.x += gaitSide;
            model.body.x += gaitSide;
            model.rightArm.x += gaitSide;
            model.leftArm.x += gaitSide;
            model.rightLeg.x += legSide;
            model.leftLeg.x += legSide;
        }

        // standing still for a while the character starts to play: waves, sways, folds its hands
        Motion motion = motion(state.id);
        boolean still = !special && state.walkAnimationSpeed < 0.05f && !state.isCrouching && state.swingAnimation <= 0
            && (!self || player.onGround()) && (canMoveArm(state.rightArmPose) || canMoveArm(state.leftArmPose));
        motion.step();
        motion.idle = still ? motion.idle + motion.dt : 0;
        float wantIdle = motion.idle > IDLE_AFTER ? 1 : 0;
        motion.blend += (wantIdle - motion.blend) * Math.min(1, motion.dt * (wantIdle > motion.blend ? 2.2f : 9));
        if (motion.blend > 0.001f) {
            float[] bends = idle(model, state, motion, elbowR, elbowL, kneeR, kneeL);
            elbowR = bends[0];
            elbowL = bends[1];
            kneeR = bends[2];
            kneeL = bends[3];
        } else {
            motion.clip = -1;
        }

        // the arms never jump: every frame they glide the last bit to where the pose wants them, so a swing, a new
        // held item or the vanilla pose snapping does not show as a jerk
        if (!special) {
            float[] arms = { model.rightArm.xRot, model.rightArm.yRot, model.rightArm.zRot, model.leftArm.xRot, model.leftArm.yRot, model.leftArm.zRot, elbowR, elbowL };
            motion.smooth(arms);
            model.rightArm.xRot = arms[0];
            model.rightArm.yRot = arms[1];
            model.rightArm.zRot = arms[2];
            model.leftArm.xRot = arms[3];
            model.leftArm.yRot = arms[4];
            model.leftArm.zRot = arms[5];
            elbowR = arms[6];
            elbowL = arms[7];
        } else {
            motion.reset();
        }

        elbowRight = Mth.clamp(elbowR, 0, 2.3f);
        elbowLeft = Mth.clamp(elbowL, 0, 2.3f);
        kneeRight = Mth.clamp(kneeR, 0, 2.4f);
        kneeLeft = Mth.clamp(kneeL, 0, 2.4f);

        // the hands lie on a skirt or a coat instead of sinking into it
        CharacterPack pack = CharacterRender.active(state);
        if (pack != null && !special) {
            ArmCollision.apply(model, pack, canMoveArm(state.rightArmPose), canMoveArm(state.leftArmPose), motion.lift, motion.dt);
        }
    }

    /**
     * Springs for the hanging arms, driven by how fast the body turns and how hard the player speeds up or slows
     * down. Also eases the sprint.
     */
    private static void inertia(LocalPlayer player, float dt, boolean special) {
        if (player == null || dt <= 0) return;
        float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float yaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
        if (Float.isNaN(lastYaw)) lastYaw = yaw;
        float turn = Mth.wrapDegrees(yaw - lastYaw) / dt;
        lastYaw = yaw;
        yawSpeed += (Mth.clamp(turn, -1500, 1500) - yawSpeed) * Math.min(1, dt * 12);

        Vec3 m = player.getDeltaMovement();
        float r = yaw * Mth.DEG_TO_RAD;
        float ahead = (float) (-m.x * Mth.sin(r) + m.z * Mth.cos(r));
        forward += (ahead - forward) * Math.min(1, dt * 8);
        forwardAccel += ((forward - lastForward) / dt - forwardAccel) * Math.min(1, dt * 10);
        lastForward = forward;

        sprint += ((player.isSprinting() && !special ? 1 : 0) - sprint) * Math.min(1, dt * 6);

        float targetZ = special ? 0 : Mth.clamp(-yawSpeed * 0.0011f, -0.32f, 0.32f);
        float targetX = special ? 0 : Mth.clamp(forwardAccel * 0.3f, -0.35f, 0.35f);
        // a soft spring that overshoots a little, stepped finely so it stays stable at any frame rate
        float w = 9, zeta = 0.38f;
        int steps = Math.max(1, (int) Math.ceil(dt / (1 / 240f)));
        float h = dt / steps;
        for (int i = 0; i < steps; i++) {
            swayXv += (w * w * (targetX - swayX) - 2 * zeta * w * swayXv) * h;
            swayX += swayXv * h;
            swayZv += (w * w * (targetZ - swayZ) - 2 * zeta * w * swayZv) * h;
            swayZ += swayZv * h;
        }
    }

    /** Swaps the vanilla walk swing of an arm for ours, where the pose of the arm keeps the swing at all. */
    private static void swingArm(net.minecraft.client.model.geom.ModelPart arm, HumanoidModel.ArmPose pose, float vanilla, float ours) {
        if (pose == HumanoidModel.ArmPose.EMPTY) arm.xRot += ours - vanilla;
        else if (pose == HumanoidModel.ArmPose.ITEM || pose == HumanoidModel.ArmPose.BLOCK) arm.xRot += (ours - vanilla) * 0.5f;
    }

    private static boolean canMoveArm(HumanoidModel.ArmPose pose) {
        return pose == HumanoidModel.ArmPose.EMPTY || pose == HumanoidModel.ArmPose.ITEM;
    }

    /** Aiming poses (bow, crossbow, trident, spyglass, horn, spear) keep the arm straight. */
    private static float elbowFor(HumanoidModel.ArmPose pose, float relaxed) {
        if (pose == HumanoidModel.ArmPose.EMPTY) return relaxed;
        if (pose == HumanoidModel.ArmPose.ITEM) return relaxed * 0.8f;
        if (pose == HumanoidModel.ArmPose.BLOCK) return 0.6f;
        return 0.05f;
    }

    /** Where the right leg is in its step, 0 to 1, 0 when its heel strikes: the vanilla walk has it furthest ahead at pi. */
    private static float gaitPhase(float phase) {
        return frac((phase - Mth.PI) / Mth.TWO_PI);
    }

    private static float frac(float v) {
        return v - Mth.floor(v);
    }

    /**
     * The thigh through a step (negative is forward): from the front it goes back steadily while the foot is on the
     * ground (60%), then swings forward on an ease (40%).
     */
    private static float thigh(float u, float stride) {
        float front = -stride, back = stride * 0.8f;
        if (u < 0.6f) return front + (back - front) * (u / 0.6f);
        float x = (u - 0.6f) / 0.4f;
        return back + (front - back) * (1 - Mth.cos(Mth.PI * x)) * 0.5f;
    }

    /** The knee through a step: a small give as the foot lands, then a deep fold while the leg swings through. */
    private static float knee(float u, float swing) {
        float k = 0.06f;
        if (u < 0.3f) k += 0.2f * Mth.sin(Mth.PI * u / 0.3f);
        if (u > 0.5f) k += swing * pow(Mth.sin(Mth.PI * (u - 0.5f) / 0.5f), 1.2f);
        return k;
    }

    private static float pow(float v, float e) {
        return (float) Math.pow(v, e);
    }

    /** Seconds standing still before the character starts its idle play. */
    private static final float IDLE_AFTER = 4;
    /** How quickly the arms glide to their pose, per second: high enough for a swing to stay crisp. */
    private static final float ARM_FOLLOW = 20;

    /** What one character remembers between frames: how long it stood still and where its arms were. */
    private static final class Motion {
        long last;
        long seen;
        float dt;
        float idle;
        float blend;
        /** the idle clip playing, -1 for none yet, and how far into it */
        int clip = -1;
        float clipTime;
        final float[] arms = new float[8];
        /** how far each arm is lifted out of the clothes, right and left, eased */
        final float[] lift = new float[2];
        boolean ready;

        void step() {
            long now = System.nanoTime();
            dt = last == 0 ? 0 : Math.min((now - last) / 1.0e9f, 0.1f);
            last = now;
            seen = now;
        }

        /** Eases the arms after their target; drawn twice in a frame (a shadow, the inventory) it just keeps them. */
        void smooth(float[] target) {
            if (!ready) {
                System.arraycopy(target, 0, arms, 0, arms.length);
                ready = true;
                return;
            }
            float k = 1 - (float) Math.exp(-ARM_FOLLOW * dt);
            for (int i = 0; i < arms.length; i++) {
                // the shortest way round, a pose can come back with a turn of 2 pi added
                float d = Mth.wrapDegrees((target[i] - arms[i]) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
                arms[i] += d * k;
                target[i] = arms[i];
            }
        }

        void reset() {
            ready = false;
            idle = 0;
            blend = 0;
        }
    }

    private static final java.util.Map<Integer, Motion> MOTIONS = new java.util.HashMap<>();

    private static Motion motion(int id) {
        Motion motion = MOTIONS.computeIfAbsent(id, k -> new Motion());
        // forget the characters not drawn for a while
        if (MOTIONS.size() > 32) {
            long old = System.nanoTime() - 10_000_000_000L;
            MOTIONS.values().removeIf(m -> m != motion && m.seen < old);
        }
        return motion;
    }

    private static float smoothstep(float a, float b, float x) {
        float t = Mth.clamp((x - a) / (b - a), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** 1 between {@code a} and {@code b}, easing in and out over {@code fade} seconds at both ends. */
    private static float window(float x, float a, float b, float fade) {
        return smoothstep(a, a + fade, x) * (1 - smoothstep(b - fade, b, x));
    }

    // the idle clips and how long each plays, seconds; a short pause of plain standing follows each
    private static final int WAVE = 0, SWAY = 1, HOLD = 2, STRETCH = 3, LOOK = 4, SHIFT = 5;
    private static final float[] CLIP_LENGTH = { 2.7f, 2.6f, 2.6f, 2.9f, 2.8f, 3.0f };
    private static final float CLIP_PAUSE = 0.6f;

    /** A clip at random, never the one that just played. */
    private static int pick(int last) {
        int next;
        do next = java.util.concurrent.ThreadLocalRandom.current().nextInt(CLIP_LENGTH.length);
        while (next == last);
        return next;
    }

    /**
     * The idle play: clips one after another in random order with a short pause of plain standing between them,
     * each easing in and out. It waves hello over the head, sways from side to side, folds the hands in front and
     * rocks on its toes, stretches up high, looks around to both sides, or steps from foot to foot with the hands
     * behind its back. Blended over the standing pose by the blend of the motion.
     *
     * @return the elbow and knee bends: right elbow, left elbow, right knee, left knee
     */
    private static float[] idle(HumanoidModel<?> model, AvatarRenderState state, Motion motion, float elbowR, float elbowL, float kneeR, float kneeL) {
        if (motion.clip < 0) {
            motion.clip = pick(-1);
            motion.clipTime = 0;
        }
        motion.clipTime += motion.dt;
        if (motion.clipTime > CLIP_LENGTH[motion.clip] + CLIP_PAUSE) {
            motion.clip = pick(motion.clip);
            motion.clipTime = 0;
        }
        float t = motion.clipTime;
        float length = CLIP_LENGTH[motion.clip];
        float w = window(t, 0, length, 0.5f) * motion.blend;
        if (w <= 0.001f) return new float[] { elbowR, elbowL, kneeR, kneeL };
        boolean right = canMoveArm(state.rightArmPose);
        boolean left = canMoveArm(state.leftArmPose);

        switch (motion.clip) {
            case WAVE -> {
                // the arm up beside the head, the hand flicking from the elbow, the head leaning to it
                float flick = Mth.sin(t * 9.5f);
                if (right) {
                    model.rightArm.xRot = Mth.lerp(w, model.rightArm.xRot, -2.55f);
                    model.rightArm.yRot = Mth.lerp(w, model.rightArm.yRot, 0.1f);
                    model.rightArm.zRot = Mth.lerp(w, model.rightArm.zRot, 0.32f + 0.22f * flick);
                    elbowR = Mth.lerp(w, elbowR, 0.75f + 0.3f * Mth.sin(t * 9.5f + 0.6f));
                }
                if (left) elbowL = Mth.lerp(w, elbowL, 0.3f);
                model.head.zRot += 0.13f * w;
                model.body.zRot -= 0.035f * w;
            }
            case SWAY -> {
                // hips and head rock side to side out of step, the arms out a little and loose
                float rock = Mth.sin(t * 3.3f);
                float shift = 0.7f * rock * w;
                model.body.zRot += 0.07f * rock * w;
                model.head.zRot += 0.15f * Mth.sin(t * 3.3f + 0.35f) * w;
                shiftUpper(model, shift, 0);
                if (right) {
                    model.rightArm.xRot = Mth.lerp(w, model.rightArm.xRot, -0.25f + 0.08f * rock);
                    model.rightArm.zRot = Mth.lerp(w, model.rightArm.zRot, 0.3f + 0.12f * rock);
                    elbowR = Mth.lerp(w, elbowR, 0.85f);
                }
                if (left) {
                    model.leftArm.xRot = Mth.lerp(w, model.leftArm.xRot, -0.25f - 0.08f * rock);
                    model.leftArm.zRot = Mth.lerp(w, model.leftArm.zRot, -0.3f + 0.12f * rock);
                    elbowL = Mth.lerp(w, elbowL, 0.85f);
                }
            }
            case HOLD -> {
                // the hands folded in front, looking down a little, rocking forward onto the toes and back
                float rockForward = Mth.sin(t * 2.2f);
                if (right) {
                    model.rightArm.xRot = Mth.lerp(w, model.rightArm.xRot, -0.5f);
                    model.rightArm.yRot = Mth.lerp(w, model.rightArm.yRot, -0.42f);
                    model.rightArm.zRot = Mth.lerp(w, model.rightArm.zRot, 0.05f);
                    elbowR = Mth.lerp(w, elbowR, 1.2f);
                }
                if (left) {
                    model.leftArm.xRot = Mth.lerp(w, model.leftArm.xRot, -0.5f);
                    model.leftArm.yRot = Mth.lerp(w, model.leftArm.yRot, 0.42f);
                    model.leftArm.zRot = Mth.lerp(w, model.leftArm.zRot, -0.05f);
                    elbowL = Mth.lerp(w, elbowL, 1.2f);
                }
                model.head.xRot += 0.1f * w;
                model.body.xRot += 0.03f * rockForward * w;
                shiftUpper(model, 0, -0.35f * Math.max(0, rockForward) * w);
            }
            case STRETCH -> {
                // both arms reach up high, the body leans back and bends a little to one side, up on the toes,
                // the head looking up; the reach peaks in the middle and settles
                float reach = Mth.sin(Mth.PI * Mth.clamp(t / length, 0, 1));
                float side = Mth.sin(t * 2.4f) * reach;
                if (right) {
                    model.rightArm.xRot = Mth.lerp(w, model.rightArm.xRot, -2.95f * (0.55f + 0.45f * reach));
                    model.rightArm.zRot = Mth.lerp(w, model.rightArm.zRot, -0.18f * reach);
                    elbowR = Mth.lerp(w, elbowR, 0.15f + 0.4f * (1 - reach));
                }
                if (left) {
                    model.leftArm.xRot = Mth.lerp(w, model.leftArm.xRot, -2.95f * (0.55f + 0.45f * reach));
                    model.leftArm.zRot = Mth.lerp(w, model.leftArm.zRot, 0.18f * reach);
                    elbowL = Mth.lerp(w, elbowL, 0.15f + 0.4f * (1 - reach));
                }
                model.body.xRot -= 0.09f * reach * w;
                model.body.zRot += 0.08f * side * w;
                model.head.xRot -= 0.3f * reach * w;
                shiftUpper(model, 0, -0.7f * reach * w);
            }
            case LOOK -> {
                // the head turns to one side, holds, sweeps to the other and comes back; the body follows a little
                float u = Mth.clamp(t / length, 0, 1);
                float turn = smoothstep(0, 0.25f, u) - 2 * smoothstep(0.35f, 0.65f, u) + smoothstep(0.75f, 1, u);
                model.head.yRot += 0.75f * turn * w;
                model.head.xRot -= 0.06f * Math.abs(turn) * w;
                model.body.yRot += 0.12f * turn * w;
                if (right) model.rightArm.yRot += 0.12f * turn * w;
                if (left) model.leftArm.yRot += 0.12f * turn * w;
            }
            case SHIFT -> {
                // stepping from foot to foot on the spot, the hands behind the back
                float beat = t * 4.4f;
                float lr = Math.max(0, Mth.sin(beat));
                float ll = Math.max(0, Mth.sin(beat + Mth.PI));
                model.rightLeg.xRot -= 0.16f * lr * w;
                model.leftLeg.xRot -= 0.16f * ll * w;
                kneeR += 0.5f * lr * w;
                kneeL += 0.5f * ll * w;
                // the weight goes onto the standing foot
                shiftUpper(model, 0.45f * Mth.sin(beat) * w, -0.25f * Math.abs(Mth.sin(beat)) * w);
                model.head.zRot += 0.06f * Mth.sin(beat) * w;
                if (right) {
                    model.rightArm.xRot = Mth.lerp(w, model.rightArm.xRot, 0.45f);
                    model.rightArm.yRot = Mth.lerp(w, model.rightArm.yRot, 0.35f);
                    elbowR = Mth.lerp(w, elbowR, 0.9f);
                }
                if (left) {
                    model.leftArm.xRot = Mth.lerp(w, model.leftArm.xRot, 0.45f);
                    model.leftArm.yRot = Mth.lerp(w, model.leftArm.yRot, -0.35f);
                    elbowL = Mth.lerp(w, elbowL, 0.9f);
                }
            }
            default -> {
            }
        }
        return new float[] { elbowR, elbowL, kneeR, kneeL };
    }

    /** Moves the head, the body and the arms together, sideways and up or down; the legs stay planted. */
    private static void shiftUpper(HumanoidModel<?> model, float x, float y) {
        model.head.x += x;
        model.body.x += x;
        model.rightArm.x += x;
        model.leftArm.x += x;
        model.head.y += y;
        model.body.y += y;
        model.rightArm.y += y;
        model.leftArm.y += y;
    }

    /** No bends, for anything that is not the posed local player (first person arm, other states). */
    public static void reset() {
        elbowRight = elbowLeft = kneeRight = kneeLeft = 0;
    }
}
