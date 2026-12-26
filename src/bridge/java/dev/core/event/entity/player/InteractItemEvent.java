package dev.core.event.entity.player;

import dev.core.event.Cancellable;
import net.minecraft.world.InteractionHand;

public class InteractItemEvent extends Cancellable {
    private static final InteractItemEvent INSTANCE = new InteractItemEvent();

    public InteractionHand hand;

    public static InteractItemEvent get(InteractionHand hand) {
        INSTANCE.setCancelled(false);
        INSTANCE.hand = hand;
        return INSTANCE;
    }
}
