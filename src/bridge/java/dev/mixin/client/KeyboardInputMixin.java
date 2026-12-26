package dev.mixin.client;

import dev.game.rotation.RotationProcess;
import dev.features.combat.aura.SprintControl;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {
    @Inject(method = "tick", at = @At("RETURN"))
    private void onTick(CallbackInfo ci) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.input != (Object) this) return;

        Input corrected = RotationProcess.get().correctInput(player, dev.game.entity.MoveInput.apply(keyPresses));
        corrected = dev.features.movement.TargetStrafe.apply(player, corrected);

        SprintControl.Mode sprint = SprintControl.mode();
        SprintControl.clear();
        if (sprint == SprintControl.Mode.MOVE_STOP) {
            corrected = new Input(false, false, false, false, corrected.jump(), corrected.shift(), false);
        } else if (sprint == SprintControl.Mode.MOVE_ZERO) {
            corrected = new Input(false, false, false, false, corrected.jump(), corrected.shift(), corrected.sprint());
        } else if (sprint != SprintControl.Mode.NONE) {
            boolean forward = corrected.forward() && sprint != SprintControl.Mode.W_TAP;
            corrected = new Input(forward, corrected.backward(), corrected.left(), corrected.right(), corrected.jump(), corrected.shift(), false);
        }
        if (dev.features.player.FreeCam.capture(corrected) || dev.game.inventory.InventoryActions.frozen()) corrected = Input.EMPTY;
        else if (dev.features.pizza.legitbot.AutoStop.stopping()) corrected = dev.features.pizza.legitbot.AutoStop.sneaking()
            ? new Input(false, false, false, false, false, true, false) : Input.EMPTY;
        corrected = dev.features.pizza.ragebot.AutoStrafe.apply(corrected);
        corrected = dev.features.movement.NoFall.filterInput(corrected);
        if (corrected == keyPresses) return;

        keyPresses = corrected;
        moveVector = new Vec2(impulse(corrected.left(), corrected.right()), impulse(corrected.forward(), corrected.backward())).normalized();
    }

    private static float impulse(boolean positive, boolean negative) {
        return positive == negative ? 0 : positive ? 1 : -1;
    }
}
