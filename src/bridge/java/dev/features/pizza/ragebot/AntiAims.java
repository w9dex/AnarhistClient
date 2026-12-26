package dev.features.pizza.ragebot;

import dev.core.event.game.KeyAction;
import dev.core.event.game.KeyEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.KeybindSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.rotation.MoveFix;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationRequest;
import dev.features.pizza.logic.CherryPlayers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class AntiAims extends Module {
    private final ModeSetting pitch = add(new ModeSetting("Pitch", "Where the sent look points up and down",
        "Down", List.of("None", "Down", "Up", "Zero", "Jitter", "Random")));
    private final ModeSetting yaw = add(new ModeSetting("Yaw", "Where the sent look faces. Backward: away from the camera. At targets: the back to whoever can shoot you now (an enemy that sees you, the nearest one first), else to the nearest enemy. Spin: turns round. Jitter: flicks from side to side. Sideways: side on, the inverter flips it",
        "At targets", List.of("None", "Backward", "At targets", "Spin", "Jitter", "Sideways", "Random")));
    private final NumberSetting offset = add(new NumberSetting("Yaw offset", "Added to the yaw, degrees", 0, -180, 180, 1));
    private final NumberSetting jitterRange = add(new NumberSetting("Jitter range", "How far the jitter flicks, half to each side", 60, 0, 180, 1)
        .visibleWhen(() -> yaw.is("Jitter") || yaw.is("At targets") || yaw.is("Backward")));
    private final BooleanSetting jitterOn = add(new BooleanSetting("Add jitter", "A side to side flick on top of Backward and At targets", false)
        .visibleWhen(() -> yaw.is("At targets") || yaw.is("Backward")));
    private final NumberSetting spinSpeed = add(new NumberSetting("Spin speed", "Degrees a tick", 40, 5, 180, 5).visibleWhen(() -> yaw.is("Spin")));
    private final KeybindSetting inverter = add(new KeybindSetting("Inverter", "Flips the side of Sideways and the jitter", KeybindSetting.NONE));
    private final BooleanSetting offOnAttack = add(new BooleanSetting("Off on attack", "No anti-aim while the attack key is held, so your own shots go where you look", true));
    private final ModeSetting moveFix = add(new ModeSetting("Move fix", "Free: the keys are picked for the sent look so you walk where the camera looks, evened out over ticks. Off: the keys stay as pressed, for servers that do not check movement against the look",
        "Free", List.of("Off", "Free")));
    private final BooleanSetting offOnUse = add(new BooleanSetting("Off on use", "No anti-aim while the use key is held (scope, plant, defuse)", true));

    private boolean flip;
    private boolean inverted;
    private float spin;

    public AntiAims() {
        super("AntiAims", "CherryPizza: real anti-aims, the look the server gets turns away while the camera stays yours", Category.RAGEBOT);
    }

    @Override
    protected void onEnable() {
        spin = 0;
    }

    @EventHandler
    private void onKey(KeyEvent event) {
        if (event.action == KeyAction.Press && Minecraft.getInstance().gui.screen() == null && inverter.matches(event.key)) inverted = !inverted;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !CherryPlayers.active()) return;
        if (offOnAttack.isEnabled() && mc.options.keyAttack.isDown()) return;
        if (offOnUse.isEnabled() && mc.options.keyUse.isDown()) return;
        if (mc.gui.screen() != null) return;

        flip = !flip;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        float camera = player.getYRot();
        float side = inverted ? -1 : 1;
        float half = jitterRange.getFloat() / 2;
        float jitter = (flip ? half : -half) * side;

        float y = switch (yaw.get()) {
            case "Backward" -> camera + 180 + (jitterOn.isEnabled() ? jitter : 0);
            case "At targets" -> atTargets(player, camera) + 180 + (jitterOn.isEnabled() ? jitter : 0);
            case "Spin" -> camera + (spin = (spin + spinSpeed.getFloat()) % 360);
            case "Jitter" -> camera + 180 + jitter;
            case "Sideways" -> camera + 90 * side;
            case "Random" -> camera + r.nextFloat() * 360;
            default -> camera;
        } + offset.getFloat();

        float p = switch (pitch.get()) {
            case "Down" -> 89;
            case "Up" -> -89;
            case "Zero" -> 0;
            case "Jitter" -> flip ? 89 : -89;
            case "Random" -> -89 + r.nextFloat() * 178;
            default -> player.getXRot();
        };

        if (yaw.is("None") && pitch.is("None") && offset.get() == 0) return;
        new RotationRequest(new Rotation(Mth.wrapDegrees(y), Mth.clamp(p, -90, 90)))
            .priority(10)
            .silent(true)
            .moveFix(moveFix.is("Free") ? MoveFix.FREE : MoveFix.OFF)
            .gcd(true)
            .speed(180)
            .timeout(2)
            .returnSpeed(1.0f)
            .submit();
    }

    private static float atTargets(LocalPlayer player, float camera) {
        Vec3 eyes = player.getEyePosition();
        double bestSeen = Double.MAX_VALUE, bestAny = Double.MAX_VALUE;
        Float seenYaw = null, anyYaw = null;
        for (CherryPlayers.Rig rig : CherryPlayers.get().rigs()) {
            if (!rig.alive || rig.teammate || rig.corpse) continue;
            double dx = rig.feet.x - eyes.x, dz = rig.feet.z - eyes.z;
            double d = dx * dx + dz * dz;
            float toward = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90);
            if (d < bestAny) {
                bestAny = d;
                anyYaw = toward;
            }
            if (d < bestSeen && sees(player, eyes, rig.feet.add(0, Math.max(1.2, rig.top), 0))) {
                bestSeen = d;
                seenYaw = toward;
            }
        }
        return seenYaw != null ? seenYaw : anyYaw != null ? anyYaw : camera;
    }

    private static boolean sees(LocalPlayer player, Vec3 from, Vec3 to) {
        return player.level().clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
            net.minecraft.world.level.ClipContext.Fluid.NONE, player)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }
}
