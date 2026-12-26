package dev.mixin.render;

import dev.gfx.world.WeaponViewState;
import net.minecraft.client.renderer.entity.state.ItemDisplayEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ItemDisplayEntityRenderState.class)
public abstract class ItemDisplayEntityRenderStateMixin implements WeaponViewState {
    @Unique
    private boolean ruhtles$weaponView;

    @Unique
    private int ruhtles$skinContext;

    @Override
    public int ruhtles$skinContext() {
        return ruhtles$skinContext;
    }

    @Override
    public void ruhtles$setSkinContext(int context) {
        ruhtles$skinContext = context;
    }

    @Override
    public boolean ruhtles$weaponView() {
        return ruhtles$weaponView;
    }

    @Override
    public void ruhtles$setWeaponView(boolean own) {
        ruhtles$weaponView = own;
    }
}
