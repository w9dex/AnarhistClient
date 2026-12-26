package dev.tools;

import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.ReceiveMessageEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.features.combat.aura.AttackAura;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationUtil;
import dev.game.rotation.modes.AimTrace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class AimRecorder {
    private static final AimRecorder INSTANCE = new AimRecorder();
    private static final String HEADER = "tick,ms,sentYaw,sentPitch,dYaw,dPitch,dYawCounts,dPitchCounts,gcd,rotPacket,posPacket,sentGround,"
            + "camYaw,camPitch,kF,kB,kL,kR,kJump,kShift,kSprint,sprinting,onGround,speedXZ,vy,fall,"
            + "attack,punch,sprintCmd,"
            + "target,dist,tSpeed,tVy,tHurt,errYaw,errPitch,onBox,"
            + "auraMode,lagYaw,lagPitch,jitter,offBox";

    private BufferedWriter out;
    private Path file;
    private int tick;
    private long startMs;
    private int rows, flags;

    private boolean rotPacket, posPacket, sentGround;
    private float sentYaw, sentPitch, lastSentYaw, lastSentPitch;
    private boolean haveLast;
    private Input sentInput = Input.EMPTY;
    private int attacks, punches;
    private final StringBuilder sprintCmd = new StringBuilder();

    private AimRecorder() {
    }

    public static AimRecorder get() {
        return INSTANCE;
    }

    public void init() {
        Ruhtles.EVENT_BUS.subscribe(this);
    }

    private static volatile java.util.function.Supplier<String> stateSource;

    public static void setStateSource(java.util.function.Supplier<String> source) {
        stateSource = source;
    }

    public synchronized boolean isRecording() {
        return out != null;
    }

    public synchronized String start() {
        if (out != null) return "already recording " + file;
        try {
            Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve("dumps");
            Files.createDirectories(dir);
            file = dir.resolve("aimrec-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".csv");
            out = Files.newBufferedWriter(file, StandardCharsets.UTF_8);
            out.write(HEADER);
            out.newLine();
        } catch (IOException e) {
            out = null;
            return "could not start: " + e;
        }
        tick = 0;
        rows = flags = 0;
        startMs = System.currentTimeMillis();
        haveLast = false;
        resetTick();
        return "recording " + file;
    }

    public synchronized String stop() {
        if (out == null) return "not recording";
        try {
            out.close();
        } catch (IOException ignored) {
        }
        out = null;
        return "saved " + file + " (" + rows + " ticks, " + flags + " Shard lines)";
    }

    private void resetTick() {
        rotPacket = posPacket = false;
        attacks = punches = 0;
        sprintCmd.setLength(0);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onSend(PacketEvent.Send event) {
        if (out == null || event.isCancelled()) return;
        synchronized (this) {
            if (event.packet instanceof ServerboundMovePlayerPacket move) {
                if (move.hasRotation()) {
                    rotPacket = true;
                    sentYaw = move.getYRot(0);
                    sentPitch = move.getXRot(0);
                }
                posPacket |= move.hasPosition();
                sentGround = move.isOnGround();
            } else if (event.packet instanceof ServerboundAttackPacket) {
                attacks++;
            } else if (event.packet instanceof ServerboundPunchPacket) {
                punches++;
            } else if (event.packet instanceof ServerboundPlayerInputPacket input) {
                sentInput = input.input();
            } else if (event.packet instanceof ServerboundPlayerCommandPacket command) {
                if (!sprintCmd.isEmpty()) sprintCmd.append('+');
                sprintCmd.append(command.getAction().name());
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onTickEnd(TickEvent.Post event) {
        if (out == null) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        synchronized (this) {
            tick++;
            if (!haveLast) {
                lastSentYaw = rotPacket ? sentYaw : player.getYRot();
                lastSentPitch = rotPacket ? sentPitch : player.getXRot();
                if (!rotPacket) {
                    sentYaw = lastSentYaw;
                    sentPitch = lastSentPitch;
                }
                haveLast = true;
            }
            float dYaw = rotPacket ? sentYaw - lastSentYaw : 0;
            float dPitch = rotPacket ? sentPitch - lastSentPitch : 0;
            double gcd = Rotation.gcdFactor();

            StringBuilder row = new StringBuilder(320);
            row.append(tick).append(',').append(System.currentTimeMillis() - startMs).append(',')
                    .append(f(sentYaw, 4)).append(',').append(f(sentPitch, 4)).append(',')
                    .append(f(dYaw, 4)).append(',').append(f(dPitch, 4)).append(',')
                    .append(gcd > 1e-6 ? f(dYaw / gcd, 3) : "").append(',').append(gcd > 1e-6 ? f(dPitch / gcd, 3) : "").append(',')
                    .append(f(gcd, 5)).append(',').append(b(rotPacket)).append(',').append(b(posPacket)).append(',').append(b(sentGround)).append(',')
                    .append(f(player.getYRot(), 3)).append(',').append(f(player.getXRot(), 3)).append(',')
                    .append(b(sentInput.forward())).append(',').append(b(sentInput.backward())).append(',')
                    .append(b(sentInput.left())).append(',').append(b(sentInput.right())).append(',')
                    .append(b(sentInput.jump())).append(',').append(b(sentInput.shift())).append(',').append(b(sentInput.sprint())).append(',')
                    .append(b(player.isSprinting())).append(',').append(b(player.onGround())).append(',')
                    .append(f(player.getDeltaMovement().horizontalDistance(), 3)).append(',')
                    .append(f(player.getDeltaMovement().y, 3)).append(',').append(f(player.fallDistance, 3)).append(',')
                    .append(attacks).append(',').append(punches).append(',').append(sprintCmd).append(',');

            AttackAura aura = Ruhtles.MODULES.get(AttackAura.class);
            Entity target = aura == null ? null : aura.getTarget();
            if (target == null) target = handTarget(mc, player);
            if (target != null) {
                Vec3 eyes = player.getEyePosition();
                AABB box = target.getBoundingBox();
                Rotation onCentre = RotationUtil.toLocation(eyes, box.getCenter());
                Vec3 motion = target.position().subtract(target.xo, target.yo, target.zo);
                Vec3 dir = AimTrace.getVectorForRotation(sentPitch, sentYaw);
                boolean onBox = box.contains(eyes) || box.clip(eyes, eyes.add(dir.scale(50))).isPresent();
                row.append(target.getId()).append(',').append(f(AimTrace.getStrictDistance(target), 3)).append(',')
                        .append(f(motion.horizontalDistance(), 3)).append(',').append(f(motion.y, 3)).append(',')
                        .append(target instanceof LivingEntity living ? living.hurtTime : 0).append(',')
                        .append(f(Mth.wrapDegrees(onCentre.yaw() - sentYaw), 3)).append(',')
                        .append(f(onCentre.pitch() - sentPitch, 3)).append(',').append(b(onBox)).append(',');
            } else {
                row.append(",,,,,,,,");
            }
            java.util.function.Supplier<String> state = stateSource;
            row.append(aura == null || !aura.isEnabled() || state == null ? "off,,,," : state.get());

            write(row.toString());
            rows++;
            if (rotPacket) {
                lastSentYaw = sentYaw;
                lastSentPitch = sentPitch;
            }
            resetTick();
        }
    }

    private Entity handTarget;

    private Entity handTarget(Minecraft mc, LocalPlayer player) {
        if (handTarget != null && handTarget.isAlive() && handTarget.level() == mc.level && player.distanceTo(handTarget) < 8) return handTarget;
        handTarget = null;
        if (mc.level == null) return null;
        Vec3 eyes = player.getEyePosition();
        Vec3 look = player.getViewVector(1).normalize();
        double best = Double.MAX_VALUE;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity) || entity == player || !entity.isAlive() || player.distanceTo(entity) > 8) continue;
            double angle = Math.acos(Mth.clamp(look.dot(entity.getBoundingBox().getCenter().subtract(eyes).normalize()), -1, 1));
            if (angle < best) {
                best = angle;
                handTarget = entity;
            }
        }
        return handTarget;
    }

    @EventHandler
    private void onChat(ReceiveMessageEvent event) {
        if (out == null || event.message == null) return;
        String text = event.message.getString();
        String lower = text.toLowerCase(Locale.ROOT);
        if (!lower.contains("shard") && !text.contains("sʜᴀʀᴅ")) return;
        synchronized (this) {
            write("#FLAG," + tick + "," + (System.currentTimeMillis() - startMs) + ",\"" + text.replace("\"", "'").replace('\n', ' ') + "\"");
            flags++;
        }
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        stop();
    }

    private void write(String line) {
        try {
            out.write(line);
            out.newLine();
            if (tick % 20 == 0) out.flush();
        } catch (IOException e) {
            stop();
        }
    }

    private static String f(double value, int digits) {
        return String.format(Locale.ROOT, "%." + digits + "f", value);
    }

    private static String b(boolean value) {
        return value ? "1" : "0";
    }
}
