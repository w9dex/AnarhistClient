package dev.mixin.bots;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** LocalPlayer only sends its position while it is the camera entity, so a background tick swaps the field. */
@Mixin(Camera.class)
public interface BotCameraAccessor {
    @Accessor("entity")
    Entity ruhtles$botEntity();

    @Accessor("entity")
    void ruhtles$setBotEntity(Entity entity);
}
