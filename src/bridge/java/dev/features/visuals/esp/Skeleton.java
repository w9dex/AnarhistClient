package dev.features.visuals.esp;

import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.BodyPose;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.game.entity.Friends;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class Skeleton extends Module {
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFFFFF));
    private final ColorSetting friendColor = add(new ColorSetting("Friend Color", "", 0xFF6CFF8A));
    private final NumberSetting width = add(new NumberSetting("Width", "", 1, 0.4, 3, 0.05));
    private final BooleanSetting joints = add(new BooleanSetting("Joints", "A soft light on every joint", true));
    private final BooleanSetting throughBody = add(new BooleanSetting("Through Body", "Draw the bones over the body and through walls", true));
    private final NumberSetting range = add(new NumberSetting("Range", "", 48, 8, 128, 4));

    public Skeleton() {
        super("Skeleton", "Glowing bone lines on players", Category.RENDER);
    }

    public void render(WorldRenderEvent event, java.util.function.Predicate<Entity> wants) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        World3D.Mesh light = event.world.mesh(throughBody.isEnabled() ? World3D.Layer.GLOW_XRAY : World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof Player player) || player.isInvisible() || player.isSpectator()) continue;
            boolean self = player == mc.player;
            if (!wants.test(player) || self && mc.options.getCameraType().isFirstPerson()) continue;
            if (!self && player.distanceTo(mc.player) > range.get()) continue;
            int c = !self && Friends.isFriend(player.getGameProfile().name()) ? friendColor.getColor() : color.getColor();
            draw(light, camera, BodyPose.of(player, event.partialTicks), Color.withAlpha(c, 255));
        }
        light.submit();
    }

    private void draw(World3D.Mesh light, Vec3 camera, BodyPose pose, int c) {
        double w = 0.022 * width.get();
        int soft = Color.multiplyAlpha(c, 0.25f);
        Vec3[][] bones = {
            { pose.headTop, pose.neck }, { pose.neck, pose.pelvis },
            { pose.leftShoulder, pose.rightShoulder }, { pose.leftShoulder, pose.leftHand }, { pose.rightShoulder, pose.rightHand },
            { pose.leftHip, pose.rightHip }, { pose.leftHip, pose.leftFoot }, { pose.rightHip, pose.rightFoot },
        };
        for (Vec3[] bone : bones) {
            JapanFx.streak(light, camera, bone[0], bone[1], w * 3.5, soft, soft);
            JapanFx.streak(light, camera, bone[0], bone[1], w, c, c);
        }
        if (!joints.isEnabled()) return;
        for (Vec3 joint : new Vec3[] { pose.neck, pose.pelvis, pose.leftShoulder, pose.rightShoulder, pose.leftHand, pose.rightHand, pose.leftFoot, pose.rightFoot }) {
            JapanFx.glow(light, camera, joint, w * 4, Color.multiplyAlpha(c, 0.5f));
        }
    }
}
