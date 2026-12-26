package dev.core.event.entity.player;

import dev.core.event.Cancellable;
import net.minecraft.world.phys.HitResult;

public class StartAttackEvent extends Cancellable {
    private static final StartAttackEvent INSTANCE = new StartAttackEvent();

    public HitResult hitResult;

    public static StartAttackEvent get(HitResult hitResult) {
        INSTANCE.setCancelled(false);
        INSTANCE.hitResult = hitResult;
        return INSTANCE;
    }
}
