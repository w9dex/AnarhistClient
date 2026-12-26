package dev.features.player;

import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.mixin.net.MoveEntityPacketAccessor;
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
import dev.game.entity.TargetFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

public class Backtrack extends Module {
    private final NumberSetting delay = add(new NumberSetting("Delay", "How far into the past, milliseconds. With Grim Sync on Grim sees it as your ping, so a big value shows as a big ping", 180, 50, 600, 10));
    private final NumberSetting range = add(new NumberSetting("Range", "Only holds while the target is this close", 6, 3, 10, 0.1));
    private final ModeSetting targets = add(new ModeSetting("Target", "Whose moves are held: who you fight or the nearest player", "Combat", List.of("Combat", "Nearest")));
    private final BooleanSetting smart = add(new BooleanSetting("Smart", "Lets go as soon as the real position is closer", true));
    private final BooleanSetting grim = add(new BooleanSetting("Grim Sync", "Once a move of the target is held, everything the server sends after it waits in the same line, its ping checks too. Grim then sees a slightly higher ping and checks your hits against the old position you see, instead of cancelling them as Reach", true));
    private final BooleanSetting releaseOnHurt = add(new BooleanSetting("Release On Hurt", "Lets go when you get hit", true));
    private final BooleanSetting echo = add(new BooleanSetting("Echo", "A hologram where the target really is", true));
    private final BooleanSetting rift = add(new BooleanSetting("Rift", "The path from the past to the present", true));
    private final BooleanSetting dial = add(new BooleanSetting("Clock", "A dial under the target that fills with the held time", true));
    private final BooleanSetting hud = add(new BooleanSetting("Monitor", "Backtrack in the network monitor on the HUD", true));
    private final ModeSetting style = add(new ModeSetting("Color", "How the rift is colored", "Russia", ColorFx.STYLES));
    private final ColorSetting first = add(new ColorSetting("First", "The first color", 0xFFB46CFF).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting second = add(new ColorSetting("Second", "The second color", 0xFFFF6FB5).visibleWhen(() -> style.is("Gradient")));

    private record Held(Packet<?> packet, long time, @Nullable Vec3 position) {
    }

    private final ArrayDeque<Held> held = new ArrayDeque<>();
    private final VecDeltaCodec mirror = new VecDeltaCodec();
    private volatile int targetId = -1;
    private volatile boolean holding;
    private @Nullable Player target;
    private int lastHurt;
    private float shown;
    private float gainShown;
    private long lastFrame;
    private final long start = System.currentTimeMillis();

    public Backtrack() {
        super("Backtrack", "Sees the target a moment in the past while that is closer", Category.PLAYER);
    }

    @Override
    protected void onEnable() {
        target = null;
        targetId = -1;
        holding = false;
        shown = 0;
        NetStats.backtrack = true;
    }

    @Override
    protected void onDisable() {
        holding = false;
        targetId = -1;
        target = null;
        release(Long.MAX_VALUE);
        NetStats.backtrack = false;
        NetStats.btHeld = 0;
    }

    private @Nullable Vec3 decode(Packet<?> packet, int id) {
        synchronized (mirror) {
            if (packet instanceof ClientboundMoveEntityPacket move && ((MoveEntityPacketAccessor) move).ruhtles$entityId() == id) {
                if (!move.hasPosition()) return mirror.getBase();
                Vec3 pos = move.getPositionDelta().decode(mirror).endPosition();
                mirror.setBase(pos);
                return pos;
            }
            if (packet instanceof ClientboundEntityPositionSyncPacket sync && sync.id() == id) {
                Vec3 pos = sync.position().endPosition();
                mirror.setBase(pos);
                return pos;
            }
            if (packet instanceof ClientboundTeleportEntityPacket teleport && teleport.id() == id) {
                Vec3 base = mirror.getBase();
                Vec3 change = teleport.change().position();
                Vec3 pos = new Vec3(
                    teleport.relatives().contains(Relative.X) ? base.x + change.x : change.x,
                    teleport.relatives().contains(Relative.Y) ? base.y + change.y : change.y,
                    teleport.relatives().contains(Relative.Z) ? base.z + change.z : change.z);
                mirror.setBase(pos);
                return pos;
            }
        }
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onReceive(PacketEvent.Receive event) {
        int id = targetId;
        if (id < 0) return;
        Packet<?> packet = event.packet;
        Vec3 pos = decode(packet, id);
        synchronized (held) {
            if (pos == null) {
                if (!grim.isEnabled() || held.isEmpty() || !PacketBypass.inGame()) return;
                held.addLast(new Held(packet, System.currentTimeMillis(), null));
            } else {
                if (!holding && held.isEmpty()) return;
                held.addLast(new Held(packet, System.currentTimeMillis(), pos));
            }
        }
        event.setCancelled(true);
    }

    private void release(long before) {
        if (!Minecraft.getInstance().isSameThread()) return;
        while (true) {
            Held next;
            synchronized (held) {
                next = held.peekFirst();
                if (next == null || next.time > before) break;
                held.pollFirst();
            }
            PacketBypass.handle(next.packet);
        }
    }

    private @Nullable Player pick(Minecraft mc) {
        double reach = range.get();
        if (targets.is("Combat")) {
            var aura = dev.boot.Ruhtles.MODULES.get(dev.features.combat.aura.AttackAura.class);
            var t = aura != null && aura.getTarget() != null ? aura.getTarget() : CombatMemory.get().target();
            return t instanceof Player player && player != mc.player && player.distanceTo(mc.player) <= reach + 2 ? player : null;
        }
        Player best = null;
        double bestDistance = (reach + 1) * (reach + 1);
        for (Player player : mc.level.players()) {
            if (player == mc.player || !player.isAlive() || player.isSpectator() || !TargetFilter.allowed(player)) continue;
            double d = player.distanceToSqr(mc.player);
            if (d < bestDistance) {
                bestDistance = d;
                best = player;
            }
        }
        return best;
    }

    private Vec3 realPosition() {
        synchronized (mirror) {
            return mirror.getBase();
        }
    }

    private void update() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        Player next = pick(mc);
        if (next != target) {
            holding = false;
            release(Long.MAX_VALUE);
            target = next;
            if (next != null) {
                synchronized (mirror) {
                    mirror.setBase(next.getPositionCodec().getBase());
                }
            }
            targetId = next == null ? -1 : next.getId();
        }

        boolean hurt = mc.player.hurtTime > lastHurt;
        lastHurt = mc.player.hurtTime;

        boolean want = target != null && target.isAlive() && !target.isRemoved();
        if (want) {
            Vec3 eyes = mc.player.getEyePosition();
            double shownDistance = target.getBoundingBox().distanceToSqr(eyes);
            Vec3 real = realPosition();
            double realDistance = target.getBoundingBox().move(real.subtract(target.position())).distanceToSqr(eyes);
            double reach = range.get();
            if (shownDistance > reach * reach) want = false;
            if (smart.isEnabled() && realDistance < shownDistance - 0.0025) want = false;
            if (releaseOnHurt.isEnabled() && hurt) want = false;
        }
        holding = want;
        if (!want) release(Long.MAX_VALUE);
        else release(System.currentTimeMillis() - delay.getInt());
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        update();
        NetStats.showBacktrack = hud.isEnabled();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        holding = false;
        targetId = -1;
        target = null;
        release(Long.MAX_VALUE);
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        holding = false;
        targetId = -1;
        target = null;
        synchronized (held) {
            held.clear();
        }
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        long now = System.currentTimeMillis();
        if (holding) release(now - delay.getInt());

        long nano = System.nanoTime();
        float frameDelta = lastFrame == 0 ? 0 : Math.min((nano - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = nano;

        List<Vec3> path = new ArrayList<>();
        long oldest = now;
        synchronized (held) {
            for (Held h : held) {
                if (h.position != null) path.add(h.position);
                oldest = Math.min(oldest, h.time);
            }
        }
        Player t = target;
        boolean active = t != null && !path.isEmpty();
        float want = active ? 1 : 0;
        shown += (want - shown) * (1 - (float) Math.exp(-(want > shown ? 12 : 6) * frameDelta));

        float age = active ? (now - oldest) : 0;
        NetStats.btHeld = path.size();
        NetStats.btAge = age;
        NetStats.btMax = delay.getFloat();
        if (t != null) {
            NetStats.btTarget = t.getName().getString();
            Vec3 real = realPosition();
            double gain = active ? real.distanceTo(mc.player.position()) - t.position().distanceTo(mc.player.position()) : 0;
            gainShown += ((float) Math.max(0, gain) - gainShown) * (1 - (float) Math.exp(-10 * frameDelta));
        } else {
            gainShown *= (float) Math.exp(-8 * frameDelta);
        }
        NetStats.btGain = gainShown;

        if (t == null || shown < 0.01f) return;
        float partial = event.partialTicks;
        Vec3 drawn = t.getPosition(partial);
        Vec3 real = active ? path.getLast() : drawn;
        Vec3 shift = real.subtract(drawn);
        if (shift.lengthSqr() > 20 * 20) return;
        float time = (now - start) / 1000f;
        int color = ColorFx.color(style, first, second, 0, time);
        int color2 = ColorFx.color(style, first, second, 0.5f, time);
        Vec3 camera = event.world.camera();
        World3D.Mesh glow = event.world.mesh(World3D.Layer.GLOW);
        BodyPose pose = BodyPose.of(t, partial);
        double height = t.getBbHeight() * 0.55;

        if (rift.isEnabled() && path.size() > 0) {
            List<Vec3> points = new ArrayList<>();
            points.add(drawn.add(0, height, 0));
            for (Vec3 p : path) points.add(p.add(0, height, 0));
            int n = points.size();
            for (int i = 0; i < n - 1; i++) {
                float f0 = i / (float) (n - 1);
                float f1 = (i + 1) / (float) (n - 1);
                int c0 = Color.multiplyAlpha(Color.lerp(color2, color, f0), shown * (0.3f + 0.5f * f0));
                int c1 = Color.multiplyAlpha(Color.lerp(color2, color, f1), shown * (0.3f + 0.5f * f1));
                JapanFx.streak(glow, camera, points.get(i), points.get(i + 1), 0.16, Color.multiplyAlpha(c0, 0.25f), Color.multiplyAlpha(c1, 0.25f));
                JapanFx.streak(glow, camera, points.get(i), points.get(i + 1), 0.04, c0, c1);
            }
            double total = 0;
            for (int i = 0; i < n - 1; i++) total += points.get(i).distanceTo(points.get(i + 1));
            if (total > 0.05) {
                int sparks = 4;
                for (int s = 0; s < sparks; s++) {
                    double along = ((time * 0.9 + s / (double) sparks) % 1.0) * total;
                    for (int i = 0; i < n - 1; i++) {
                        double len = points.get(i).distanceTo(points.get(i + 1));
                        if (along <= len || i == n - 2) {
                            Vec3 at = points.get(i).lerp(points.get(i + 1), len < 1.0e-6 ? 0 : Math.min(1, along / len));
                            float fade = (float) Math.sin(Math.PI * ((time * 0.9 + s / (double) sparks) % 1.0));
                            JapanFx.glow(glow, camera, at, 0.12, Color.multiplyAlpha(0xFFFFFFFF, 0.55f * fade * shown));
                            JapanFx.glow(glow, camera, at, 0.28, Color.multiplyAlpha(color, 0.3f * fade * shown));
                            break;
                        }
                        along -= len;
                    }
                }
            }
            int frames = Math.min(3, path.size() - 1);
            for (int i = 1; i <= frames; i++) {
                Vec3 p = path.get((int) ((long) i * (path.size() - 1) / (frames + 1)));
                float f = i / (float) (frames + 1);
                HoloFx.body(glow, pose, p.subtract(drawn), Color.multiplyAlpha(Color.lerp(color2, color, f), 0.07f * shown), 0);
                JapanFx.ring(glow, p.add(0, 0.03, 0), 0.4, 0.03, Color.multiplyAlpha(color, 0.35f * shown * f), 24);
            }
        }

        if (echo.isEnabled() && shift.lengthSqr() > 0.01) {
            HoloFx.hologram(glow, pose, shift, color, 0.8f * shown, 0.12f + 0.25f * Math.min(1, age / Math.max(1, delay.getFloat())), time, t.getId());
            JapanFx.disc(glow, real.add(0, 0.02, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1), 0.6, Color.multiplyAlpha(color, 0.3f * shown), Color.withAlpha(color, 0), 24);
        }

        if (dial.isEnabled()) {
            float progress = Math.min(1, age / Math.max(1, delay.getFloat()));
            HoloFx.clock(glow, drawn.add(0, 0.03, 0), 0.75 * t.getScale(), progress, time, color2, shown);
        }
        glow.submit();
    }
}
