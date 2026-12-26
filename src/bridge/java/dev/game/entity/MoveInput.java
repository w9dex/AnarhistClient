package dev.game.entity;

import net.minecraft.world.entity.player.Input;

public final class MoveInput {
    private static boolean forward;
    private static boolean shift;
    private static boolean jump;
    private static boolean sprint;
    private static boolean release;

    private MoveInput() {
    }

    public static void holdForward() {
        forward = true;
    }

    public static void holdShift() {
        shift = true;
    }

    public static void holdJump() {
        jump = true;
    }

    public static void holdSprint() {
        sprint = true;
    }

    public static void releaseAll() {
        release = true;
    }

    public static Input apply(Input keys) {
        Input result = keys;
        if (release) {
            result = Input.EMPTY;
        } else if (forward || shift || jump || sprint) {
            result = new Input(keys.forward() || forward, keys.backward(), keys.left(), keys.right(), keys.jump() || jump, keys.shift() || shift, keys.sprint() || sprint);
        }
        forward = shift = jump = sprint = release = false;
        return result;
    }
}
