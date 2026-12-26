package dev.game.rotation;

import dev.boot.Ruhtles;
import dev.core.event.entity.player.PlayerTickEvent;
import dev.core.event.entity.player.SendMovementPacketsEvent;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;

public final class RotationProcess {

    private static final RotationProcess INSTANCE = new RotationProcess();
    private static final int MAX_RESET_TICKS = 30;
    private static final float MAX_HEAD_BODY_DIFF = 50.0f;

    public enum State { IDLE, AIM, RESET }

    private State state = State.IDLE;
    private LocalPlayer owner;
    private RotationRequest request;
    private int priority = Integer.MIN_VALUE;
    private boolean silent;
    private MoveFix moveFix = MoveFix.OFF;
    private int ticksWithoutAim;

    private float serverYaw, serverPitch;
    private float prevServerYaw, prevServerPitch;
    private float bodyYaw, prevBodyYaw;
    private float velocityYaw, velocityPitch;

    private Rotation aimStart = Rotation.ZERO;
    private int aimTicks;

    private Rotation resetStart = Rotation.ZERO;
    private int resetTicks;
    private float resetStartDistance;
    private float jitterOffsetYaw, jitterOffsetPitch;

    private float savedCameraYaw, savedCameraPitch;
    private boolean rotationSwapped;

    private RotationProcess() {}

    public static RotationProcess get() {
        return INSTANCE;
    }

    public void init() {
        Ruhtles.EVENT_BUS.subscribe(this);
    }

    public boolean submit(RotationRequest req) {
        if (state == State.AIM && this.priority > req.priority) return false;

        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return false;

        boolean fresh = state != State.AIM;
        if (state == State.IDLE || owner != player) seed(player);
        if (fresh) {
            aimStart = new Rotation(serverYaw, serverPitch);
            aimTicks = 0;
        }

        this.request = req;
        this.priority = req.priority;
        this.silent = req.silent;
        this.moveFix = req.moveFix;
        this.ticksWithoutAim = 0;
        this.state = State.AIM;
        return true;
    }

    public void stopRotation() {
        if (state == State.AIM) {
            beginReset();
        } else if (state == State.RESET) {
            finishRotation();
        }
    }

    public void stopRotation(int priority) {
        if (state == State.AIM && this.priority == priority) beginReset();
    }

    public void forceStop() {
        if (state != State.IDLE) finishRotation();
    }

    public boolean isRotating() {
        return state != State.IDLE;
    }

    public boolean isSilent() {
        return silent && state != State.IDLE;
    }

    public boolean isMovementCorrected() {
        return moveFix != MoveFix.OFF && isSilent();
    }

    public MoveFix getMoveFix() {
        return isSilent() ? moveFix : MoveFix.OFF;
    }

    public State getState() {
        return state;
    }

    public Rotation getServerRotation() {
        return new Rotation(serverYaw, serverPitch);
    }

    public float getInterpolatedYaw(float partialTicks) {
        if (!isSilent()) {
            LocalPlayer player = Minecraft.getInstance().player;
            return player != null ? player.getViewYRot(partialTicks) : 0;
        }
        return Mth.rotLerp(partialTicks, prevServerYaw, serverYaw);
    }

    public float getInterpolatedPitch(float partialTicks) {
        if (!isSilent()) {
            LocalPlayer player = Minecraft.getInstance().player;
            return player != null ? player.getViewXRot(partialTicks) : 0;
        }
        return Mth.lerp(partialTicks, prevServerPitch, serverPitch);
    }

