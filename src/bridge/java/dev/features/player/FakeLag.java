package dev.features.player;

import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.lib.Color;
import dev.gfx.world.BodyPose;
import dev.gfx.world.ColorFx;
import dev.gfx.world.HoloFx;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.game.combat.CombatMemory;
import dev.game.net.NetStats;
import dev.game.net.PacketBypass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Random;

public class FakeLag extends Module {
    private final ModeSetting profile = add(new ModeSetting("Profile", "What kind of bad connection", "Wi-Fi",
        List.of("Wi-Fi", "Mobile", "Overloaded", "Satellite", "Custom")));
    private final ModeSetting direction = add(new ModeSetting("Direction", "Which packets are held: yours, the server's or both", "Outgoing",
        List.of("Outgoing", "Incoming", "Both")));
    private final NumberSetting intensity = add(new NumberSetting("Intensity", "How bad it gets, scales everything", 1, 0.2, 3, 0.05));
    private final NumberSetting ping = add(new NumberSetting("Ping", "Base delay, milliseconds", 60, 0, 600, 5).visibleWhen(this::custom));
    private final NumberSetting jitter = add(new NumberSetting("Jitter", "How much the delay wanders, milliseconds", 40, 0, 300, 5).visibleWhen(this::custom));
    private final NumberSetting spikes = add(new NumberSetting("Spikes", "Freezes per minute", 4, 0, 30, 0.5).visibleWhen(this::custom));
    private final NumberSetting spikeLength = add(new NumberSetting("Spike Length", "How long a freeze lasts, milliseconds", 600, 100, 2500, 50).visibleWhen(this::custom));
    private final NumberSetting loss = add(new NumberSetting("Packet Loss", "Percent of packets that are lost and resent", 1, 0, 10, 0.1).visibleWhen(this::custom));
    private final NumberSetting buffering = add(new NumberSetting("Buffering", "How often the line gets congested", 0.3, 0, 1, 0.05).visibleWhen(this::custom));
    private final ModeSetting combat = add(new ModeSetting("Combat", "How the lag behaves in a fight so hits and crits land. Flush: everything held goes out right before a hit, so the server sees the hit with the crit fall and the sprint reset in the same moment. Sync: the lag stays, but hits reach the server as far apart as you made them, so the weapon is charged there too. Pause: no lag while AttackAura or TriggerBot has a target. Off: the lag ignores fights",
        "Flush", List.of("Flush", "Sync", "Pause", "Off")));
    private final BooleanSetting ghost = add(new BooleanSetting("Ghost", "A hologram of you where the server sees you", true));
    private final BooleanSetting cable = add(new BooleanSetting("Cable", "Held packets ride a cable to the ghost", true));
    private final BooleanSetting hud = add(new BooleanSetting("Monitor", "The network monitor on the HUD", true));
    private final ModeSetting style = add(new ModeSetting("Color", "How the hologram is colored", "Russia", ColorFx.STYLES));
    private final ColorSetting first = add(new ColorSetting("First", "The first color", 0xFF4FE3FF).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting second = add(new ColorSetting("Second", "The second color", 0xFFB46CFF).visibleWhen(() -> style.is("Gradient")));

    private static final long MAX_HOLD = 4000;

    private record Held(Packet<?> packet, long queued, long release, int color) {
    }

    private final ArrayDeque<Held> outgoing = new ArrayDeque<>();
    private final ArrayDeque<Held> incoming = new ArrayDeque<>();
    private final Link link = new Link();
    private Vec3 serverPos;
    private volatile boolean inCombat;
    private long lastAttackSent;
    private long lastAttackRelease;
    private float ghostShown;
    private long lastSample;
    private long lastFrame;
    private final long start = System.currentTimeMillis();

    public FakeLag() {
        super("FakeLag", "Simulates a real bad connection: jitter, spikes, buffering and packet loss", Category.PLAYER);
    }

    private boolean custom() {
        return profile.is("Custom");
    }

    private record Profile(double ping, double jitter, double spikes, double spikeLength, double loss, double buffering) {
    }

    private Profile params() {
        Profile p = switch (profile.get()) {
            case "Mobile" -> new Profile(75, 55, 6, 750, 1.6, 0.35);
            case "Overloaded" -> new Profile(90, 35, 2, 500, 0.8, 0.9);
            case "Satellite" -> new Profile(290, 30, 1.5, 1300, 0.9, 0.2);
            case "Custom" -> new Profile(ping.get(), jitter.get(), spikes.get(), spikeLength.get(), loss.get(), buffering.get());
            default -> new Profile(25, 30, 3, 380, 0.5, 0.25);
        };
        double k = intensity.get();
        return new Profile(p.ping * (0.5 + 0.5 * k), p.jitter * k, p.spikes * k, p.spikeLength * Math.sqrt(k),
            Math.min(25, p.loss * k), Math.min(1, p.buffering * k));
    }

    private final class Link {
        private final Random random = new Random();
        private double wander;
        private double congestion;
        private double congestionTarget;
        private long congestionEnd;
        private long freezeUntil;
        private long lastLossAt;
        private int lossStreak;
        private long lastOut;
        private long lastIn;
        private long lastUpdate;
        private int sent;
        private int lost;

        void reset() {
            wander = 0;
            congestion = 0;
            congestionTarget = 0;
            congestionEnd = 0;
            freezeUntil = 0;
            lastLossAt = 0;
            lossStreak = 0;
            lastOut = 0;
            lastIn = 0;
            lastUpdate = 0;
            sent = 0;
            lost = 0;
        }

        synchronized void update(long now) {
            if (lastUpdate == 0) lastUpdate = now;
            double dt = Math.min(0.25, (now - lastUpdate) / 1000.0);
            if (dt <= 0) return;
            lastUpdate = now;
            Profile p = params();

            double theta = 1.6;
            wander += -wander * theta * dt + p.jitter * 1.9 * Math.sqrt(dt) * random.nextGaussian();

            if (congestionEnd == 0 && random.nextDouble() < p.buffering * 0.12 * dt) {
                congestionTarget = (p.ping + 60) * (0.8 + random.nextDouble() * 2.2);
                congestionEnd = now + 1500 + (long) (random.nextDouble() * 4500);
            }
            if (congestionEnd != 0 && now > congestionEnd) {
                congestionTarget = 0;
                congestionEnd = 0;
            }
            double rate = congestionTarget > congestion ? 1.1 : 2.4;
            congestion += (congestionTarget - congestion) * (1 - Math.exp(-rate * dt));

            if (now >= freezeUntil && random.nextDouble() < p.spikes / 60.0 * dt) {
                freezeUntil = now + (long) (p.spikeLength * (0.5 + random.nextDouble()));
            }
        }

        double delay(long now) {
            Profile p = params();
            return p.ping + Math.max(0, wander) + congestion;
        }

        synchronized long schedule(long now, boolean out) {
            Profile p = params();
            double delay = delay(now) + Math.abs(random.nextGaussian()) * p.jitter * 0.25;
            sent++;
            if (random.nextDouble() * 100 < p.loss) {
                double rto = Math.max(200, p.ping * 2 + 4 * p.jitter) * (1 << Math.min(lossStreak, 3));
                delay += rto;
                lossStreak++;
                lost++;
                lastLossAt = now;
            } else {
                lossStreak = 0;
            }
            long at = now + (long) delay;
            at = Math.max(at, freezeUntil);
            long last = out ? lastOut : lastIn;
            at = Math.max(at, last);
            at = Math.min(at, Math.max(last, now + MAX_HOLD));
            if (out) lastOut = at;
            else lastIn = at;
            return at;
        }

        synchronized void clearOut(long now) {
            lastOut = now;
        }

        synchronized void clearIn(long now) {
            lastIn = now;
        }

        synchronized long raiseOut(long at) {
            lastOut = Math.max(lastOut, at);
            return lastOut;
        }

        NetStats.Link state(long now) {
            Profile p = params();
            if (now < freezeUntil) return NetStats.Link.SPIKE;
            if (now - lastLossAt < 450) return NetStats.Link.LOSS;
            if (congestion > Math.max(35, p.ping * 0.6)) return NetStats.Link.CONGESTED;
            if (Math.abs(wander) > Math.max(12, p.jitter * 0.75)) return NetStats.Link.JITTER;
            return NetStats.Link.STABLE;
        }

        float shownLatency(long now) {
            double d = delay(now);
            long behind = Math.max(lastOut, lastIn) - now;
            return (float) Math.max(d, Math.max(behind, freezeUntil - now));
        }
    }

    private boolean holdsOut() {
        return !direction.is("Incoming");
    }

    private boolean holdsIn() {
        return !direction.is("Outgoing");
    }

    private static int colorOf(Packet<?> packet) {
        if (packet instanceof ServerboundMovePlayerPacket) return 0xFF4FE3FF;
        String name = packet.getClass().getSimpleName();
        if (name.contains("Interact") || name.contains("Attack") || name.contains("Swing") || name.contains("UseItem")) return 0xFFFF4D6A;
        if (name.contains("KeepAlive") || name.contains("Pong") || name.contains("Ping")) return 0xFFFFD36B;
        return 0xFFE9E4FF;
    }

    @Override
    protected void onEnable() {
        link.reset();
        serverPos = null;
        ghostShown = 0;
        NetStats.clearHistory();
        NetStats.link = NetStats.Link.STABLE;
    }

    @Override
    protected void onDisable() {
        flushAll();
        NetStats.link = null;
        NetStats.outQueue = 0;
        NetStats.inQueue = 0;
    }

    private void flushAll() {
        while (true) {
            Held held;
            synchronized (outgoing) {
                held = outgoing.pollFirst();
            }
            if (held == null) break;
            sendNow(held.packet);
        }
        if (Minecraft.getInstance().isSameThread()) {
            while (true) {
                Held held;
                synchronized (incoming) {
                    held = incoming.pollFirst();
                }
                if (held == null) break;
                PacketBypass.handle(held.packet);
            }
        }
    }

    private void sendNow(Packet<?> packet) {
        PacketBypass.send(packet);
        track(packet);
    }

    private void track(Packet<?> packet) {
        if (packet instanceof ServerboundMovePlayerPacket move && move.hasPosition()) {
            Vec3 old = serverPos == null ? Vec3.ZERO : serverPos;
            serverPos = new Vec3(move.getX(old.x), move.getY(old.y), move.getZ(old.z));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onSend(PacketEvent.Send event) {
        if (!holdsOut()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !PacketBypass.inGame()) return;
        Packet<?> packet = event.packet;
        if (packet.isTerminal()) {
            synchronized (outgoing) {
                while (!outgoing.isEmpty()) sendNow(outgoing.pollFirst().packet);
            }
            return;
        }
        long now = System.currentTimeMillis();
        boolean attack = packet instanceof ServerboundAttackPacket;
        synchronized (outgoing) {
            if (attack && combat.is("Flush") || inCombat && combat.is("Pause")) {
                while (!outgoing.isEmpty()) sendNow(outgoing.pollFirst().packet);
                link.clearOut(now);
                if (attack) {
                    lastAttackSent = now;
                    lastAttackRelease = now;
                }
                track(packet);
                return;
            }
            long at = link.schedule(now, true);
            if (attack && combat.is("Sync")) {
                long gap = now - lastAttackSent;
                if (lastAttackSent != 0 && gap < 2000) at = Math.max(at, lastAttackRelease + gap + 50);
                at = link.raiseOut(at);
                lastAttackSent = now;
                lastAttackRelease = at;
            }
            if (at <= now && outgoing.isEmpty()) {
                track(packet);
                return;
            }
            outgoing.addLast(new Held(packet, now, at, colorOf(packet)));
        }
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onReceive(PacketEvent.Receive event) {
        if (!holdsIn() || event.isCancelled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !PacketBypass.inGame()) return;
        Packet<?> packet = event.packet;
        if (packet instanceof ClientboundDisconnectPacket) return;
        long now = System.currentTimeMillis();
        synchronized (incoming) {
            if (inCombat && incoming.isEmpty()) {
                link.clearIn(now);
                return;
            }
            long at = link.schedule(now, false);
            if (at <= now && incoming.isEmpty()) return;
            incoming.addLast(new Held(packet, now, at, 0xFFFFFFFF));
        }
        event.setCancelled(true);
    }

    private void pump() {
        long now = System.currentTimeMillis();
        while (true) {
            Held held;
            synchronized (outgoing) {
                held = outgoing.peekFirst();
                if (held == null || held.release > now) break;
                outgoing.pollFirst();
                sendNow(held.packet);
            }
        }
        while (true) {
            Held held;
            synchronized (incoming) {
                held = incoming.peekFirst();
                if (held == null || held.release > now) break;
                incoming.pollFirst();
            }
            PacketBypass.handle(held.packet);
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        link.update(System.currentTimeMillis());
        inCombat = !combat.is("Off") && CombatMemory.get().lockedTarget() != null;
        if (inCombat) {
            while (true) {
                Held held;
                synchronized (incoming) {
                    held = incoming.pollFirst();
                }
                if (held == null) break;
                PacketBypass.handle(held.packet);
            }
        }
        pump();
        PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
        NetStats.realPing = info == null ? 0 : info.getLatency();
        NetStats.showLag = hud.isEnabled();
        NetStats.lossPercent = link.sent == 0 ? 0 : link.lost * 100f / link.sent;
        if (link.sent > 4000) {
            link.sent /= 2;
            link.lost /= 2;
        }
        if (serverPos == null) serverPos = mc.player.position();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        flushAll();
        serverPos = null;
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        synchronized (outgoing) {
            outgoing.clear();
        }
        synchronized (incoming) {
            incoming.clear();
        }
        link.reset();
        serverPos = null;
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        long now = System.currentTimeMillis();
        link.update(now);
        pump();

        long nano = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((nano - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = nano;
        NetStats.Link state = link.state(now);
        NetStats.link = state;
        NetStats.latency = link.shownLatency(now);
        synchronized (outgoing) {
            NetStats.outQueue = outgoing.size();
        }
        synchronized (incoming) {
            NetStats.inQueue = incoming.size();
        }
        if (now - lastSample >= 33) {
            lastSample = now;
            NetStats.push(NetStats.latency, state);
        }

        if (!holdsOut() || serverPos == null || !(ghost.isEnabled() || cable.isEnabled())) return;
        float partial = event.partialTicks;
        Vec3 body = mc.player.getPosition(partial);
        Vec3 shift = serverPos.subtract(body);
        double gap = shift.length();
        if (gap > 12) return;
        float wantGhost = gap > 0.25 || NetStats.outQueue > 3 ? 1 : 0;
        ghostShown += (wantGhost - ghostShown) * (1 - (float) Math.exp(-(wantGhost > ghostShown ? 10 : 4) * delta));
        if (ghostShown < 0.01f) return;

        float time = (now - start) / 1000f;
        int color = ColorFx.color(style, first, second, 0, time);
        int color2 = ColorFx.color(style, first, second, 0.5f, time);
        float glitch = switch (state) {
            case SPIKE -> 1f;
            case LOSS -> 0.75f;
            case CONGESTED -> 0.4f;
            case JITTER -> 0.22f;
            default -> 0.05f;
        };
        World3D.Mesh glow = event.world.mesh(World3D.Layer.GLOW);
        BodyPose pose = BodyPose.of(mc.player, partial);
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();

        if (ghost.isEnabled()) {
            HoloFx.hologram(glow, pose, shift, color, 0.85f * ghostShown, glitch, time, 7);
            Vec3 feet = serverPos.add(0, 0.02, 0);
            JapanFx.disc(glow, feet, new Vec3(1, 0, 0), new Vec3(0, 0, 1), 0.7, Color.multiplyAlpha(color, 0.25f * ghostShown), Color.withAlpha(color, 0), 24);
        }

        if (cable.isEnabled() && gap > 0.2) {
            Vec3 camera = event.world.camera();
            Vec3 from = pose.point(0, firstPerson ? 0.8 : 1.1, firstPerson ? 0.2 : 0);
            Vec3 to = pose.point(0, 1.1, 0).add(shift);
            double sag = Math.min(0.8, 0.12 + gap * 0.12);
            HoloFx.cable(glow, camera, from, to, sag, 0.025, Color.multiplyAlpha(color2, 0.55f * ghostShown), Color.multiplyAlpha(color, 0.75f * ghostShown), 20);
            synchronized (outgoing) {
                int index = 0;
                for (Held held : outgoing) {
                    if (index++ > 80) break;
                    double span = Math.max(1, held.release - held.queued);
                    double t = Math.clamp((now - held.queued) / span, 0, 1);
                    Vec3 at = HoloFx.cablePoint(from, to, sag, t);
                    double size = held.color == 0xFFFF4D6A ? 0.09 : 0.06;
                    JapanFx.glow(glow, camera, at, size * 2.6, Color.multiplyAlpha(held.color, 0.35f * ghostShown));
                    JapanFx.glow(glow, camera, at, size, Color.multiplyAlpha(Color.lerp(held.color, 0xFFFFFFFF, 0.5f), 0.9f * ghostShown));
                }
            }
        }
        glow.submit();
    }
}
