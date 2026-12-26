package dev.features.visuals.hit;

import dev.features.visuals.esp.Glow;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.ColorFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public class DeathAnimation extends Module {
    private static final int MAX_PARTICLES = 9000;
    private static final float PER_PIXEL = 0.11f;

    private final MultiModeSetting who = add(new MultiModeSetting("Show On", "Whose deaths fall apart", List.of("Players", "Mobs", "Self"), "Players", "Mobs"));
    private final ModeSetting mode = add(new ModeSetting("Mode", "Decay: drifts apart. Dissolve: from the feet up. Explode: bursts out. Soul: spirals into the sky. Ash: crumbles down",
        "Decay", List.of("Decay", "Dissolve", "Explode", "Soul", "Ash")));
    private final NumberSetting duration = add(new NumberSetting("Duration", "How long it lasts, in milliseconds", 2200, 600, 6000, 50));
    private final NumberSetting density = add(new NumberSetting("Density", "How many particles", 1, 0.3, 3, 0.05));
    private final NumberSetting size = add(new NumberSetting("Size", "How big the particles are", 1, 0.4, 3, 0.05));
    private final NumberSetting hold = add(new NumberSetting("Hold", "How long the shape of the body holds before it falls apart", 0.15, 0, 0.6, 0.01));
    private final NumberSetting power = add(new NumberSetting("Power", "How far the particles fly", 1, 0.2, 3, 0.05).visibleWhen(() -> !mode.is("Ash")));
    private final ModeSetting style = add(new ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow", "Russia", ColorFx.STYLES));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFF5AA8).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFF7A5CFF).visibleWhen(() -> style.is("Gradient")));
    private final BooleanSetting glow = add(new BooleanSetting("Glow", "A soft glow around every particle", true));
    private final BooleanSetting hideBody = add(new BooleanSetting("Hide Body", "The dead body is not drawn, only its particles", true));
    private final BooleanSetting throughWalls = add(new BooleanSetting("Through Walls", "The particles are seen through walls", false));

    private record Dot(Vector3f pos, Vector3f vel, float heightFrac, float phase, float size) {
    }

    private record Death(List<Dot> dots, Vec3 origin, float height, long born, int id) {
    }

    private record Box(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        float faces() {
            float dx = maxX - minX, dy = maxY - minY, dz = maxZ - minZ;
            return dx * dy + dy * dz + dx * dz;
        }

        Vector3f point(float a, float b, float c) {
            return new Vector3f(minX + (maxX - minX) * a, minY + (maxY - minY) * b, minZ + (maxZ - minZ) * c);
        }
    }

    private static volatile DeathAnimation instance;
    private final Random random = new Random();
    private final List<Death> deaths = new ArrayList<>();
    private final Set<Integer> captured = new HashSet<>();
    private final Set<Integer> skipped = new HashSet<>();
    private final long start = System.currentTimeMillis();

    public DeathAnimation() {
        super("DeathAnimation", "Whatever dies falls apart into glowing particles", Category.RENDER);
        instance = this;
    }

    @Override
    protected void onDisable() {
        deaths.clear();
        captured.clear();
        skipped.clear();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        onDisable();
    }

    public static boolean hideEntity(Entity entity) {
        DeathAnimation module = instance;
        return module != null && module.isEnabled() && module.hideBody.isEnabled()
            && entity instanceof LivingEntity && module.captured.contains(entity.getId());
    }

    private boolean wanted(LivingEntity entity) {
        if (entity instanceof ArmorStand) return false;
        if (entity == Minecraft.getInstance().player) return who.isEnabled("Self");
        return entity instanceof Player ? who.isEnabled("Players") : who.isEnabled("Mobs");
    }

    private void scan(ClientLevel level, float partialTicks) {
        captured.removeIf(id -> !(level.getEntity(id) instanceof LivingEntity living) || !living.isDeadOrDying());
        skipped.removeIf(id -> !(level.getEntity(id) instanceof LivingEntity living) || !living.isDeadOrDying());
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !living.isDeadOrDying()) continue;
            int id = living.getId();
            if (captured.contains(id) || skipped.contains(id) || !wanted(living)) continue;
            if (living.deathTime <= 3 && spawn(living, partialTicks)) captured.add(id);
            else skipped.add(id);
        }
    }

    private static List<Box> body(LivingEntity entity) {
        float w = Math.max(0.2f, entity.getBbWidth());
        float h = Math.max(0.3f, entity.getBbHeight());
        List<Box> boxes = new ArrayList<>();
        if (entity instanceof Player || h > w * 1.6f) {
            float half = w / 2;
            float depth = w / 4;
            float legs = h * 0.375f;
            float shoulders = h * 0.75f;
            float arm = w * 0.42f;
            float head = Math.min(h * 0.14f, w * 0.45f);
            boxes.add(new Box(-half, 0, -depth, 0, legs, depth));
            boxes.add(new Box(0, 0, -depth, half, legs, depth));
            boxes.add(new Box(-half, legs, -depth, half, shoulders, depth));
            boxes.add(new Box(-half - arm, legs, -depth, -half, shoulders, depth));
            boxes.add(new Box(half, legs, -depth, half + arm, shoulders, depth));
            boxes.add(new Box(-head, shoulders, -head, head, Math.min(h, shoulders + head * 2), head));
        } else {
            boxes.add(new Box(-w / 2, 0, -w / 2, w / 2, h, w / 2));
        }
        return boxes;
    }

    private boolean spawn(LivingEntity entity, float partialTicks) {
        Vec3 origin = entity.getPosition(partialTicks);
        float height = Math.max(0.3f, entity.getBbHeight());
        float yaw = (float) Math.toRadians(-entity.yBodyRot);
        float cos = (float) Math.cos(yaw);
        float sin = (float) Math.sin(yaw);
        Vector3f center = new Vector3f(0, height * 0.5f, 0);
        float perArea = PER_PIXEL * 256 * density.getFloat();
        List<Box> boxes = body(entity);
        float planned = 0;
        for (Box box : boxes) planned += Math.max(3, 2 * box.faces() * perArea);
        float scale = Math.min(1, MAX_PARTICLES / Math.max(1, planned));
        List<Dot> dots = new ArrayList<>();
        for (Box box : boxes) {
            float dx = box.maxX - box.minX, dy = box.maxY - box.minY, dz = box.maxZ - box.minZ;
            float faces = box.faces();
            int n = Math.max(1, Math.round(Math.max(3, 2 * faces * perArea) * scale));
            for (int i = 0; i < n; i++) {
                float a = random.nextFloat(), b = random.nextFloat();
                float r = random.nextFloat() * faces;
                float side = random.nextBoolean() ? 1 : 0;
                Vector3f pos;
                if (r < dx * dy) pos = box.point(a, b, side);
                else if (r < dx * dy + dy * dz) pos = box.point(side, a, b);
                else pos = box.point(a, side, b);
                pos.set(pos.x * cos + pos.z * sin, pos.y, -pos.x * sin + pos.z * cos);
                Vector3f out = new Vector3f(pos).sub(center);
                if (out.lengthSquared() < 1.0e-4f) out.set(random.nextFloat() - 0.5f, 0.2f, random.nextFloat() - 0.5f);
                out.normalize();
                Vector3f jitter = new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f).mul(0.6f);
                dots.add(new Dot(pos, out.add(jitter), Math.clamp(pos.y / height, 0, 1), random.nextFloat(), 0.7f + random.nextFloat() * 0.6f));
            }
        }
        deaths.add(new Death(dots, origin, height, System.currentTimeMillis(), entity.getId()));
        int total = 0;
        for (Death d : deaths) total += d.dots().size();
        while (total > MAX_PARTICLES && deaths.size() > 1) total -= deaths.removeFirst().dots().size();
        return !dots.isEmpty();
    }

    private int colorAt(float heightFrac, float phase, float t, int id) {
        float time = (System.currentTimeMillis() - start) / 1000f;
        if (style.is("Gradient")) {
            float k = Math.min(1, heightFrac * 0.8f + phase * 0.2f + t * 0.3f);
            return Color.lerp(Color.withAlpha(color.getColor(), 255), Color.withAlpha(color2.getColor(), 255), k);
        }
        return ColorFx.color(style, color, color2, heightFrac * 0.5f + id * 0.13f, time);
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        scan(level, event.partialTicks);
        long now = System.currentTimeMillis();
        float dur = duration.getFloat();
        deaths.removeIf(d -> now - d.born() > dur);
        if (deaths.isEmpty()) return;

        Camera view = Minecraft.getInstance().gameRenderer.mainCamera();
        Vector3fc left = view.leftVector();
        Vector3fc up = view.upVector();
        World3D.Mesh mesh = event.world.mesh(throughWalls.isEnabled() ? World3D.Layer.GLOW_XRAY : World3D.Layer.GLOW);
        String m = mode.get();
        float k = power.getFloat();
        float holdFrac = hold.getFloat();
        float baseSize = 0.028f * size.getFloat();
        float totalSec = dur / 1000f;
        Vector3f p = new Vector3f();
        for (Death d : deaths) {
            float t = Math.min(1, (now - d.born()) / dur);
            for (Dot dot : d.dots()) {
                float startAt = m.equals("Dissolve") ? holdFrac + (1 - holdFrac) * (dot.heightFrac() * 0.45f + dot.phase() * 0.08f) : holdFrac * (0.6f + dot.phase() * 0.4f);
                float lt = Math.max(0, (t - startAt) / Math.max(0.05f, 1 - startAt));
                float sec = lt * totalSec * (1 - startAt);
                position(m, dot, d, sec, lt, k, p);
                float alpha = t < startAt ? 1 : (float) Math.pow(1 - lt, 1.3);
                if (alpha <= 0.01f) continue;
                float twinkle = 0.75f + 0.25f * (float) Math.sin(now * 0.012 + dot.phase() * 40);
                int c = colorAt(dot.heightFrac(), dot.phase(), t, d.id());
                double sz = baseSize * dot.size() * (m.equals("Ash") ? 1 : 1 + lt * 0.4f);
                double x = d.origin().x + p.x, y = d.origin().y + p.y, z = d.origin().z + p.z;
                if (glow.isEnabled()) spark(mesh, left, up, x, y, z, sz * 3.2, Color.withAlpha(c, alpha * 0.22f * twinkle), GLOW_RING);
                spark(mesh, left, up, x, y, z, sz, Color.withAlpha(Color.lerp(c, 0xFFFFFFFF, 0.35f), alpha * twinkle), CORE_RING);
            }
        }
        mesh.submit();
    }

    private void position(String m, Dot dot, Death d, float sec, float lt, float k, Vector3f out) {
        Vector3f base = dot.pos(), v = dot.vel();
        switch (m) {
            case "Dissolve" -> {
                float drift = sec * sec * 0.9f;
                float wob = (float) Math.sin(sec * 3 + dot.phase() * 12) * 0.25f * lt;
                out.set(base.x + v.x * sec * 0.25f * k + wob, base.y + drift * k + sec * 0.4f, base.z + v.z * sec * 0.25f * k + wob * 0.6f);
            }
            case "Explode" -> {
                float speed = 4.5f * k;
                float y = base.y + (v.y * speed + 2.5f) * sec - 9.8f * sec * sec * 0.5f;
                out.set(base.x + v.x * speed * sec, Math.max(0.02f, y), base.z + v.z * speed * sec);
            }
            case "Soul" -> {
                float eased = 1 - (float) Math.pow(1 - lt, 2);
                float ang = eased * 6.5f + dot.phase() * 6.283f;
                float r = (0.15f + 0.35f * (1 - dot.heightFrac())) * (1 - eased * 0.6f) * k;
                float cx = base.x * (1 - eased), cz = base.z * (1 - eased);
                out.set(cx + (float) Math.cos(ang) * r * eased, base.y + eased * 2.8f * k + dot.heightFrac() * eased, cz + (float) Math.sin(ang) * r * eased);
            }
            case "Ash" -> {
                float fall = Math.min(base.y, 0.5f * 9.8f * sec * sec * (0.4f + dot.phase() * 0.6f));
                float spread = Math.min(1, fall / Math.max(0.1f, d.height())) * 0.5f;
                out.set(base.x + v.x * spread, Math.max(0.02f, base.y - fall), base.z + v.z * spread);
            }
            default -> {
                float travel = (1 - (float) Math.exp(-sec * 1.6f)) * 1.4f * k;
                float swirl = (float) Math.sin(sec * 2.5f + dot.phase() * 9) * 0.12f * lt;
                out.set(base.x + v.x * travel + swirl, base.y + v.y * travel * 0.6f + sec * 0.35f, base.z + v.z * travel - swirl);
            }
        }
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
