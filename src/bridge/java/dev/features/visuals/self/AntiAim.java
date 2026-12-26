package dev.features.visuals.self;

import dev.boot.Ruhtles;
import dev.core.event.game.KeyAction;
import dev.core.event.game.KeyEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.KeybindSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class AntiAim extends Module {
    private final ModeSetting pitch = add(new ModeSetting("Pitch", "Where the head looks up and down", "Down", List.of("Disabled", "Down")));
    private final ModeSetting yaw = add(new ModeSetting("Yaw", "Where the head faces", "Backward", List.of("Forward", "Backward", "At target")));
    private final BooleanSetting yawJitter = add(new BooleanSetting("Yaw jitter", "The head flicks from side to side every tick", false));
    private final NumberSetting modifier = add(new NumberSetting("Modifier value", "How far the yaw jitter flicks, the head goes half of it to each side", 0, -180, 180, 1)
        .visibleWhen(this.yawJitter::isEnabled));
    private final KeybindSetting manualLeft = add(new KeybindSetting("Manual left", "The head turns to the left, press again to go back", KeybindSetting.NONE));
    private final KeybindSetting manualRight = add(new KeybindSetting("Manual right", "The head turns to the right, press again to go back", KeybindSetting.NONE));
    private final MultiModeSetting manualOptions = add(new MultiModeSetting("Manual options", "While a manual side is on",
        List.of("Disable jitters", "Freestand")));
    private final BooleanSetting bodyYaw = add(new BooleanSetting("Body yaw", "The body turns away from the head, the desync", true));
    private final MultiModeSetting bodyOptions = add(new MultiModeSetting("Body yaw options",
        "Jitter: the side flicks every tick. Random jitter: at random. Extended: further. Freestand: away from the nearest enemy",
        List.of("Jitter", "Random jitter", "Extended", "Freestand"), "Jitter").visibleWhen(this.bodyYaw::isEnabled));
    private final NumberSetting limit = add(new NumberSetting("Limit", "How far the body turns from the head, degrees", 60, 0, 60, 1)
        .visibleWhen(this.bodyYaw::isEnabled));
    private final KeybindSetting inverter = add(new KeybindSetting("Inverter", "Turns the body to the other side", KeybindSetting.NONE));
    private final ModeSetting legs = add(new ModeSetting("Leg movement", "Default: as they walk. Sliding: the legs stay still. Walking: always walking",
        "Default", List.of("Default", "Sliding", "Walking")));

    private boolean jitter;
    private boolean inverted;
    private int manual;

    public AntiAim() {
        super("AntiAim", "The Lambda anti-aim look on your own model in third person, only visual", Category.RENDER);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        jitter = !jitter;
    }

    @EventHandler
    private void onKey(KeyEvent event) {
        if (event.action != KeyAction.Press || Minecraft.getInstance().gui.screen() != null) return;
        if (manualLeft.matches(event.key)) manual = manual == 1 ? 0 : 1;
        else if (manualRight.matches(event.key)) manual = manual == 2 ? 0 : 2;
        else if (inverter.matches(event.key)) inverted = !inverted;
    }

    public static void apply(LivingEntityRenderState state) {
        AntiAim module = Ruhtles.MODULES.get(AntiAim.class);
        if (module == null || !module.isEnabled()) return;
        module.pose(state);
    }

    private void pose(LivingEntityRenderState state) {
        float view = state.bodyRot + state.yRot;
        Vec3 enemy = nearestEnemy();

        float head = switch (yaw.get()) {
            case "Backward" -> view + 180;
            case "At target" -> enemy == null ? view + 180 : yawTo(enemy) + 180;
            default -> view;
        };
        if (manual != 0) head = view + (manual == 1 ? -90 : 90);
        boolean jitters = manual == 0 || !manualOptions.isEnabled("Disable jitters");
        if (yawJitter.isEnabled() && jitters) head += (jitter ? -1 : 1) * modifier.getFloat() * 0.5f;

        float body = head;
        if (bodyYaw.isEnabled()) {
            boolean side = inverted;
            if (bodyOptions.isEnabled("Jitter") && jitters) side = jitter;
            if (bodyOptions.isEnabled("Random jitter") && jitters && Math.random() < 0.5) side = !side;
            boolean freestand = manual == 0 ? bodyOptions.isEnabled("Freestand") : manualOptions.isEnabled("Freestand");
            if (freestand && enemy != null) {
                side = Mth.wrapDegrees(yawTo(enemy) - head) > 0;
            }
            float angle = limit.getFloat() * (bodyOptions.isEnabled("Extended") ? 2 : 1);
            body = head + (side ? angle : -angle);
        }

        state.bodyRot = Mth.wrapDegrees(body);
        state.yRot = Mth.wrapDegrees(head - state.bodyRot);
        if (pitch.is("Down")) state.xRot = 89;
        if (state.isUpsideDown) {
            state.xRot *= -1;
            state.yRot *= -1;
        }
        switch (legs.get()) {
            case "Sliding" -> state.walkAnimationSpeed = 0;
            case "Walking" -> {
                if (state.walkAnimationSpeed > 0.05f) state.walkAnimationSpeed = 1;
            }
            default -> {
            }
        }
    }

    private static float yawTo(Vec3 at) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return 0;
        Vec3 d = at.subtract(player.position());
        return (float) Math.toDegrees(Math.atan2(-d.x, d.z));
    }

    private static Vec3 nearestEnemy() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer self = mc.player;
        if (self == null || mc.level == null) return null;
        Vec3 best = null;
        float bestAngle = 360;
        if (dev.features.pizza.logic.CherryPlayers.active()) {
            for (dev.features.pizza.logic.CherryPlayers.Rig rig : dev.features.pizza.logic.CherryPlayers.get().rigs()) {
                if (!rig.alive || rig.teammate) continue;
                float angle = Math.abs(Mth.wrapDegrees(yawTo(rig.feet) - self.getYRot()));
                if (angle < bestAngle) {
                    bestAngle = angle;
                    best = rig.feet;
                }
            }
            return best;
        }
        for (Player other : mc.level.players()) {
            if (other == self || !other.isAlive() || dev.game.entity.Friends.isFriend(other.getGameProfile().name())) continue;
            float angle = Math.abs(Mth.wrapDegrees(yawTo(other.position()) - self.getYRot()));
            if (angle < bestAngle) {
                bestAngle = angle;
                best = other.position();
            }
        }
        return best;
    }
}
