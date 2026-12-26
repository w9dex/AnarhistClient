package dev.features.visuals.world;

import dev.features.visuals.esp.Glow;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.ColorFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

public class Breadcrumbs extends Module {
    private static final double SPACING = 0.3;
    private static final double BREAK_DISTANCE = 8;
    private static final int TAIL_POINTS = 12;
    private static final int MAX_STEPS_PER_TICK = 64;

    private final NumberSetting maxLength = add(new NumberSetting("Max Length", "How long the line gets, in blocks", 200, 20, 1000, 10));
    private final NumberSetting lifetime = add(new NumberSetting("Lifetime", "How long a part of the line stays before it fades away, in seconds", 120, 10, 600, 10));
    private final ModeSetting style = add(new ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow", "Russia", ColorFx.STYLES));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFB0CB).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFFFF0F5).visibleWhen(() -> style.is("Gradient")));
    private final NumberSetting width = add(new NumberSetting("Width", "How thick the line is", 0.06, 0.02, 0.25, 0.01));
    private final NumberSetting height = add(new NumberSetting("Height", "How high above your feet the line runs", 0.1, 0, 1.8, 0.05));
    private final NumberSetting opacity = add(new NumberSetting("Opacity", "", 0.8, 0.1, 1, 0.05));
    private final BooleanSetting glow = add(new BooleanSetting("Glow", "Soft light around the line", true));
    private final BooleanSetting throughWalls = add(new BooleanSetting("Through Walls", "Seen through blocks, not only in plain sight", false));

    private double[] xs = new double[0], ys = new double[0], zs = new double[0];
    private long[] times = new long[0];
    private boolean[] breaks = new boolean[0];
    private int head;
    private int count;
    private boolean breakNext;

    private double[] px = new double[0], py = new double[0], pz = new double[0];
    private double[] sx = new double[0], sy = new double[0], sz = new double[0];
    private int[] pc = new int[0];
    private boolean[] pb = new boolean[0];
    private final long start = System.currentTimeMillis();

    public Breadcrumbs() {
        super("Breadcrumbs", "A line of light along the path you walked", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        clear();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        clear();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        clear();
    }

    private void clear() {
        head = 0;
        count = 0;
        breakNext = false;
    }

    private int capacity() {
        return (int) Math.ceil(maxLength.get() / SPACING) + 1;
    }

    private void fit() {
        int capacity = capacity();
        if (xs.length == capacity) return;
        double[] nx = new double[capacity], ny = new double[capacity], nz = new double[capacity];
        long[] nt = new long[capacity];
        boolean[] nb = new boolean[capacity];
        int keep = Math.min(count, capacity);
        for (int i = 0; i < keep; i++) {
            int from = (head + count - keep + i) % xs.length;
            nx[i] = xs[from];
            ny[i] = ys[from];
            nz[i] = zs[from];
            nt[i] = times[from];
            nb[i] = breaks[from];
        }
        xs = nx;
        ys = ny;
        zs = nz;
        times = nt;
        breaks = nb;
        head = 0;
        count = keep;
        int frame = capacity + 1;
        px = new double[frame];
        py = new double[frame];
        pz = new double[frame];
        sx = new double[frame];
        sy = new double[frame];
        sz = new double[frame];
        pc = new int[frame];
        pb = new boolean[frame];
    }

    private void push(double x, double y, double z, long time, boolean broken) {
        int index;
        if (count == xs.length) {
            index = head;
            head = (head + 1) % xs.length;
        } else {
            index = (head + count) % xs.length;
            count++;
        }
        xs[index] = x;
        ys[index] = y;
        zs[index] = z;
        times[index] = time;
        breaks[index] = broken;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        fit();
        long now = System.currentTimeMillis();
        long keep = (long) (lifetime.get() * 1000);
        while (count > 0 && now - times[head] > keep) {
            head = (head + 1) % xs.length;
            count--;
        }

        Vec3 at = mc.player.position();
        double x = at.x, y = at.y + height.get(), z = at.z;
        if (count == 0) {
            push(x, y, z, now, false);
            return;
        }
        int last = (head + count - 1) % xs.length;
        double dx = x - xs[last], dy = y - ys[last], dz = z - zs[last];
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (distance > BREAK_DISTANCE) {
            push(x, y, z, now, true);
            return;
        }
        if (distance < SPACING) return;
        int steps = Math.min((int) (distance / SPACING), MAX_STEPS_PER_TICK);
        double fromX = xs[last], fromY = ys[last], fromZ = zs[last];
        for (int i = 1; i <= steps; i++) {
            double t = i == steps ? 1 : i * SPACING / distance;
            push(fromX + dx * t, fromY + dy * t, fromZ + dz * t, now, false);
        }
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || count < 1 || px.length < count + 1) return;
        long now = System.currentTimeMillis();
        float time = (now - start) / 1000f;
        double keep = lifetime.get() * 1000;
        float strength = opacity.getFloat();

        int n = 0;
        for (int i = 0; i < count; i++) {
            int index = (head + i) % xs.length;
            px[n] = xs[index];
            py[n] = ys[index];
            pz[n] = zs[index];
            pb[n] = breaks[index];
            float age = (float) Math.clamp(1 - (now - times[index]) / keep, 0, 1);
            pc[n] = Float.floatToRawIntBits(age * age * (3 - 2 * age));
            n++;
        }
        Vec3 feet = mc.player.getPosition(event.partialTicks);
        double fx = feet.x, fy = feet.y + height.get(), fz = feet.z;
        int newest = n - 1;
        double ddx = fx - px[newest], ddy = fy - py[newest], ddz = fz - pz[newest];
        if (ddx * ddx + ddy * ddy + ddz * ddz > 1.0e-4 && ddx * ddx + ddy * ddy + ddz * ddz < BREAK_DISTANCE * BREAK_DISTANCE) {
            px[n] = fx;
            py[n] = fy;
            pz[n] = fz;
            pb[n] = false;
            pc[n] = Float.floatToRawIntBits(1f);
            n++;
        }
        if (n < 2) return;

        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        for (int i = 0; i < n; i++) {
            float alpha = Float.intBitsToFloat(pc[i]);
            alpha *= ease(Math.min(1f, (i + 1) / (float) TAIL_POINTS));
            if (firstPerson) alpha *= ease(Math.min(1f, (n - 1 - i) / (float) TAIL_POINTS));
            int base = ColorFx.color(style, color, color2, 1 - i / (float) Math.max(1, n - 1), time);
            pc[i] = Color.withAlpha(base, Math.clamp(alpha * strength, 0, 1));
        }

        World3D.Mesh mesh = event.world.mesh(throughWalls.isEnabled() ? World3D.Layer.GLOW_XRAY : World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        sides(n, camera.x, camera.y, camera.z, width.get() / 2 * 1.25);
        boolean halo = glow.isEnabled();
        for (int i = 0; i + 1 < n; i++) {
            if (pb[i + 1]) continue;
            int a = pc[i], b = pc[i + 1];
            if (Color.alpha(a) == 0 && Color.alpha(b) == 0) continue;
            strip(mesh, i, i + 1, a, b);
            if (halo) {
                glowStrip(mesh, i, i + 1, Color.withAlpha(a, Color.alpha(a) / 255f * 0.22f), Color.withAlpha(b, Color.alpha(b) / 255f * 0.22f));
            }
        }
        mesh.submit();
    }

    private static float ease(float t) {
        return t * t * (3 - 2 * t);
    }

    private void sides(int n, double camX, double camY, double camZ, double half) {
        double lastX = 0, lastY = 0, lastZ = 0;
        for (int i = 0; i < n; i++) {
            int before = i > 0 && !pb[i] ? i - 1 : i;
            int after = i + 1 < n && !pb[i + 1] ? i + 1 : i;
            double tx = px[after] - px[before], ty = py[after] - py[before], tz = pz[after] - pz[before];
            double vx = camX - px[i], vy = camY - py[i], vz = camZ - pz[i];
            double cx = ty * vz - tz * vy, cy = tz * vx - tx * vz, cz = tx * vy - ty * vx;
            double length = Math.sqrt(cx * cx + cy * cy + cz * cz);
            if (length < 1.0e-9) {
                cx = lastX;
                cy = lastY;
                cz = lastZ;
            } else {
                double scale = half / length;
                cx *= scale;
                cy *= scale;
                cz *= scale;
                if (cx * lastX + cy * lastY + cz * lastZ < 0) {
                    cx = -cx;
                    cy = -cy;
                    cz = -cz;
                }
            }
            sx[i] = cx;
            sy[i] = cy;
            sz[i] = cz;
            lastX = cx;
            lastY = cy;
            lastZ = cz;
        }
    }

    private void strip(World3D.Mesh mesh, int i, int j, int a, int b) {
        int clearA = Color.withAlpha(a, 0), clearB = Color.withAlpha(b, 0);
        double ix = sx[i] * 0.45, iy = sy[i] * 0.45, iz = sz[i] * 0.45;
        double jx = sx[j] * 0.45, jy = sy[j] * 0.45, jz = sz[j] * 0.45;
        mesh.quad(px[i] - ix, py[i] - iy, pz[i] - iz, a, px[j] - jx, py[j] - jy, pz[j] - jz, b,
            px[j] + jx, py[j] + jy, pz[j] + jz, b, px[i] + ix, py[i] + iy, pz[i] + iz, a);
        mesh.quad(px[i] + ix, py[i] + iy, pz[i] + iz, a, px[j] + jx, py[j] + jy, pz[j] + jz, b,
            px[j] + sx[j], py[j] + sy[j], pz[j] + sz[j], clearB, px[i] + sx[i], py[i] + sy[i], pz[i] + sz[i], clearA);
        mesh.quad(px[i] - sx[i], py[i] - sy[i], pz[i] - sz[i], clearA, px[j] - sx[j], py[j] - sy[j], pz[j] - sz[j], clearB,
            px[j] - jx, py[j] - jy, pz[j] - jz, b, px[i] - ix, py[i] - iy, pz[i] - iz, a);
    }

    private void glowStrip(World3D.Mesh mesh, int i, int j, int a, int b) {
        int clearA = Color.withAlpha(a, 0), clearB = Color.withAlpha(b, 0);
        double ix = sx[i] * 4, iy = sy[i] * 4, iz = sz[i] * 4;
        double jx = sx[j] * 4, jy = sy[j] * 4, jz = sz[j] * 4;
        mesh.quad(px[i], py[i], pz[i], a, px[j], py[j], pz[j], b,
            px[j] + jx, py[j] + jy, pz[j] + jz, clearB, px[i] + ix, py[i] + iy, pz[i] + iz, clearA);
        mesh.quad(px[i] - ix, py[i] - iy, pz[i] - iz, clearA, px[j] - jx, py[j] - jy, pz[j] - jz, clearB,
            px[j], py[j], pz[j], b, px[i], py[i], pz[i], a);
    }
}
