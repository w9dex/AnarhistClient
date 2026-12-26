package dev.features.movement;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.world.Ground;
import dev.game.entity.MoveInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.BlockItem;

public class SafeWalk extends Module {
    private final NumberSetting edge = add(new NumberSetting("Edge", "How early before the edge it sneaks, in blocks", 0.12, 0, 0.3, 0.01));
    private final BooleanSetting backwards = add(new BooleanSetting("Only Backwards", "Only while walking backwards, like bridging", false));
    private final BooleanSetting blocks = add(new BooleanSetting("Only With Blocks", "Only while holding blocks", false));
    private final NumberSetting hold = add(new NumberSetting("Hold", "Ticks it stays crouched after the edge", 2, 0, 8, 1));

    private int held;

    public SafeWalk() {
        super("SafeWalk", "Sneaks at block edges so you never fall off", Category.MOVEMENT);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gui.screen() != null) return;
        if (!player.onGround() || player.getAbilities().flying || player.isInWater()) {
            held = 0;
            return;
        }
        if (backwards.isEnabled() && !mc.options.keyDown.isDown()) return;
        if (blocks.isEnabled() && !(player.getMainHandItem().getItem() instanceof BlockItem)) return;
        boolean edgeAhead = !Ground.underFeet(1.5, edge.get());
        if (edgeAhead) held = hold.getInt();
        if (edgeAhead || held-- > 0) MoveInput.holdShift();
    }
}
