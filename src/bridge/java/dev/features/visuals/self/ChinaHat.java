package dev.features.visuals.self;

import dev.features.visuals.esp.Glow;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.gfx.world.ColorFx;
import dev.gfx.world.World3D;
import dev.game.rotation.RotationProcess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public class ChinaHat extends Module {
    private static final int SEGMENTS = 96;

    private final ModeSetting mode = add(new ModeSetting("Mode", "Standart: the glowing kasa. New Years: a Santa hat with a fur brim and a pompom that swings",
        "Standart", java.util.List.of("Standart", "New Years")));
    private final ModeSetting style = add(new ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow",
        "Russia", ColorFx.STYLES).visibleWhen(this::standart));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFB0CB).visibleWhen(() -> standart() && (style.is("Static") || style.is("Gradient"))));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFFFF0F5).visibleWhen(() -> standart() && style.is("Gradient")));
    private final NumberSetting radius = add(new NumberSetting("Radius", "How wide the hat is", 0.6, 0.3, 1.2, 0.05).visibleWhen(this::standart));
    private final NumberSetting height = add(new NumberSetting("Height", "How tall the cone is", 0.28, 0.1, 0.8, 0.02).visibleWhen(this::standart));
    private final NumberSetting opacity = add(new NumberSetting("Opacity", "", 0.7, 0.1, 1, 0.05).visibleWhen(this::standart));
    private final BooleanSetting outline = add(new BooleanSetting("Outline", "A clean line around the rim of the hat", true).visibleWhen(this::standart));
    private final ColorSetting outlineColor = add(new ColorSetting("Outline Color", "", 0xFFFFFFFF).visibleWhen(() -> standart() && outline.isEnabled()));
    private final NumberSetting outlineWidth = add(new NumberSetting("Outline Width", "How wide the line around the rim is", 0.035, 0.01, 0.15, 0.005).visibleWhen(() -> standart() && outline.isEnabled()));
    private final BooleanSetting glow = add(new BooleanSetting("Glow", "A glowing edge and a soft halo around it", true).visibleWhen(this::standart));
    private final BooleanSetting shimmer = add(new BooleanSetting("Shimmer", "A band of light runs around the hat", true).visibleWhen(this::standart));
    private final BooleanSetting others = add(new BooleanSetting("Others", "Hats on other players too", false));

    private final dev.features.visuals.newyear.PlayerHat santaHat = new dev.features.visuals.newyear.PlayerHat();

    private final long start = System.currentTimeMillis();

    private boolean standart() {
        return mode == null || mode.is("Standart");
    }

    public ChinaHat() {
        super("ChinaHat", "A glowing kasa or a Santa hat on your head", Category.RENDER);
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (mode.is("New Years")) {
            santaHat.render(event, others.isEnabled());
            return;
        }
        float time = (System.currentTimeMillis() - start) / 1000f;

        for (AbstractClientPlayer player : mc.level.players()) {
            boolean self = player == mc.player;
            if (!self && !others.isEnabled() && !dev.features.combat.FriendsModule.visualsFor(player)) continue;
            if (player.isInvisible() || player.isSpectator()) continue;
            if (self && mc.options.getCameraType().isFirstPerson()) continue;
            drawHat(event.world, player, self, event.partialTicks, time);
        }
    }

    private void drawHat(World3D world, Player player, boolean self, float partialTicks, float time) {
        Vec3 feet = player.getPosition(partialTicks);
        float yaw;
        float pitch;
        if (self && RotationProcess.get().isSilent()) {
            yaw = RotationProcess.get().getInterpolatedYaw(partialTicks);
            pitch = RotationProcess.get().getInterpolatedPitch(partialTicks);
        } else {
            yaw = player.getViewYRot(partialTicks);
            pitch = player.getViewXRot(partialTicks);
        }

        float scale = player.getScale();
        double modelPixel = 0.9375 / 16;
        double neckHeight = (player.isCrouching() ? 20.5 : 24) * modelPixel * scale;
        Vec3 neck = feet.add(0, neckHeight, 0);
        Vec3 forward = Vec3.directionFromRotation(pitch, yaw);
        Vec3 right = forward.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1.0e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(forward).normalize();
        if (player.isFallFlying() || player.getSwimAmount(partialTicks) > 0) {
            dev.gfx.world.BodyPose pose = dev.gfx.world.BodyPose.of(player, partialTicks);
            neck = pose.point(0, neckHeight / scale, 0);
            up = pose.up;
            forward = pose.forward;
            right = pose.right;
        }
        Vec3 base = neck.add(up.scale(7.6 * modelPixel * scale));
        double headSize = 1;
        {
            dev.gfx.world.BodyPose pose = dev.gfx.world.BodyPose.of(player, partialTicks);
            if (pose.character) {
                headSize = pose.headScale;
                base = pose.headTop.subtract(up.scale(0.4 * modelPixel * scale * headSize));
            }
        }

        float r = (float) (radius.getFloat() * scale * headSize);
        float h = height.getFloat() * scale;
        float alpha = opacity.getFloat();
        float spin = time * 0.35f;

        World3D.Mesh surface = world.mesh(World3D.Layer.SURFACE);
        World3D.Mesh light = world.mesh(World3D.Layer.GLOW);
        Vec3 apex = base.add(up.scale(h));
        int apexColor = ColorFx.withAlpha(ColorFx.shade(ColorFx.color(style, color, color2, 0, time), 1.2f), alpha);

        Vec3[] rim = new Vec3[SEGMENTS + 1];
        Vec3[] inner = new Vec3[SEGMENTS + 1];
        Vec3[] lip = new Vec3[SEGMENTS + 1];
        Vec3[] edge = new Vec3[SEGMENTS + 1];
        Vec3[] halo = new Vec3[SEGMENTS + 1];
        int[] rimColors = new int[SEGMENTS + 1];
        double outlineWidth = this.outlineWidth.get() * scale;
        for (int i = 0; i <= SEGMENTS; i++) {
            double angle = Math.PI * 2 * i / SEGMENTS + spin;
            Vec3 out = right.scale(Math.cos(angle)).add(forward.scale(Math.sin(angle)));
            rim[i] = base.add(out.scale(r));
            double along = outlineWidth / Math.max(r, 0.01);
            inner[i] = base.add(out.scale(r * (1 - along))).add(up.scale(h * along));
            lip[i] = rim[i].add(up.scale(-0.025 * scale));
            edge[i] = base.add(out.scale(r + 0.02)).add(up.scale(-0.012));
            halo[i] = base.add(out.scale(r + 0.22 * scale)).add(up.scale(-0.05 * scale));

            float position = (float) i / SEGMENTS;
            int base0 = ColorFx.color(style, color, color2, position, time);
            double facing = 0.5 + 0.5 * out.dot(new Vec3(0.3, 0, 0.6).normalize());
            float shade = (float) (0.72 + 0.38 * facing);
            if (shimmer.isEnabled()) {
                double band = Math.cos(angle - spin - time * 2.4);
                shade += (float) Math.pow(Math.max(0, band), 24) * 0.9f;
            }
            rimColors[i] = ColorFx.shade(base0, shade);
        }

        int line = ColorFx.withAlpha(outlineColor.getColor(), 1);
        int lineShade = ColorFx.withAlpha(ColorFx.shade(outlineColor.getColor(), 0.7f), 1);
        for (int i = 0; i < SEGMENTS; i++) {
            int a = ColorFx.withAlpha(rimColors[i], alpha);
            int b = ColorFx.withAlpha(rimColors[i + 1], alpha);
            if (outline.isEnabled()) {
                surface.triangle(apex, apexColor, inner[i], a, inner[i + 1], b);
                surface.quad(inner[i], line, inner[i + 1], line, rim[i + 1], line, rim[i], line);
                surface.quad(rim[i], line, rim[i + 1], line, lip[i + 1], lineShade, lip[i], lineShade);
            } else {
                surface.triangle(apex, apexColor, rim[i], a, rim[i + 1], b);
            }

            if (glow.isEnabled()) {
                int glowA = ColorFx.withAlpha(rimColors[i], 0.85f);
                int glowB = ColorFx.withAlpha(rimColors[i + 1], 0.85f);
                light.quad(lip[i], glowA, lip[i + 1], glowB, edge[i + 1], glowB, edge[i], glowA);
                int haloA = ColorFx.withAlpha(rimColors[i], 0.4f);
                int haloB = ColorFx.withAlpha(rimColors[i + 1], 0.4f);
                light.quad(edge[i], haloA, edge[i + 1], haloB, halo[i + 1], ColorFx.withAlpha(rimColors[i + 1], 0), halo[i], ColorFx.withAlpha(rimColors[i], 0));
            }
        }

        if (glow.isEnabled()) {
            float pulse = (float) (0.6 + 0.4 * Math.sin(time * 3));
            int tip = ColorFx.withAlpha(ColorFx.shade(apexColor, 1.3f), 0.8f * pulse);
            double s = 0.07 * scale;
            light.quad(apex.add(right.scale(-s)), tip, apex.add(up.scale(s)), 0, apex.add(right.scale(s)), tip, apex.add(up.scale(-s)), 0);
            light.quad(apex.add(forward.scale(-s)), tip, apex.add(up.scale(s)), 0, apex.add(forward.scale(s)), tip, apex.add(up.scale(-s)), 0);
        }

        surface.submit();
        light.submit();
    }
}
