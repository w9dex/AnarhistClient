package dev.features.characters.cosmetic;

import dev.gfx.world.PlayerPreview;
import dev.ui.kit.Animation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

import java.util.HashMap;
import java.util.Map;

public final class Mounts {
    private static final float IN = 0.28f;
    private static final float OUT = 0.22f;
    private static final float LINGER = 0.45f;
    private static final float WHEEL_TURN = 0.75f;

    private static final float LEG_PITCH = -0.62f;
    private static final float LEG_YAW = 0.16f;
    private static final float LEG_ROLL = 0.17f;
    private static final float ARM_PITCH = -1.15f;

    private static final class Ride {
        float shown;
        float sinceMoving = 10;
        long last;
        float wheel;
    }

    private static final Map<Integer, Ride> RIDES = new HashMap<>();
    private static final Map<String, float[]> WHEELS = new HashMap<>();

    private Mounts() {
    }

    private static boolean wears(AvatarRenderState state) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || Cosmetics.wornMount() == null) return false;
        if (PlayerPreview.isPreview(state)) return true;
        return state.id == mc.player.getId() || dev.features.combat.FriendsModule.visualsFor(state.id);
    }

    private static boolean moving(AvatarRenderState state) {
        return state.walkAnimationSpeed > 0.15f && !state.isCrouching && !state.isFallFlying && !state.isVisuallySwimming
            && !state.isPassenger && state.swimAmount <= 0 && !state.isInvisible && !state.isSpectator;
    }

    public static float shown(AvatarRenderState state) {
        if (PlayerPreview.isPreview(state)) return wears(state) ? 1 : 0;
        Ride ride = RIDES.get(state.id);
        return ride == null ? 0 : ride.shown;
    }

    public static Map<String, float[]> wheels(AvatarRenderState state) {
        float angle;
        if (PlayerPreview.isPreview(state)) {
            angle = -(System.nanoTime() % 60_000_000_000L) / 1.0e9f * 3;
        } else {
            Ride ride = RIDES.get(state.id);
            angle = ride == null ? 0 : ride.wheel;
        }
        float[] turn = { angle, 0, 0 };
        WHEELS.put("wheel_front", turn);
        WHEELS.put("wheel_back", turn);
        return WHEELS;
    }

    public static void pose(PlayerModel model, AvatarRenderState state) {
        float shown;
        if (PlayerPreview.isPreview(state)) {
            if (!wears(state)) return;
            shown = 1;
        } else {
            shown = update(state);
        }
        if (shown <= 0) return;
        float t = Animation.clamp01(shown);
        seat(model.rightLeg, LEG_PITCH, LEG_YAW, LEG_ROLL, t);
        seat(model.leftLeg, LEG_PITCH, -LEG_YAW, -LEG_ROLL, t);
        seat(model.rightArm, ARM_PITCH, 0, 0, t);
        seat(model.leftArm, ARM_PITCH, 0, 0, t);
    }

    private static void seat(ModelPart part, float pitch, float yaw, float roll, float t) {
        part.xRot = Animation.lerp(part.xRot, pitch, t);
        part.yRot = Animation.lerp(part.yRot, yaw, t);
        part.zRot = Animation.lerp(part.zRot, roll, t);
    }

    private static float update(AvatarRenderState state) {
        boolean wears = wears(state);
        Ride ride = RIDES.get(state.id);
        if (ride == null) {
            if (!wears) return 0;
            ride = new Ride();
            RIDES.put(state.id, ride);
            if (RIDES.size() > 64) RIDES.entrySet().removeIf(e -> System.nanoTime() - e.getValue().last > 10_000_000_000L);
        }
        long now = System.nanoTime();
        float delta = ride.last == 0 ? 0 : Math.min((now - ride.last) / 1.0e9f, 0.1f);
        ride.last = now;

        boolean moving = wears && moving(state);
        ride.sinceMoving = moving ? 0 : ride.sinceMoving + delta;
        boolean wanted = wears && ride.sinceMoving < LINGER && !state.isCrouching && !state.isVisuallySwimming && !state.isFallFlying;
        ride.shown = wanted ? Math.min(1, ride.shown + delta / IN) : Math.max(0, ride.shown - delta / OUT);
        ride.wheel = -state.walkAnimationPos * WHEEL_TURN;
        return ride.shown;
    }

    public static float scale(float shown) {
        return shown >= 1 ? 1 : Animation.easeOutBack(Animation.clamp01(shown));
    }
}
