package dev.features.visuals;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.Settings;
import baritone.api.behavior.IPathingBehavior;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalComposite;
import baritone.api.pathing.goals.GoalGetToBlock;
import baritone.api.pathing.goals.GoalInverted;
import baritone.api.pathing.goals.GoalTwoBlocks;
import baritone.api.pathing.goals.GoalXZ;
import baritone.api.pathing.goals.GoalYLevel;
import baritone.api.pathing.path.IPathExecutor;
import baritone.api.utils.interfaces.IGoalRenderPos;
import dev.core.event.bus.EventHandler;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.lib.Color;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.List;

/** Ported from Britva: replaces Baritone's own path/goal rendering with themed glowing ribbons. */
public class StyleBaritone extends Module {
    private final ModeSetting lineStyle = add(new ModeSetting("Line", "Solid or dashed path line", "Solid", List.of("Solid", "Dashed")));
    private final ModeSetting glowStyle = add(new ModeSetting("Glow Style", "How the halo around the path looks", "Wave", List.of("Soft", "Neon", "Wave", "Pulse")));
    private final ModeSetting ribbonForm = add(new ModeSetting("Ribbon Form", "Ribbon width breathes or stays constant", "Pulsing", List.of("Pulsing", "Constant")));
    private final BooleanSetting path = add(new BooleanSetting("Current Path", "Draw the path being walked", true));
    private final BooleanSetting nextPath = add(new BooleanSetting("Next Segment", "Draw the already planned next segment", true));
    private final BooleanSetting goal = add(new BooleanSetting("Goal", "Draw the goal cage", true));
    private final BooleanSetting actions = add(new BooleanSetting("Action Blocks", "Blocks to break, place and walk into", true));
    private final BooleanSetting calculation = add(new BooleanSetting("Path Calculation", "Best path so far while Baritone is still searching", false));
    private final BooleanSetting animation = add(new BooleanSetting("Animation", "Moving glow and goal frames", true));
    private final BooleanSetting glow = add(new BooleanSetting("Glow", "Soft halo around the line", true));
    private final BooleanSetting throughWalls = add(new BooleanSetting("Through Walls", "Visible through blocks", false));

    private static final double RANGE = 256, SPEED = 0.35;
    private static final int MAX_SEGMENTS = 6000;

    private Boolean savedPath, savedGoal, savedBoxes;
    private boolean missing;
    private int budget;

    public StyleBaritone() {
        super("StyleBaritone", "Styled look for Baritone's path, goals and actions", Category.RENDER);
        glowStyle.visibleWhen(glow::isEnabled);
    }

    @Override
    protected void onEnable() {
        missing = false;
        try {
            Bridge.enable(this);
        } catch (LinkageError | RuntimeException e) {
            missing = true;
        }
    }

    @Override
    protected void onDisable() {
        try {
            if (savedPath != null) Bridge.disable(this);
        } catch (LinkageError | RuntimeException ignored) {
        }
        savedPath = savedGoal = savedBoxes = null;
    }

    @EventHandler
    private void onWorld(WorldRenderEvent event) {
        if (missing || Minecraft.getInstance().player == null || Minecraft.getInstance().level == null) return;
        try {
            Bridge.render(this, event);
        } catch (LinkageError e) {
            missing = true;
        } catch (RuntimeException ignored) {
        }
    }

    private int color(int fixed, double t) {
        return fixed != -1 ? fixed : Theme.accentAt((float) t, 1);
    }