    public float getInterpolatedBodyYaw(float partialTicks) {
        if (!isSilent()) {
            LocalPlayer player = Minecraft.getInstance().player;
            return player != null ? Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot) : 0;
        }
        return Mth.rotLerp(partialTicks, prevBodyYaw, bodyYaw);
    }

    public float getMovementYaw(float original) {
        return isMovementCorrected() ? serverYaw : original;
    }

    private double moveCarry;

    public Input correctInput(LocalPlayer player, Input keys) {
        MoveFix fix = getMoveFix();
        if (fix != MoveFix.FREE && fix != MoveFix.TARGETED || player != owner) return keys;

        float forward = impulse(keys.forward(), keys.backward());
        float strafe = impulse(keys.left(), keys.right());
        if (forward == 0 && strafe == 0) {
            moveCarry = 0;
            return keys;
        }

        float reference = fix == MoveFix.TARGETED && request != null && Float.isFinite(request.moveYaw) ? request.moveYaw : player.getYRot();
        double camera = Math.toRadians(reference);
        double wantX = strafe * Math.cos(camera) - forward * Math.sin(camera);
        double wantZ = forward * Math.cos(camera) + strafe * Math.sin(camera);

        double server = Math.toRadians(serverYaw);
        double sin = Math.sin(server);
        double cos = Math.cos(server);

        double want = Math.atan2(wantZ, wantX) + moveCarry;
        double aimX = Math.cos(want), aimZ = Math.sin(want);
        int bestForward = 0, bestStrafe = 0;
        double bestDot = Double.NEGATIVE_INFINITY, bestAngle = 0;
        for (int f = -1; f <= 1; f++) {
            for (int s = -1; s <= 1; s++) {
                if (f == 0 && s == 0) continue;
                double x = s * cos - f * sin, z = f * cos + s * sin;
                double length = Math.sqrt(x * x + z * z);
                double dot = (x * aimX + z * aimZ) / length;
                if (dot > bestDot) {
                    bestDot = dot;
                    bestForward = f;
                    bestStrafe = s;
                    bestAngle = Math.atan2(z, x);
                }
            }
        }
        double miss = Math.atan2(Math.sin(want - bestAngle), Math.cos(want - bestAngle));
        moveCarry = Math.max(-Math.PI / 4, Math.min(Math.PI / 4, miss)) * 0.9;

        return new Input(bestForward > 0, bestForward < 0, bestStrafe > 0, bestStrafe < 0, keys.jump(), keys.shift(), keys.sprint());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onTick(TickEvent.Pre event) {
        if (state == State.IDLE) return;

        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player != owner) {
            forceStop();
            return;
        }

        if (state == State.AIM && ++ticksWithoutAim > request.timeout) beginReset();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onPlayerTick(PlayerTickEvent event) {
        if (state == State.IDLE) return;

        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player != owner) return;

        if (!silent) {
            serverYaw = player.getYRot();
            serverPitch = player.getXRot();
        }

        prevServerYaw = serverYaw;
        prevServerPitch = serverPitch;
        prevBodyYaw = bodyYaw;

        if (state == State.AIM) {
            updateAim(player);
        } else {
            updateReset(player);
        }

        if (state != State.IDLE && (!Float.isFinite(serverYaw) || !Float.isFinite(serverPitch) || !Float.isFinite(bodyYaw))) {
            serverYaw = player.getYRot();
            serverPitch = player.getXRot();
            bodyYaw = player.yBodyRot;
            finishRotation();
            return;
        }

        if (state != State.IDLE && !silent) {
            player.setYRot(serverYaw);
            player.setXRot(serverPitch);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onSendMovementPre(SendMovementPacketsEvent.Pre event) {
        if (!isSilent() || rotationSwapped) return;

        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player != owner) return;

        updateBodyYaw(player);

        savedCameraYaw = player.getYRot();
        savedCameraPitch = player.getXRot();
        player.setYRot(serverYaw);
        player.setXRot(serverPitch);
        rotationSwapped = true;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onSendMovementPost(SendMovementPacketsEvent.Post event) {
        if (!rotationSwapped) return;

        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            player.setYRot(savedCameraYaw);
            player.setXRot(savedCameraPitch);
        }
        rotationSwapped = false;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        forceStop();
    }

    private void seed(LocalPlayer player) {
        owner = player;
        serverYaw = prevServerYaw = player.getYRot();
        serverPitch = prevServerPitch = player.getXRot();
        bodyYaw = prevBodyYaw = player.yBodyRot;
        velocityYaw = velocityPitch = 0;
        aimStart = new Rotation(serverYaw, serverPitch);
        aimTicks = 0;
    }

    private void beginReset() {
        state = State.RESET;
        resetTicks = 0;
    }

    private void updateAim(LocalPlayer player) {
        Rotation current = new Rotation(serverYaw, serverPitch);
        RotationContext ctx = new RotationContext(player, current, new Rotation(prevServerYaw, prevServerPitch),
                aimStart, request.target, request.yawSpeed, request.pitchSpeed, aimTicks, false, new Rotation(velocityYaw, velocityPitch));

        Rotation next = request.driver.next(ctx);
        if (request.gcd) next = next.applyGcd(current);
        next = withoutFullTurn(current, next);
        velocityYaw = next.yaw() - serverYaw;
        velocityPitch = next.pitch() - serverPitch;
        serverYaw = next.yaw();
        serverPitch = next.pitch();
        aimTicks++;

    }

    private void updateReset(LocalPlayer player) {
        if (!silent) {
            finishRotation();
            return;
        }
        Rotation camera = Rotation.fromPlayer(player);
        Rotation current = new Rotation(serverYaw, serverPitch);
        float distance = current.distanceTo(camera);

        if (resetTicks == 0) {
            if (velocityYaw * current.deltaYaw(camera) < 0) velocityYaw = 0;
            if (velocityPitch * current.deltaPitch(camera) < 0) velocityPitch = 0;
            resetStart = current;
            resetStartDistance = Math.max(distance, 1.0e-3f);
            float[] sample = request.jitter.sample();
            jitterOffsetYaw = sample[0];
            jitterOffsetPitch = sample[1];
        }

        float fade = Math.min(1.0f, distance / resetStartDistance);
        Rotation target = new Rotation(
                camera.yaw() + jitterOffsetYaw * fade,
                Mth.clamp(camera.pitch() + jitterOffsetPitch * fade, -90f, 90f));

        RotationDriver driver = request.returnDriver != null ? request.returnDriver : RotationDriver.dynamicReturn(request.returnSpeed);
        RotationContext ctx = new RotationContext(player, current, new Rotation(prevServerYaw, prevServerPitch),
                resetStart, target, request.yawSpeed, request.pitchSpeed, resetTicks, true, new Rotation(velocityYaw, velocityPitch));

        Rotation next = driver.next(ctx);
        if (request.gcd) next = next.applyGcd(current);
        next = withoutFullTurn(current, next);
        velocityYaw = next.yaw() - serverYaw;
        velocityPitch = next.pitch() - serverPitch;
        serverYaw = next.yaw();
        serverPitch = next.pitch();
        resetTicks++;

        boolean ownFinish = !Float.isNaN(request.returnDone);
        float done = ownFinish ? request.returnDone : (float) Rotation.gcdFactor() * 2;
        if (new Rotation(serverYaw, serverPitch).distanceTo(camera) < done || !ownFinish && resetTicks > MAX_RESET_TICKS) {
            finishRotation();
        }
    }

    private static Rotation withoutFullTurn(Rotation current, Rotation next) {
        float yaw = Math.abs(next.yaw() - current.yaw()) > 180 ? current.yaw() + current.deltaYaw(next) : next.yaw();
        return new Rotation(yaw, Mth.clamp(next.pitch(), -90f, 90f));
    }

    private void updateBodyYaw(LocalPlayer player) {
        double dx = player.getX() - player.xo;
        double dz = player.getZ() - player.zo;
        float target = bodyYaw;

        if (dx * dx + dz * dz > 0.0025) {
            float walk = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0f;
            float diff = Math.abs(Mth.wrapDegrees(serverYaw) - walk);
            target = diff > 95.0f && diff < 265.0f ? walk - 180.0f : walk;
        }
        if (player.isSwinging()) target = serverYaw;

        bodyYaw += Mth.wrapDegrees(target - bodyYaw) * 0.3f;

        float headDiff = Mth.wrapDegrees(serverYaw - bodyYaw);
        if (Math.abs(headDiff) > MAX_HEAD_BODY_DIFF) {
            bodyYaw += headDiff - Math.signum(headDiff) * MAX_HEAD_BODY_DIFF;
        }
    }

    private void finishRotation() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (silent && player != null && player == owner) {
            alignCameraTurn(player);
            float body = Float.isFinite(bodyYaw) ? bodyYaw : player.getYRot();
            float headDiff = Mth.wrapDegrees(player.getYRot() - body);
            if (Math.abs(headDiff) > MAX_HEAD_BODY_DIFF) body += headDiff - Math.signum(headDiff) * MAX_HEAD_BODY_DIFF;
            player.yBodyRot = body;
            player.yBodyRotO = body;
            player.yHeadRot = player.getYRot();
            player.yHeadRotO = player.getYRot();
        }

        state = State.IDLE;
        owner = null;
        request = null;
        priority = Integer.MIN_VALUE;
        ticksWithoutAim = 0;
        resetTicks = 0;
        aimTicks = 0;
        jitterOffsetYaw = jitterOffsetPitch = 0;
        velocityYaw = velocityPitch = 0;
        silent = false;
        moveFix = MoveFix.OFF;

    }

    private void alignCameraTurn(LocalPlayer player) {
        if (!Float.isFinite(serverYaw)) return;
        float camera = rotationSwapped ? savedCameraYaw : player.getYRot();
        float turns = Math.round((camera - serverYaw) / 360.0f) * 360.0f;
        if (turns == 0) return;
        if (rotationSwapped) {
            savedCameraYaw -= turns;
        } else {
            player.setYRot(camera - turns);
        }
        player.yRotO -= turns;
    }

    private static float impulse(boolean positive, boolean negative) {
        return positive == negative ? 0 : positive ? 1 : -1;
    }
}
