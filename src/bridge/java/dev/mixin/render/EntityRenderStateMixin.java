package dev.mixin.render;

import dev.gfx.world.ChamsState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(EntityRenderState.class)
public abstract class EntityRenderStateMixin implements ChamsState {
    @Unique
    private int ruhtles$chams;

    @Unique
    private float ruhtles$pat;

    @Override
    public float ruhtles$pat() {
        return ruhtles$pat;
    }

    @Override
    public void ruhtles$setPat(float pat) {
        ruhtles$pat = pat;
    }

    @Override
    public int ruhtles$chams() {
        return ruhtles$chams;
    }

    @Override
    public void ruhtles$setChams(int color) {
        ruhtles$chams = color;
    }
}