    private void addPositions(World3D.Mesh mesh, Vec3 camera, List<? extends BlockPos> positions, int start, int fixed,
                              float alpha, boolean dashed, double phase, int limit) {
        int end = Math.min(positions.size() - 1, start + limit);
        for (int i = start; i < end; i++) {
            Vec3 from = foot(positions.get(i)), to = foot(positions.get(i + 1));
            if (from.distanceToSqr(camera) > RANGE * RANGE) continue;
            float fade = Math.max(0.15f, 1f - (i - start) / 192f);
            Vec3 entry = to, exit = to;
            if (i + 2 < positions.size()) {
                Vec3 nx = foot(positions.get(i + 2));
                entry = cornerEntry(from, to, nx);
                exit = cornerExit(from, to, nx);
            }
            if (i > 0) from = cornerExit(foot(positions.get(i - 1)), from, to);
            int c = color(fixed, i * 0.04);
            line(mesh, camera, from, entry, c, alpha * fade, dashed, phase);
            if (entry.distanceToSqr(exit) > 1e-8) {
                Vec3 last = entry;
                for (int step = 1; step <= 8; step++) {
                    double t = step / 8D, u = 1 - t;
                    Vec3 point = entry.scale(u * u).add(to.scale(2 * u * t)).add(exit.scale(t * t));
                    line(mesh, camera, last, point, c, alpha * fade, dashed, phase);
                    last = point;
                }
            }
        }
    }

    private static Vec3 foot(BlockPos pos) {
        return Vec3.atBottomCenterOf(pos).add(0, 0.06, 0);
    }

    private static Vec3 cornerEntry(Vec3 a, Vec3 b, Vec3 c) {
        double r = Math.min(0.35, Math.min(a.distanceTo(b), b.distanceTo(c)) / 2);
        return b.subtract(b.subtract(a).normalize().scale(r));
    }

    private static Vec3 cornerExit(Vec3 a, Vec3 b, Vec3 c) {
        double r = Math.min(0.35, Math.min(a.distanceTo(b), b.distanceTo(c)) / 2);
        return b.add(c.subtract(b).normalize().scale(r));
    }

    private void addBoxes(World3D.Mesh mesh, Vec3 camera, Collection<?> positions, int color) {
        int count = 0;
        for (Object o : positions) {
            if (!(o instanceof BlockPos pos) || ++count > 4) break;
            for (int axis = 0; axis < 3; axis++) for (int a = 0; a < 2; a++) for (int b = 0; b < 2; b++) {
                double[] p = {pos.getX() + .03, pos.getY() + .03, pos.getZ() + .03};
                p[(axis + 1) % 3] += a * .94;
                p[(axis + 2) % 3] += b * .94;
                Vec3 from = new Vec3(p[0], p[1], p[2]);
                p[axis] += .94;
                edge(mesh, camera, from, new Vec3(p[0], p[1], p[2]), color, 0.65f, 0);
            }
        }
    }

    private void frame(World3D.Mesh mesh, Vec3 camera, double x0, double x1, double z0, double z1, double y, int c, double phase) {
        Vec3 a = new Vec3(x0, y, z0), b = new Vec3(x1, y, z0), cc = new Vec3(x1, y, z1), d = new Vec3(x0, y, z1);
        edge(mesh, camera, a, b, c, .95f, phase);
        edge(mesh, camera, b, cc, c, .95f, phase);
        edge(mesh, camera, cc, d, c, .95f, phase);
        edge(mesh, camera, d, a, c, .95f, phase);
    }

    private void edge(World3D.Mesh mesh, Vec3 camera, Vec3 from, Vec3 to, int c, float alpha, double phase) {
        line(mesh, camera, from, to, c, alpha, false, phase);
    }

    /** Splits a line into short pieces so width/halo can vary along it (dashes skip every other piece). */
    private void line(World3D.Mesh mesh, Vec3 camera, Vec3 from, Vec3 to, int c, float alpha, boolean dashed, double phase) {
        double len = from.distanceTo(to);
        if (len < 1e-6) return;
        int steps = Math.max(1, Math.min(96, (int) Math.ceil(len / .22)));
        for (int i = 0; i < steps && budget-- > 0; i++) {
            Vec3 a = from.lerp(to, (double) i / steps), b = from.lerp(to, (double) (i + 1) / steps);
            if (dashed) {
                Vec3 mid = a.add(b).scale(0.5);
                double s = (mid.x + mid.y + mid.z) * 1.6 - phase * 4;
                if (Math.floorMod((long) Math.floor(s), 2L) == 1) continue;
            }
            segment(mesh, camera, a, b, c, alpha, phase);
        }
    }

