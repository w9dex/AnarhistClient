package dev.gfx.world;

import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class BeeBus {
    public static final float LIFE = 8.6f;
    private static final int BEES = 4;
    private static int nextId = -2_000_000;

    public static boolean isFake(Entity entity) {
        return entity != null && entity.getId() <= -1_000_000;
    }

    public static boolean isEffect(Entity entity) {
        return isFake(entity) && !dev.features.misc.CherryDebug.owns(entity);
    }

    private static final class Run {
        final Vec3 at;
        final double height;
        final long start;
        final Vec3 spawn;
        final Vec3 hover;
        final Vec3 exit;
        final float yaw;
        final List<Bee> bees = new ArrayList<>();
        final double[] phase = new double[BEES];
        boolean beesOut;
        boolean beesGone;
        final Entity victim;
        boolean carrying;
        float bodyYaw;
        Entity carried;
        net.minecraft.world.entity.player.PlayerSkin skin;

        Run(Vec3 at, double height, Entity victim) {
            this.at = at;
            this.height = height;
            this.victim = victim;
            this.bodyYaw = victim == null ? 0 : victim.getYRot();
            this.skin = StandIn.skinOf(victim);
            this.start = System.currentTimeMillis();
            ThreadLocalRandom random = ThreadLocalRandom.current();
            double angle = random.nextDouble() * Math.PI * 2;
            Vec3 side = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            this.hover = at.add(side.scale(3.6)).add(0, 3.4, 0);
            Vec3 forward = new Vec3(-side.z, 0, side.x);
            this.spawn = hover.subtract(forward.scale(22)).add(0, 12, 0);
            this.exit = hover.add(forward.scale(36)).add(0, 18, 0);
            this.yaw = (float) Math.toDegrees(Math.atan2(-forward.x, forward.z));
            for (int i = 0; i < BEES; i++) phase[i] = i * Math.PI * 2 / BEES;
        }

        float seconds() {
            return (System.currentTimeMillis() - start) / 1000f;
        }

        Vec3 bus() {
            float s = seconds();
            if (s < 1.4f) {
                double t = s / 1.4;
                double eased = 1 - Math.pow(1 - t, 3);
                return spawn.add(hover.subtract(spawn).scale(eased));
            }
            if (s < 6.8f) return hover.add(0, Math.sin((s - 1.4) * 3) * 0.12, 0);
            double t = (s - 6.8) / (LIFE - 6.8);
            return hover.add(exit.subtract(hover).scale(t * t));
        }

        Vec3 door() {
            return bus().add(0, 0.9, 0);
        }
    }

    private final List<Run> runs = new ArrayList<>();

    public void start(Vec3 at, double height, Entity victim) {
        runs.add(new Run(at, height, victim));
    }

    public boolean isEmpty() {
        return runs.isEmpty();
    }

    public void clear() {
        for (Run run : runs) removeBees(run);
        runs.clear();
    }

    public void tick() {
        ClientLevel level = Minecraft.getInstance().level;
        for (Iterator<Run> it = runs.iterator(); it.hasNext(); ) {
            Run run = it.next();
            float s = run.seconds();
            if (s > LIFE || level == null) {
                removeBees(run);
                it.remove();
                continue;
            }
            if (run.carried == null && !run.beesGone && run.victim != null && level != null) {
                run.carried = StandIn.create(level, run.victim, run.skin, run.at, run.bodyYaw);
                if (run.carried != null) {
                    level.addEntity(run.carried);
                    run.carrying = true;
                }
            }
            if (run.carried != null) {
                Vec3 feet = soul(run, s).subtract(0, run.height * 0.5, 0);
                Vec3 from = run.carried.position();
                run.carried.xo = from.x;
                run.carried.yo = from.y;
                run.carried.zo = from.z;
                run.carried.setPos(feet.x, feet.y, feet.z);
                run.carried.setDeltaMovement(Vec3.ZERO);
                if (s > 4.8f && run.carried instanceof net.minecraft.world.entity.LivingEntity living) {
                    float yaw = run.bodyYaw + (float) Math.sin(s * 3) * 25;
                    living.setYRot(yaw);
                    living.yBodyRot = yaw;
                }
            }
            if (!run.beesOut && s > 1.2f) {
                run.beesOut = true;
                if (run.victim != null) run.carrying = true;
                for (int i = 0; i < BEES; i++) {
                    Bee bee = net.minecraft.world.entity.EntityTypes.BEE.create(level, EntitySpawnReason.LOAD);
                    if (bee == null) continue;
                    bee.setId(nextId--);
                    bee.setNoGravity(true);
                    bee.noPhysics = true;
                    bee.setSilent(true);
                    Vec3 door = run.door();
                    bee.setPos(door.x, door.y, door.z);
                    level.addEntity(bee);
                    run.bees.add(bee);
                }
            }
            if (!run.beesOut || run.beesGone) continue;
            if (s > 6.5f) {
                removeBees(run);
                run.beesGone = true;
                continue;
            }
            Vec3 soul = soul(run, s);
            for (int i = 0; i < run.bees.size(); i++) {
                Bee bee = run.bees.get(i);
                double angle = run.phase[i] + s * 5;
                double radius = s < 4.8f ? 0.9 : 0.55;
                Vec3 target = soul.add(0, run.carrying ? run.height * 0.55 : 0, 0).add(Math.cos(angle) * radius, Math.sin(s * 7 + i) * 0.15 + 0.3, Math.sin(angle) * radius);
                Vec3 from = bee.position();
                Vec3 next = s < 1.9f ? from.add(target.subtract(from).scale(0.35)) : target;
                Vec3 move = next.subtract(from);
                bee.xo = from.x;
                bee.yo = from.y;
                bee.zo = from.z;
                bee.setPos(next.x, next.y, next.z);
                bee.setDeltaMovement(Vec3.ZERO);
                if (move.horizontalDistanceSqr() > 1.0e-5) {
                    float yaw = (float) Math.toDegrees(Math.atan2(-move.x, move.z));
                    bee.setYRot(yaw);
                    bee.yBodyRot = yaw;
                    bee.yHeadRot = yaw;
                }
            }
        }
    }

    private static Vec3 soul(Run run, float s) {
        Vec3 body = run.at.add(0, run.height * 0.5, 0);
        if (s < 4.8f) return body;
        double t = Math.min(1, (s - 4.8) / 1.7);
        double eased = t * t * (3 - 2 * t);
        return body.add(run.door().subtract(body).scale(eased));
    }

    private static void removeBees(Run run) {
        ClientLevel level = Minecraft.getInstance().level;
        for (Entity bee : run.bees) {
            if (level != null) level.removeEntity(bee.getId(), Entity.RemovalReason.DISCARDED);
        }
        run.bees.clear();
        run.carrying = false;
        if (run.carried != null && level != null) level.removeEntity(run.carried.getId(), Entity.RemovalReason.DISCARDED);
        run.carried = null;
    }

    public void render(World3D world) {
        if (runs.isEmpty()) return;
        World3D.Mesh body = world.mesh(World3D.Layer.SURFACE);
        World3D.Mesh glow = world.mesh(World3D.Layer.GLOW);
        Vec3 camera = world.camera();
        for (Run run : runs) {
            float s = run.seconds();
            Vec3 at = run.bus();
            drawBus(body, at, run.yaw);
            boolean boosting = s < 1.4f || s > 6.8f;
            flames(glow, camera, at, run.yaw, boosting ? 1 : 0.35f, s);
            if (run.carrying && run.carried == null && s > 1.2f && s < 6.5f) drawBody(body, run, s);
            if (s > 1.6f && s < 6.5f && !run.carrying) {
                Vec3 soul = soul(run, s);
                float pulse = 0.8f + 0.2f * (float) Math.sin(s * 9);
                JapanFx.ring(glow, soul, 0.18 * pulse, 0.08, 0xCCBFE8FF, 24);
                Vec3[] axes = JapanFx.billboard(camera, soul);
                JapanFx.disc(glow, soul, axes[0], axes[1], 0.16 * pulse, 0xEEFFFFFF, 0x00BFE8FF, 14);
            }
        }
        body.submit();
        glow.submit();
    }

    private static final int PAINT = 0xFF4E6B2F;
    private static final int CREAM = 0xFF7E9A4E;
    private static final int LETTER = 0xFFF5F5F0;
    private static final int GLASS = 0xFF1C2833;
    private static final int TIRE = 0xFF151515;
    private static final int METAL = 0xFF8A9099;
    private static final int LIGHT = 0xFFFFE27A;

    private static void drawBus(World3D.Mesh mesh, Vec3 at, float yaw) {
        box(mesh, at, yaw, -0.95, 0.5, -2.2, 0.95, 1.35, 2.2, PAINT);
        box(mesh, at, yaw, -0.95, 1.35, -2.2, 0.95, 2.15, 2.0, CREAM);
        box(mesh, at, yaw, -0.9, 1.35, 2.0, 0.9, 2.05, 2.2, CREAM);
        box(mesh, at, yaw, -0.6, 0.95, 2.2, 0.6, 1.25, 2.24, CREAM);
        for (int i = 0; i < 4; i++) {
            double z0 = -1.9 + i * 0.95;
            box(mesh, at, yaw, -0.97, 1.5, z0, -0.95, 1.95, z0 + 0.75, GLASS);
            box(mesh, at, yaw, 0.95, 1.5, z0, 0.97, 1.95, z0 + 0.75, GLASS);
        }
        box(mesh, at, yaw, -0.8, 1.48, 2.2, -0.05, 1.97, 2.23, GLASS);
        box(mesh, at, yaw, 0.05, 1.48, 2.2, 0.8, 1.97, 2.23, GLASS);
        box(mesh, at, yaw, -0.6, 1.5, -2.23, 0.6, 1.95, -2.2, GLASS);
        box(mesh, at, yaw, -0.85, 0.75, 2.2, -0.55, 0.95, 2.26, LIGHT);
        box(mesh, at, yaw, 0.55, 0.75, 2.2, 0.85, 0.95, 2.26, LIGHT);
        box(mesh, at, yaw, -0.98, 0.45, 2.2, 0.98, 0.6, 2.32, METAL);
        box(mesh, at, yaw, -0.98, 0.45, -2.32, 0.98, 0.6, -2.2, METAL);
        for (double z : new double[] { -1.4, 1.4 }) {
            box(mesh, at, yaw, -1.0, 0.05, z - 0.32, -0.75, 0.65, z + 0.32, TIRE);
            box(mesh, at, yaw, 0.75, 0.05, z - 0.32, 1.0, 0.65, z + 0.32, TIRE);
            box(mesh, at, yaw, -1.02, 0.25, z - 0.12, -0.99, 0.45, z + 0.12, METAL);
            box(mesh, at, yaw, 0.99, 0.25, z - 0.12, 1.02, 0.45, z + 0.12, METAL);
        }
        letters(mesh, at, yaw);
        for (double x : new double[] { -0.5, 0.5 }) {
            box(mesh, at, yaw, x - 0.28, 0.7, -2.75, x + 0.28, 1.26, -2.2, METAL);
            box(mesh, at, yaw, x - 0.18, 0.8, -2.78, x + 0.18, 1.16, -2.74, 0xFF2A2A2A);
        }
    }

    private static final int SKIN = 0xFFC79A72;
    private static final int HAIR = 0xFF3B2A1E;
    private static final int SHIRT = 0xFF2BA7C9;
    private static final int TROUSERS = 0xFF3B3F9E;
    private static final int SHOES = 0xFF4A4A4A;

    private static void drawBody(World3D.Mesh mesh, Run run, float s) {
        double scale = run.height / 1.8;
        Vec3 feet = soul(run, s).subtract(0, run.height * 0.5, 0);
        float yaw = run.bodyYaw + (float) Math.sin(s * 3) * 20;
        double kick = Math.sin(s * 14) * 0.18 * scale;
        double k = scale;
        box(mesh, feet, yaw, -0.25 * k, 0, -0.12 * k + kick, -0.01 * k, 0.75 * k, 0.12 * k + kick, TROUSERS);
        box(mesh, feet, yaw, 0.01 * k, 0, -0.12 * k - kick, 0.25 * k, 0.75 * k, 0.12 * k - kick, TROUSERS);
        box(mesh, feet, yaw, -0.25 * k, 0, -0.12 * k + kick, -0.01 * k, 0.12 * k, 0.13 * k + kick, SHOES);
        box(mesh, feet, yaw, 0.01 * k, 0, -0.12 * k - kick, 0.25 * k, 0.12 * k, 0.13 * k - kick, SHOES);
        box(mesh, feet, yaw, -0.25 * k, 0.75 * k, -0.13 * k, 0.25 * k, 1.38 * k, 0.13 * k, SHIRT);
        double wave = Math.sin(s * 16) * 0.1 * k;
        box(mesh, feet, yaw, -0.49 * k, 1.05 * k + wave, -0.12 * k, -0.25 * k, 1.85 * k + wave, 0.12 * k, SHIRT);
        box(mesh, feet, yaw, 0.25 * k, 1.05 * k - wave, -0.12 * k, 0.49 * k, 1.85 * k - wave, 0.12 * k, SHIRT);
        box(mesh, feet, yaw, -0.49 * k, 1.7 * k + wave, -0.12 * k, -0.25 * k, 1.85 * k + wave, 0.12 * k, SKIN);
        box(mesh, feet, yaw, 0.25 * k, 1.7 * k - wave, -0.12 * k, 0.49 * k, 1.85 * k - wave, 0.12 * k, SKIN);
        box(mesh, feet, yaw, -0.25 * k, 1.38 * k, -0.25 * k, 0.25 * k, 1.8 * k, 0.25 * k, SKIN);
        box(mesh, feet, yaw, -0.26 * k, 1.7 * k, -0.26 * k, 0.26 * k, 1.82 * k, 0.26 * k, HAIR);
        box(mesh, feet, yaw, -0.17 * k, 1.56 * k, 0.25 * k, -0.07 * k, 1.62 * k, 0.26 * k, 0xFF2B2B8C);
        box(mesh, feet, yaw, 0.07 * k, 1.56 * k, 0.25 * k, 0.17 * k, 1.62 * k, 0.26 * k, 0xFF2B2B8C);
    }

    private static final String[][] TEXT = {
        { "11111", "00100", "00100", "00100", "00100", "00100", "00100" },
        { "10010", "10010", "10010", "10010", "10010", "11111", "00001" },
        { "10001", "10010", "10100", "11000", "10100", "10010", "10001" },
    };

    private static void letters(World3D.Mesh mesh, Vec3 at, float yaw) {
        double pixel = 0.09;
        double letterWidth = 5 * pixel, gap = 0.12;
        double total = TEXT.length * letterWidth + (TEXT.length - 1) * gap;
        double top = 1.3;
        for (int side = -1; side <= 1; side += 2) {
            double x0 = side > 0 ? 0.95 : -0.97, x1 = side > 0 ? 0.97 : -0.95;
            for (int l = 0; l < TEXT.length; l++) {
                for (int row = 0; row < 7; row++) {
                    for (int col = 0; col < 5; col++) {
                        if (TEXT[l][row].charAt(col) != '1') continue;
                        double along = l * (letterWidth + gap) + col * pixel;
                        double z = side > 0 ? -total / 2 + along : total / 2 - along - pixel;
                        double y = top - (row + 1) * pixel;
                        box(mesh, at, yaw, x0, y, z, x1, y + pixel, z + pixel, LETTER);
                    }
                }
            }
        }
    }

    private record Line(float from, float to, boolean bees, String text) {
    }

    private static final Line[] TALK = {
        new Line(1.9f, 3.0f, true, "\u0422\u044b \u043f\u0447\u0451\u043b\u043e\u043a \u0443\u0432\u0430\u0436\u0430\u0435\u0448\u044c?"),
        new Line(3.0f, 3.7f, false, "\u041d\u0435\u0442"),
        new Line(3.7f, 4.8f, true, "\u0417\u043d\u0430\u0447\u0438\u0442 \u0432 \u0448\u0442\u0443\u0440\u043c\u043e\u0432\u0438\u043a\u0438!"),
        new Line(4.8f, 6.5f, false, "\u041d\u0435\u0435\u0435\u0442, \u044f \u0441\u0442\u0443\u0434\u0435\u043d\u0442!"),
    };

    public void hud(dev.gfx.canvas.Renderer2D r, float tickDelta) {
        for (Run run : runs) {
            if (!run.carrying) continue;
            float s = run.seconds();
            for (Line line : TALK) {
                if (s < line.from() || s > line.to()) continue;
                double up = run.height * 0.5 + (line.bees() ? 1.3 : 0.35);
                float[] at = dev.gfx.world.Projector.toScreen(soul(run, s).add(0, up, 0));
                if (at == null) continue;
                bubble(r, at, line.text(), line.bees() ? 0xF2FFD54A : 0xF2FFFFFF, Math.min(1, (s - line.from()) / 0.18f),
                    line.bees() ? 0 : (float) Math.sin(s * 30) * 1.2f);
            }
        }
    }

    private static void bubble(dev.gfx.canvas.Renderer2D r, float[] at, String text, int color, float pop, float shake) {
        float size = 9;
        float w = dev.ui.kit.Theme.MEDIUM.width(text, size) + 14;
        float h = 18;
        float x = at[0] - w / 2 + shake, y = at[1] - h - 8;
        r.pushAlpha(pop);
        r.rect(x, y, w, h, 7, color);
        r.rect(at[0] - 3, y + h - 1, 6, 6, 1, color);
        r.text(dev.ui.kit.Theme.MEDIUM, text, x + 7, dev.ui.kit.Theme.textY(dev.ui.kit.Theme.MEDIUM, size, y + h / 2), size, 0xFF151515);
        r.popAlpha();
    }

    private static void flames(World3D.Mesh mesh, Vec3 camera, Vec3 at, float yaw, float power, float s) {
        for (double x : new double[] { -0.5, 0.5 }) {
            Vec3 nozzle = local(at, yaw, x, 0.98, -2.8);
            double flicker = 0.85 + 0.15 * Math.sin(s * 40 + x * 7);
            Vec3 tail = local(at, yaw, x, 0.98, -2.8 - (0.6 + 2.4 * power) * flicker);
            JapanFx.streak(mesh, camera, nozzle, tail, 0.26, 0xEEFFF2C0, 0x00FF5A1E);
            JapanFx.streak(mesh, camera, nozzle, local(at, yaw, x, 0.98, -2.8 - (0.4 + 1.4 * power) * flicker), 0.12, 0xFFFFFFFF, 0x00FFB347);
        }
    }

    private static Vec3 local(Vec3 at, float yaw, double x, double y, double z) {
        double r = Math.toRadians(yaw);
        double fx = -Math.sin(r), fz = Math.cos(r);
        double rx = -Math.cos(r), rz = -Math.sin(r);
        return new Vec3(at.x + rx * x + fx * z, at.y + y, at.z + rz * x + fz * z);
    }

    private static void box(World3D.Mesh mesh, Vec3 at, float yaw, double x0, double y0, double z0, double x1, double y1, double z1, int color) {
        Vec3 a = local(at, yaw, x0, y0, z0), b = local(at, yaw, x1, y0, z0), c = local(at, yaw, x1, y0, z1), d = local(at, yaw, x0, y0, z1);
        Vec3 e = local(at, yaw, x0, y1, z0), f = local(at, yaw, x1, y1, z0), g = local(at, yaw, x1, y1, z1), h = local(at, yaw, x0, y1, z1);
        int top = color, bottom = shade(color, 0.5f), sideA = shade(color, 0.8f), sideB = shade(color, 0.65f);
        mesh.quad(e, top, h, top, g, top, f, top);
        mesh.quad(a, bottom, b, bottom, c, bottom, d, bottom);
        mesh.quad(a, sideA, e, sideA, f, sideA, b, sideA);
        mesh.quad(d, sideA, c, sideA, g, sideA, h, sideA);
        mesh.quad(a, sideB, d, sideB, h, sideB, e, sideB);
        mesh.quad(b, sideB, f, sideB, g, sideB, c, sideB);
    }

    private static int shade(int color, float light) {
        return Color.rgba(Math.round(Color.red(color) * light), Math.round(Color.green(color) * light), Math.round(Color.blue(color) * light), Color.alpha(color));
    }
}
