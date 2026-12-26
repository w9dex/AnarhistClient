package dev.features.pizza.legitbot;

import dev.boot.Ruhtles;
import dev.core.event.game.TickEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.Projector;
import dev.gfx.canvas.Renderer2D;
import dev.features.pizza.logic.CherryAim;
import dev.features.pizza.logic.CherryPlayers;
import dev.features.pizza.logic.CherryPredict;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class AimBot extends Module {
    private final ModeSetting mode = add(new ModeSetting("Mode",
        "Legit pulls your crosshair, Silent sends the look at the enemy to the server and leaves your screen alone", "Legit", List.of("Legit", "Silent"))
        .visibleWhen(() -> !this.rage));
    private final dev.core.module.setting.MultiModeSetting points = add(new dev.core.module.setting.MultiModeSetting("Points",
        "Where it may aim, the one nearest to the crosshair that can be seen is taken", List.of("Head", "Neck", "Chest", "Stomach", "Legs"), "Head"));
    private final NumberSetting fov = add(new NumberSetting("FOV", "How far from the crosshair an enemy may be, degrees", 8, 1, 45, 0.5)
        .visibleWhen(() -> !this.rage));
    private final NumberSetting speed = add(new NumberSetting("Speed", "How quickly the crosshair follows", 4, 0.5, 20, 0.5)
        .visibleWhen(() -> !this.rage && this.mode.is("Legit")));
    private final NumberSetting hitChance = add(new NumberSetting("Hit Chance", "How many of the clicks are aimed, in percent", 100, 1, 100, 1)
        .visibleWhen(() -> this.silentMode()));
    private final ModeSetting hitChanceMode = add(new ModeSetting("Hit Chance Mode",
        "Random skips a share of the clicks, Calculated waits until enough simulated bullets of your spread would hit", "Random", List.of("Random", "Calculated"))
        .visibleWhen(() -> this.silentMode()));
    private final NumberSetting hitChanceRays = add(new NumberSetting("Hit Chance Rays", "How many bullets are simulated for the calculated hit chance", 64, 16, 128, 1)
        .visibleWhen(() -> this.silentMode() && this.hitChanceMode.is("Calculated")));
    private final BooleanSetting multipoint = add(new BooleanSetting("Multipoint",
        "Tries several points across the body at each height and takes the one deepest inside it for your spread", false)
        .visibleWhen(() -> this.silentMode()));
    private final NumberSetting pointScale = add(new NumberSetting("Point Scale", "How far toward the body's edges the extra points go, 1 is the edge", 0.6, 0, 1, 0.05)
        .visibleWhen(() -> this.silentMode() && this.multipoint.isEnabled()));
    private final BooleanSetting smartLead = add(new BooleanSetting("Smart Lead",
        "Leads by half your ping, plus one tick in silent (look then click), instead of Predict and the lag settings", false));
    private final NumberSetting range = add(new NumberSetting("Range", "Blocks", 60, 5, 200, 5));
    private final NumberSetting predict = add(new NumberSetting("Predict", "How many ticks ahead of the enemy's movement to aim", 1, 0, 6, 0.5)
        .visibleWhen(() -> !this.smartLeadOn()));
    private final BooleanSetting lagComp = add(new BooleanSetting("Lag Compensation",
        "Aims further ahead by your ping: what you see is old, the server sees the enemy where it went since", true)
        .visibleWhen(() -> !this.smartLeadOn()));
    private final NumberSetting lagScale = add(new NumberSetting("Lag Scale", "How much of half your ping to lead by, 1 is all of it", 1, 0, 2, 0.05)
        .visibleWhen(() -> this.lagComp.isEnabled() && !this.smartLeadOn()));
    private final NumberSetting interp = add(new NumberSetting("Interp Delay", "How late the game shows enemy moves, ms, added to the lead", 50, 0, 150, 5)
        .visibleWhen(() -> this.lagComp.isEnabled() && !this.smartLeadOn()));
    private final NumberSetting maxLag = add(new NumberSetting("Max Lag", "The most the lag lead may be, ms", 200, 50, 400, 10)
        .visibleWhen(() -> this.lagComp.isEnabled() && !this.smartLeadOn()));
    private final BooleanSetting onShoot = add(new BooleanSetting("While Shooting", "Only while a mouse button is held", true)
        .visibleWhen(() -> !this.rage));
    private final BooleanSetting walls = add(new BooleanSetting("Through Walls", "Also aim at enemies behind blocks", false));
    private final BooleanSetting preferVisible = add(new BooleanSetting("Prefer Visible", "An enemy in the open is taken before one behind a wall, even if farther from the crosshair", true)
        .visibleWhen(() -> this.rage));
    private final BooleanSetting peek = add(new BooleanSetting("Peek Predict",
        "An enemy behind a corner who walks out is aimed at already where he will show up", true));
    private final NumberSetting peekTicks = add(new NumberSetting("Peek Ticks", "How many ticks ahead you and he are played to see him come out", 3, 1, 6, 1)
        .visibleWhen(this.peek::isEnabled));
    private final BooleanSetting drawFov = add(new BooleanSetting("Draw FOV", "A circle of the field of view around the crosshair", true)
        .visibleWhen(() -> !this.rage));
    private final BooleanSetting drawPoint = add(new BooleanSetting("Draw Point", "A dot where it aims, with the prediction", true));
    private final BooleanSetting drawLook = add(new BooleanSetting("Draw Look", "A glowing mark where the look the server gets points right now, apart from the aim dot", true)
        .visibleWhen(() -> this.silentMode()));
    private final ColorSetting lookColor = add(new ColorSetting("Look Color", "", 0xFFFF3B5C).visibleWhen(() -> this.silentMode() && this.drawLook.isEnabled()));
    private final ModeSetting style = add(new dev.core.module.setting.ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow", "Russia", dev.gfx.world.ColorFx.STYLES).visibleWhen(() -> this.drawFov.isEnabled() || this.drawPoint.isEnabled()));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFFFFF).visibleWhen(() -> (this.drawFov.isEnabled() || this.drawPoint.isEnabled())
        && (style.is("Static") || style.is("Gradient"))));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFF7A5CFF).visibleWhen(() -> (this.drawFov.isEnabled() || this.drawPoint.isEnabled())
        && style.is("Gradient")));

    private int drawColor() {
        return dev.gfx.world.ColorFx.color(style, color, color2, 0, (System.currentTimeMillis() % 1000000L) / 1000f);
    }

    private Aim tickAim;
    private long lastFrame;
    private boolean aimThisClick = true;

    protected boolean rage;

    public AimBot() {
        this("AimBot", "Pulls the crosshair to the nearest visible enemy, with prediction", Category.LEGITBOT, false);
    }

    protected AimBot(String name, String description, Category category, boolean rage) {
        super(name, description, category);
        this.rage = rage;
    }

    protected boolean silentMode() {
        return rage || mode.is("Silent");
    }

    private boolean smartLeadOn() {
        return smartLead.isEnabled();
    }

    @Override
    protected void onDisable() {
        tickAim = null;
        waitingShot = false;
    }

    private static net.minecraft.world.phys.AABB hitBox(CherryPlayers.Rig rig) {
        if (dev.features.misc.CherryDebug.owns(rig.root)) return rig.box();
        if (rig.hitbox != null) return rig.hitbox.getBoundingBox();
        return rig.box();
    }

    private double calculatedChance(Aim target) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return 0;
        float[] look = CherryAim.angles(target.point());
        return dev.features.pizza.logic.CherrySpread.hitChance(player.getEyePosition(), look[0], Mth.clamp(look[1], -90, 90),
            hitBox(target.rig()).move(target.shift()), dev.features.pizza.logic.CherrySpread.current(), hitChanceRays.get().intValue());
    }

    private boolean ready(Aim target) {
        if (!dev.features.pizza.ragebot.AutoScope.canShoot()) return false;
        return !hitChanceMode.is("Calculated") || calculatedChance(target) >= hitChance.get();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        tickAim = mc.player == null || mc.gui.screen() != null ? null : current();
        if (tickAim != null && tickAim.peek()) AutoStop.prepare(4);
    }

    private static AimBot enabledModule() {
        AimBot module = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(AimBot.class);
        return module != null && module.isEnabled() ? module : null;
    }

    public static boolean hasTarget() {
        AimBot module = enabledModule();
        if (module != null && module.tickAim != null) return true;
        return rageHasTarget();
    }

    public static boolean silentHasTarget() {
        AimBot module = silentModule();
        return module != null && module.tickAim != null && !module.tickAim.peek();
    }

    public static boolean rageHasTarget() {
        AimBot rage = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(dev.features.pizza.ragebot.RageBot.class);
        return rage != null && rage.isEnabled() && rage.tickAim != null && !rage.tickAim.peek();
    }

    private static boolean shooting(Minecraft mc) {
        return mc.options.keyAttack.isDown() || mc.options.keyUse.isDown();
    }

    private double lagTicks() {
        if (!lagComp.isEnabled()) return 0;
        return CherryPredict.lagTicks(lagScale.get(), interp.get(), maxLag.get());
    }

    private static double height(String point) {
        return switch (point) {
            case "Neck" -> 0.92;
            case "Chest" -> 0.72;
            case "Stomach" -> 0.55;
            case "Legs" -> 0.28;
            default -> 1.12;
        };
    }

    private record Aim(CherryPlayers.Rig rig, Vec3 point, boolean peek, Vec3 shift) {
    }

    private Vec3 multipoint(CherryPlayers.Rig rig, Vec3 center, Vec3 shift, double spread) {
        LocalPlayer player = Minecraft.getInstance().player;
        Vec3 eye = player.getEyePosition();
        net.minecraft.world.phys.AABB box = hitBox(rig).move(shift);
        double half = Math.min(box.getXsize(), box.getZsize()) / 2 * pointScale.get();
        Vec3 forward = new Vec3(center.x - eye.x, 0, center.z - eye.z);
        forward = forward.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : forward.normalize();
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        Vec3[] grid = { center, center.add(right.scale(half)), center.subtract(right.scale(half)),
            center.subtract(forward.scale(half)), center.add(forward.scale(half)) };
        Vec3 best = null;
        double bestScore = -Double.MAX_VALUE;
        float bestAngle = Float.MAX_VALUE;
        for (Vec3 p : grid) {
            if (!walls.isEnabled() && !CherryAim.shootable(p, Wallbang.allowed())) continue;
            double margin = Math.min(Math.min(Math.min(p.x - box.minX, box.maxX - p.x), Math.min(p.z - box.minZ, box.maxZ - p.z)),
                Math.min(p.y - box.minY, box.maxY - p.y));
            double radius = dev.features.pizza.logic.CherrySpread.radiusAt(p.distanceTo(eye), spread);
            double score = margin / Math.max(radius, 1e-3);
            float angle = CherryAim.angleTo(p);
            if (score > bestScore + 1e-6 || (Math.abs(score - bestScore) <= 1e-6 && angle < bestAngle)) {
                bestScore = score;
                bestAngle = angle;
                best = p;
            }
        }
        return best;
    }

    private Aim current() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return null;
        Aim best = null;
        float bestAngle = rage ? 1000 : fov.getFloat();
        double baseLead = predict.get() + lagTicks();
        int clickTick = silentMode() ? 1 : 0;
        if (smartLeadOn()) baseLead = clickTick + Math.min(CherryPredict.ping() / 2, maxLag.get()) / 50.0;
        double spread = multipoint.isEnabled() && silentMode() ? dev.features.pizza.logic.CherrySpread.current() : 0;
        for (CherryPlayers.Rig rig : CherryPlayers.get().rigs()) {
            if (!rig.alive || rig.teammate) continue;
            double lead = smartLeadOn() && dev.features.misc.CherryDebug.owns(rig.root) ? clickTick : baseLead;
            Vec3 shift = CherryPredict.lead(rig, Vec3.ZERO, lead);
            for (String name : points.modes) {
                if (!points.isEnabled(name)) continue;
                Vec3 at = rig.feet.add(0, rig.top * height(name), 0).add(shift);
                Vec3 center = at;
                if (at.distanceTo(player.getEyePosition()) > range.get()) continue;
                boolean open = walls.isEnabled() || CherryAim.shootable(at, Wallbang.allowed());
                if (multipoint.isEnabled() && silentMode()) {
                    Vec3 picked = multipoint(rig, at, shift, spread);
                    if (picked != null) {
                        at = picked;
                        open = true;
                    }
                }
                float angle = CherryAim.angleTo(at);
                if (rage && preferVisible.isEnabled() && !CherryAim.visible(at)) angle += 360;
                if (angle >= bestAngle) continue;
                boolean peeking = false;
                if (!open) {
                    if (!peek.isEnabled()) continue;
                    CherryPredict.Peek out = CherryPredict.peek(rig, center, peekTicks.get().intValue());
                    if (out == null) continue;
                    if (!silentMode()) at = out.point();
                    peeking = true;
                }
                bestAngle = angle;
                best = new Aim(rig, at, peeking, shift);
            }
        }
        return best;
    }

    @EventHandler
    private void onFrame(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.05f);
        lastFrame = now;
        if (player == null || mc.gui.screen() != null) return;

        Renderer2D r = event.renderer;
        if (drawFov.isEnabled() && !rage) {
            double half = Math.toRadians(mc.options.fov().get() / 2.0);
            float radius = (float) (Math.tan(Math.toRadians(fov.get())) / Math.tan(half) * r.height() / 2);
            r.circleOutline(r.width() / 2, r.height() / 2, radius, 1, Color.withAlpha(drawColor(), 0.35f));
        }

        Aim target = current();
        if (target == null) return;
        Vec3 aim = target.point();
        if (drawPoint.isEnabled()) {
            float[] screen = Projector.toScreen(aim);
            if (screen != null) {
                r.circle(screen[0], screen[1], 2.5f, Color.withAlpha(0xFF000000, 0.6f));
                r.circle(screen[0], screen[1], 1.6f, drawColor());
            }
        }
        if (silentMode()) return;
        if (onShoot.isEnabled() && !shooting(mc)) return;
        float[] to = CherryAim.angles(aim);
        float follow = 1 - (float) Math.exp(-delta * speed.getFloat());
        player.setYRot(player.getYRot() + Mth.wrapDegrees(to[0] - player.getYRot()) * follow);
        player.setXRot(Mth.clamp(player.getXRot() + (to[1] - player.getXRot()) * follow, -90, 90));
    }

    private boolean pendingPress;

    @EventHandler
    private void onClick(dev.core.event.game.MouseButtonEvent event) {
        if (rage || !mode.is("Silent") || event.button != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT
            || event.action != dev.core.event.game.KeyAction.Press) return;
        aimThisClick = hitChanceMode.is("Calculated") || Math.random() * 100 < hitChance.get();
        Minecraft mc = Minecraft.getInstance();
        Aim target = aimThisClick && mc.gui.screen() == null ? current() : null;
        if (target == null || target.peek() || mc.player == null) return;
        silent(CherryAim.angles(target.point()));
        event.setCancelled(true);
        if (ready(target)) pendingPress = true;
        else waitingShot = true;
    }

    private boolean waitingShot;

    @EventHandler
    private void onRelease(dev.core.event.game.MouseButtonEvent event) {
        if (event.button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && event.action == dev.core.event.game.KeyAction.Release)
            waitingShot = false;
    }

    @EventHandler
    private void onSilentTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (pendingPress) {
            pendingPress = false;
            var attack = mc.options.keyAttack;
            attack.setDown(true);
            net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.getKey(attack.saveString()));
        }
        if (!rage && waitingShot && mode.is("Silent")) dev.features.pizza.ragebot.AutoScope.request(this);
        if (waitingShot) {
            Aim target = mode.is("Silent") && mc.player != null && mc.gui.screen() == null ? current() : null;
            if (target == null || target.peek()) {
                waitingShot = false;
            } else {
                silent(CherryAim.angles(target.point()));
                if (ready(target)) {
                    waitingShot = false;
                    pendingPress = true;
                }
            }
            return;
        }
        if (!silentMode() || mc.player == null || mc.gui.screen() != null || !mc.options.keyAttack.isDown() || !aimThisClick) return;
        Aim target = current();
        if (target != null && !target.peek()) silent(CherryAim.angles(target.point()));
    }

    private static AimBot silentModule() {
        AimBot module = Ruhtles.MODULES.get(AimBot.class);
        return module != null && module.isEnabled() && module.mode.is("Silent") ? module : null;
    }

    public static boolean silentReady() {
        AimBot module = silentModule();
        if (module == null || Minecraft.getInstance().gui.screen() != null) return false;
        Aim target = module.current();
        return target != null && !target.peek();
    }

    public static void silentShot() {
        AimBot module = silentModule();
        if (module == null || Minecraft.getInstance().player == null) return;
        Aim target = module.current();
        if (target == null || target.peek()) return;
        module.aimThisClick = true;
        silent(CherryAim.angles(target.point()));
    }

    private static void silent(float[] look) {
        new dev.game.rotation.RotationRequest(new dev.game.rotation.Rotation(look[0], Mth.clamp(look[1], -90, 90)))
            .priority(80)
            .silent(true)
            .moveFix(dev.game.rotation.MoveFix.FREE)
            .gcd(true)
            .speed(180)
            .timeout(2)
            .submit();
    }

    private boolean ragePrimed;
    private boolean ragePressed;

    @EventHandler
    private void onRageTick(TickEvent.Pre event) {
        if (!rage) return;
        Minecraft mc = Minecraft.getInstance();
        if (ragePressed) {
            mc.options.keyAttack.setDown(false);
            ragePressed = false;
        }
        if (mc.player == null || mc.gui.screen() != null) {
            ragePrimed = false;
            return;
        }
        Aim target = tickAim;
        if (target != null && !target.peek()) dev.features.pizza.ragebot.AutoScope.request(this);
        if (target == null || target.peek()) {
            ragePrimed = false;
            return;
        }
        if (!AutoStop.canShoot()) return;
        if (!ragePrimed) {
            aimThisClick = hitChanceMode.is("Calculated") || Math.random() * 100 < hitChance.get();
            if (aimThisClick) silent(CherryAim.angles(target.point()));
            if (aimThisClick && !ready(target)) return;
            ragePrimed = true;
            return;
        }
        ragePrimed = false;
        if (hitChanceMode.is("Calculated") && !ready(target)) {
            silent(CherryAim.angles(target.point()));
            return;
        }
        var attack = mc.options.keyAttack;
        attack.setDown(true);
        net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.getKey(attack.saveString()));
        ragePressed = true;
    }

    private final long lookStart = System.currentTimeMillis();

    @EventHandler
    private void onWorldLook(dev.core.event.render.WorldRenderEvent event) {
        if (!drawLook.isEnabled() || !silentMode()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        dev.game.rotation.RotationProcess process = dev.game.rotation.RotationProcess.get();
        dev.game.rotation.Rotation look = process.isSilent() ? process.getServerRotation()
            : new dev.game.rotation.Rotation(player.getYRot(), player.getXRot());
        Vec3 eyes = player.getEyePosition(event.partialTicks);
        Vec3 end = eyes.add(Vec3.directionFromRotation(look.pitch(), look.yaw()).scale(range.get()));
        net.minecraft.world.phys.HitResult hit = mc.level.clip(new net.minecraft.world.level.ClipContext(eyes, end,
            net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
        Vec3 at = hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? end : hit.getLocation();

        float time = (System.currentTimeMillis() - lookStart) / 1000f;
        float pulse = (float) (0.8 + 0.2 * Math.sin(time * 6));
        int c = lookColor.getColor();
        Vec3 camera = event.world.camera();
        Vec3 normal;
        if (hit instanceof net.minecraft.world.phys.BlockHitResult block && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            normal = Vec3.atLowerCornerOf(block.getDirection().getUnitVec3i());
        } else {
            normal = eyes.subtract(at).normalize();
        }
        Vec3 axisA = Math.abs(normal.y) > 0.9 ? new Vec3(1, 0, 0) : normal.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 axisB = normal.cross(axisA).normalize();
        Vec3 center = at.add(normal.scale(0.01));
        double half = Math.max(0.08, center.distanceTo(camera) * 0.012) * pulse;
        Vec3 p1 = center.add(axisA.scale(half)).add(axisB.scale(half));
        Vec3 p2 = center.add(axisA.scale(-half)).add(axisB.scale(half));
        Vec3 p3 = center.add(axisA.scale(-half)).add(axisB.scale(-half));
        Vec3 p4 = center.add(axisA.scale(half)).add(axisB.scale(-half));
        dev.gfx.world.World3D.Mesh light = event.world.mesh(dev.gfx.world.World3D.Layer.GLOW_XRAY);
        int fill = Color.withAlpha(c, 0.28f);
        light.quad(p1, fill, p2, fill, p3, fill, p4, fill);
        int edge = Color.withAlpha(Color.lerp(c, 0xFFFFFFFF, 0.3f), 0.95f);
        double width = half * 0.18;
        dev.gfx.world.JapanFx.streak(light, camera, p1, p2, width, edge, edge);
        dev.gfx.world.JapanFx.streak(light, camera, p2, p3, width, edge, edge);
        dev.gfx.world.JapanFx.streak(light, camera, p3, p4, width, edge, edge);
        dev.gfx.world.JapanFx.streak(light, camera, p4, p1, width, edge, edge);
        light.submit();
    }
}