    private void segment(World3D.Mesh mesh, Vec3 camera, Vec3 a, Vec3 b, int c, float alpha, double phase) {
        Vec3 mid = a.add(b).scale(0.5);
        double dist = camera.distanceTo(mid);
        double wave = Math.sin((mid.x + mid.z) * 0.9 + mid.y * 0.5 - phase * 6);
        double body = ribbonForm.is("Constant") ? 1 : 0.8 + 0.35 * Math.max(0, wave);
        double core = 4 * Math.max(.008, Math.min(.035, dist * .0012)) * body;
        if (glow.isEnabled()) {
            double halo = Math.max(.09, Math.min(.42, dist * .009)) * 1.6 * body;
            float glowAlpha = switch (glowStyle.get()) {
                case "Soft" -> 0.35f;
                case "Neon" -> 0.7f;
                case "Pulse" -> (float) (0.3 + 0.35 * (0.5 + 0.5 * Math.sin(phase * 8)));
                default -> (float) (0.3 + 0.3 * (0.5 + 0.5 * wave));
            };
            if (glowStyle.is("Neon")) halo *= 0.6;
            JapanFx.streak(mesh, camera, a, b, halo * 2, Color.withAlpha(c, alpha * glowAlpha * 0.6f), Color.withAlpha(c, alpha * glowAlpha * 0.6f));
        }
        int bodyColor = Color.withAlpha(c, alpha * 0.85f);
        JapanFx.streak(mesh, camera, a, b, core * 2, bodyColor, bodyColor);
        int hi = Color.withAlpha(mix(c, 0xFFFFFF, 0.85f), alpha);
        JapanFx.streak(mesh, camera, a, b, core * 0.35, hi, hi);
    }

