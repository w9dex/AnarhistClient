package dev.features.pizza.ragebot;

import com.mojang.blaze3d.platform.InputConstants;
import dev.core.event.game.KeyAction;
import dev.core.event.game.MouseButtonEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.World3D;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

public class PeekReturn extends Module {
    private final NumberSetting time = add(new NumberSetting("Time", "Seconds it stays on before it puts you back by itself", 3, 0.5, 10, 0.5));
    private final NumberSetting cooldown = add(new NumberSetting("Cooldown", "Seconds before it can be turned on again", 2, 0, 15, 0.5));
    private final dev.core.module.setting.ModeSetting style = add(new dev.core.module.setting.ModeSetting("Style",
        "Japanese palettes, one color, two flowing colors or a rainbow", "Russia", dev.gfx.world.ColorFx.STYLES));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFF5A8A).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "The top of the column", 0xFF7A5CFF).visibleWhen(() -> style.is("Gradient")));

    private static final float COLUMN_HEIGHT = 2.4f;
    private static final float COLUMN_RADIUS = 0.42f;

    private Vec3 spot;
    private float spotYaw;
    private float spotPitch;
    private long markedAt;
    private long readyAt;
    private enum Step { NONE, REVEAL, CLICK, RETURN, DONE }

    private Step step = Step.NONE;
    private boolean sendingOwn;
    private long lastFrame;

    private static final class ColumnDot {
        double angle;
        double height;
        final double speed;
        final double turn;
        final float size;
        final float phase;

        ColumnDot(ThreadLocalRandom random, double height) {
            this.angle = random.nextDouble() * Math.PI * 2;
            this.height = height;
            this.speed = 0.25 + random.nextDouble() * 0.45;
            this.turn = (random.nextDouble() - 0.5) * 0.8;
            this.size = 0.7f + random.nextFloat() * 0.6f;
            this.phase = random.nextFloat();
        }
    }

    private record Burst(Vec3 from, Vec3 velocity, float size, float phase, long born) {
    }

    private final List<ColumnDot> column = new ArrayList<>();
    private final List<Burst> bursts = new ArrayList<>();

    public PeekReturn() {
        super("PeekReturn", "Desync peek: step out, shoot from there, you are put back on the spot", Category.RAGEBOT);
    }

    @Override
    protected void onEnable() {
        LocalPlayer player = Minecraft.getInstance().player;
        long now = System.currentTimeMillis();
        String refuse = player == null ? "" : now < readyAt ? String.format(Locale.ROOT, "Ready in %.1fs", (readyAt - now) / 1000f)
            : !player.onGround() ? "Only on the ground" : null;
        if (refuse != null) {
            if (!refuse.isEmpty()) dev.features.visuals.screen.Notifications.show("PeekReturn", refuse, true);
            spot = null;
            setEnabled(false);
            return;
        }
        spot = player.position();
        spotYaw = player.getYRot();
        spotPitch = player.getXRot();
        markedAt = now;
        column.clear();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 260; i++) column.add(new ColumnDot(random, random.nextDouble() * COLUMN_HEIGHT));
    }

    @Override
    protected void onDisable() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && spot != null) {
            back(player);
            readyAt = System.currentTimeMillis() + (long) (cooldown.get() * 1000);
        }
        spot = null;
        step = Step.NONE;
    }

    @EventHandler
    private void onClick(MouseButtonEvent event) {
        if (spot == null || step != Step.NONE || event.button != InputConstants.MOUSE_BUTTON_LEFT || event.action != KeyAction.Press) return;
        if (Minecraft.getInstance().gui.screen() != null) return;
        event.setCancelled(true);
        step = Step.REVEAL;
        AutoScope.request(this);
    }

    private boolean movedThisTick;

    private void reveal(float yaw, float pitch) {
        LocalPlayer player = Minecraft.getInstance().player;
        var connection = Minecraft.getInstance().getConnection();
        if (player == null || connection == null) return;
        sendingOwn = true;
        connection.send(new ServerboundMovePlayerPacket.PosRot(player.getX(), player.getY(), player.getZ(), yaw, pitch, player.onGround(), player.horizontalCollision));
        sendingOwn = false;
        step = Step.CLICK;
    }

    @EventHandler
    private void onTickPre(TickEvent.Pre event) {
        movedThisTick = false;
        if (step != Step.CLICK) return;
        var attack = Minecraft.getInstance().options.keyAttack;
        attack.setDown(true);
        net.minecraft.client.KeyMapping.click(InputConstants.getKey(attack.saveString()));
        step = Step.RETURN;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (step == Step.REVEAL && !movedThisTick) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) reveal(player.getYRot(), player.getXRot());
        }
        if (step == Step.DONE) {
            setEnabled(false);
            return;
        }
        if (spot != null && step == Step.NONE && System.currentTimeMillis() - markedAt > time.get() * 1000) setEnabled(false);
    }

    @EventHandler
    private void onSend(PacketEvent.Send event) {
        if (spot == null || sendingOwn || !(event.packet instanceof ServerboundMovePlayerPacket move)) return;
        movedThisTick = true;
        if (step == Step.REVEAL) {
            event.setCancelled(true);
            reveal(move.getYRot(Minecraft.getInstance().player.getYRot()), move.getXRot(Minecraft.getInstance().player.getXRot()));
            return;
        }
        if (!move.hasPosition()) return;
        event.setCancelled(true);
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null) return;
        if (step == Step.RETURN) {
            sendingOwn = true;
            connection.send(new ServerboundMovePlayerPacket.PosRot(spot.x, spot.y, spot.z, move.getYRot(spotYaw), move.getXRot(spotPitch), true, false));
            sendingOwn = false;
            step = Step.DONE;
            return;
        }
        if (move.hasRotation()) {
            connection.send(new ServerboundMovePlayerPacket.Rot(move.getYRot(spotYaw), move.getXRot(spotPitch), move.isOnGround(), move.horizontalCollision()));
        }
    }

    private void back(LocalPlayer player) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Vec3 feet = player.position();
        long now = System.currentTimeMillis();
        for (int i = 0; i < 320; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double height = random.nextDouble() * 1.8;
            double radius = 0.25 + random.nextDouble() * 0.08;
            Vec3 from = feet.add(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
            Vec3 out = new Vec3(Math.cos(angle), (height - 0.9) * 0.4 + 0.3, Math.sin(angle))
                .add(random.nextGaussian() * 0.3, random.nextGaussian() * 0.3, random.nextGaussian() * 0.3);
            bursts.add(new Burst(from, out, 0.7f + random.nextFloat() * 0.6f, random.nextFloat(), now));
        }
        player.setPos(spot.x, spot.y, spot.z);
        player.setDeltaMovement(Vec3.ZERO);
        player.xo = spot.x;
        player.yo = spot.y;
        player.zo = spot.z;
    }

    @EventHandler
    private void onWorld(WorldRenderEvent event) {
        long now = System.currentTimeMillis();
        long nanos = System.nanoTime();
        double delta = lastFrame == 0 ? 0 : Math.min((nanos - lastFrame) / 1.0e9, 0.05);
        lastFrame = nanos;
        if (spot == null && bursts.isEmpty()) return;

        Camera view = Minecraft.getInstance().gameRenderer.mainCamera();
        Vector3fc left = view.leftVector();
        Vector3fc up = view.upVector();
        World3D.Mesh mesh = event.world.mesh(World3D.Layer.GLOW);
        int c1 = Color.withAlpha(color.getColor(), 255);
        int c2 = Color.withAlpha(color2.getColor(), 255);

        Vec3 at = spot;
        if (at != null) {
            float appear = Math.min(1, (now - markedAt) / 300f);
            float remaining = Math.max(0, 1 - (now - markedAt) / (float) (time.get() * 1000));
            double top = COLUMN_HEIGHT * (1 - (1 - appear) * (1 - appear)) * (0.25 + 0.75 * remaining);
            ThreadLocalRandom random = ThreadLocalRandom.current();
            for (ColumnDot dot : column) {
                dot.height += dot.speed * delta;
                dot.angle += dot.turn * delta;
                if (dot.height > COLUMN_HEIGHT) {
                    dot.height = random.nextDouble() * 0.3;
                    dot.angle = random.nextDouble() * Math.PI * 2;
                }
                if (dot.height > top) continue;
                float frac = (float) (dot.height / COLUMN_HEIGHT);
                float alpha = Math.min(1, (float) (top - dot.height) / 0.4f) * (1 - frac * 0.6f);
                float twinkle = 0.75f + 0.25f * (float) Math.sin(now * 0.012 + dot.phase * 40);
                double radius = COLUMN_RADIUS * (1 - frac * 0.15);
                double x = at.x + Math.cos(dot.angle) * radius, y = at.y + dot.height, z = at.z + Math.sin(dot.angle) * radius;
                int c = dev.gfx.world.ColorFx.color(style, color, color2, frac, now / 1000f % 1000);
                double size = 0.028 * dot.size;
                spark(mesh, left, up, x, y, z, size * 3.2, Color.withAlpha(c, alpha * 0.22f * twinkle), GLOW_RING);
                spark(mesh, left, up, x, y, z, size, Color.withAlpha(Color.lerp(c, 0xFFFFFFFF, 0.35f), alpha * twinkle), CORE_RING);
            }
        }

        for (Iterator<Burst> it = bursts.iterator(); it.hasNext(); ) {
            Burst b = it.next();
            float sec = (now - b.born()) / 1000f;
            float t = sec / 1.6f;
            if (t >= 1) {
                it.remove();
                continue;
            }
            double travel = (1 - Math.exp(-sec * 1.6)) * 1.2;
            double swirl = Math.sin(sec * 2.5 + b.phase() * 9) * 0.12 * t;
            double x = b.from().x + b.velocity().x * travel + swirl;
            double y = b.from().y + b.velocity().y * travel + sec * 0.35;
            double z = b.from().z + b.velocity().z * travel - swirl;
            float alpha = (float) Math.pow(1 - t, 1.3);
            int c = dev.gfx.world.ColorFx.color(style, color, color2, b.phase(), now / 1000f % 1000);
            double size = 0.028 * b.size() * (1 + t * 0.4);
            spark(mesh, left, up, x, y, z, size * 3.2, Color.withAlpha(c, alpha * 0.22f), GLOW_RING);
            spark(mesh, left, up, x, y, z, size, Color.withAlpha(Color.lerp(c, 0xFFFFFFFF, 0.35f), alpha), CORE_RING);
        }
        mesh.submit();
    }

    private static final double[][] GLOW_RING = ring(6);
    private static final double[][] CORE_RING = ring(5);

    private static double[][] ring(int segments) {
        double[][] points = new double[segments + 1][];
        for (int i = 0; i <= segments; i++) {
            double angle = Math.PI * 2 * i / segments;
            points[i] = new double[] { Math.cos(angle), Math.sin(angle) };
        }
        return points;
    }

    private static void spark(World3D.Mesh mesh, Vector3fc left, Vector3fc up, double x, double y, double z, double radius, int color, double[][] ring) {
        int clear = Color.withAlpha(color, 0);
        double px = 0, py = 0, pz = 0;
        for (int i = 0; i < ring.length; i++) {
            double c = ring[i][0] * radius, s = ring[i][1] * radius;
            double qx = x + left.x() * c + up.x() * s;
            double qy = y + left.y() * c + up.y() * s;
            double qz = z + left.z() * c + up.z() * s;
            if (i > 0) mesh.triangle(x, y, z, color, px, py, pz, clear, qx, qy, qz, clear);
            px = qx;
            py = qy;
            pz = qz;
        }
    }
}