    private static int mix(int a, int b, float t) {
        int r = (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int g = (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int bl = (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return Color.rgb(r, g, bl);
    }

    /** All Baritone types live here so the module class loads even without Baritone. */
    private static final class Bridge {
        static void enable(StyleBaritone self) {
            Settings s = BaritoneAPI.getSettings();
            self.savedPath = s.renderPath.value;
            self.savedGoal = s.renderGoal.value;
            self.savedBoxes = s.renderSelectionBoxes.value;
            hideNative(s);
        }

        static void disable(StyleBaritone self) {
            Settings s = BaritoneAPI.getSettings();
            s.renderPath.value = self.savedPath;
            s.renderGoal.value = self.savedGoal;
            s.renderSelectionBoxes.value = self.savedBoxes;
        }

        static void hideNative(Settings s) {
            s.renderPath.value = false;
            s.renderGoal.value = false;
            s.renderSelectionBoxes.value = false;
        }

        static void render(StyleBaritone self, WorldRenderEvent event) {
            Settings settings = BaritoneAPI.getSettings();
            hideNative(settings);
            IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
            if (baritone == null) return;
            IPathingBehavior behavior = baritone.getPathingBehavior();
            World3D.Mesh mesh = event.world.mesh(self.throughWalls.isEnabled() ? World3D.Layer.GLOW_XRAY : World3D.Layer.GLOW);
            Vec3 camera = event.world.camera();
            double phase = self.animation.isEnabled() ? (System.nanoTime() / 1_000_000L % 3_600_000L) / 1000D * SPEED : 0;
            self.budget = MAX_SEGMENTS;
            boolean dashed = self.lineStyle.is("Dashed");
            IPathExecutor current = behavior.getCurrent();
            BlockPos feet = Minecraft.getInstance().player.blockPosition();
            var level = Minecraft.getInstance().level;
            if (self.goal.isEnabled()) addGoal(self, mesh, camera, behavior.getGoal(), feet, -1, phase, 0, level.getMinY(), level.getMaxY(), settings);
            if (self.path.isEnabled() && current != null && current.getPath() != null)
                self.addPositions(mesh, camera, current.getPath().positions(), Math.max(0, current.getPosition() - 1), -1, 0.95f, dashed, phase, 96);
            IPathExecutor next = behavior.getNext();
            if (self.nextPath.isEnabled() && next != null && next.getPath() != null)
                self.addPositions(mesh, camera, next.getPath().positions(), Math.max(0, next.getPosition() - 1), -1, 0.4f, dashed, phase, 48);
            if (self.calculation.isEnabled()) behavior.getInProgress().ifPresent(search -> search.bestPathSoFar().ifPresent(p ->
                self.addPositions(mesh, camera, p.positions(), 0, 0xFFFFC875, 0.25f, true, phase, 24)));
            if (self.actions.isEnabled() && current != null) {
                self.addBoxes(mesh, camera, reflectSet(current, "toBreak"), 0xFFF78181);
                self.addBoxes(mesh, camera, reflectSet(current, "toPlace"), 0xFF69DCA8);
                self.addBoxes(mesh, camera, reflectSet(current, "toWalkInto"), 0xFFF0CC7A);
            }
            mesh.submit();
        }

        /** toBreak/toPlace/toWalkInto are on the obfuscated PathExecutor; they may not survive obfuscation. */
        static Collection<?> reflectSet(Object executor, String name) {
            try {
                Object value = executor.getClass().getMethod(name).invoke(executor);
                return value instanceof Collection<?> c ? c : List.of();
            } catch (ReflectiveOperationException | RuntimeException e) {
                return List.of();
            }
        }

        static void addGoal(StyleBaritone self, World3D.Mesh mesh, Vec3 camera, Goal g, BlockPos feet, int fixed, double phase, int depth,
                             int minY, int maxY, Settings settings) {
            if (g == null || depth > 8 || self.budget <= 0) return;
            if (g instanceof GoalComposite composite) {
                int count = 0;
                for (Goal child : composite.goals()) {
                    if (++count > 16) break;
                    addGoal(self, mesh, camera, child, feet, fixed, phase, depth + 1, minY, maxY, settings);
                }
                return;
            }
            if (g instanceof GoalInverted inverted) {
                addGoal(self, mesh, camera, inverted.origin, feet, 0xFFF78181, phase, depth + 1, minY, maxY, settings);
                return;
            }
            BlockPos pos = g instanceof IGoalRenderPos located ? located.getGoalPos()
                : g instanceof GoalXZ xz ? new BlockPos(xz.getX(), feet.getY(), xz.getZ())
                : g instanceof GoalYLevel yl ? new BlockPos(feet.getX(), yl.level, feet.getZ()) : null;
            if (pos == null) return;
            double x0 = pos.getX() + .002, x1 = pos.getX() + .998, z0 = pos.getZ() + .002, z1 = pos.getZ() + .998;
            double y0 = pos.getY(), y1 = y0 + 2, amplitude = .999;
            if (g instanceof GoalGetToBlock || g instanceof GoalTwoBlocks) { y1 = y0 + 1; amplitude = .499; }
            if (g instanceof GoalXZ) { y0 = Math.max(minY, camera.y - RANGE); y1 = Math.min(maxY, camera.y + RANGE); }
            if (g instanceof GoalYLevel) {
                double size = Math.max(1, Math.min(16, settings.yLevelBoxSize.value));
                x0 = feet.getX() + .5 - size; x1 = feet.getX() + .5 + size;
                z0 = feet.getZ() + .5 - size; z1 = feet.getZ() + .5 + size;
            }
            int c = self.color(fixed, 0);
            for (double x : new double[]{x0, x1}) for (double z : new double[]{z0, z1})
                self.edge(mesh, camera, new Vec3(x, y0, z), new Vec3(x, y1, z), c, 0.85f, phase);
            double cy = (y0 + y1) / 2;
            double travel = (self.animation.isEnabled() ? Math.cos(phase * Math.PI) : 1) * Math.min(amplitude, (y1 - y0) / 2);
            self.frame(mesh, camera, x0, x1, z0, z1, cy + travel, c, phase);
            self.frame(mesh, camera, x0, x1, z0, z1, cy - travel, c, phase);
        }

    }
}
