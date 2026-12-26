package dev.features.player;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public class NoPush extends Module {
    private final BooleanSetting entities = add(new BooleanSetting("Entities", "Players and mobs walking into you do not push you", true));
    private final BooleanSetting blocks = add(new BooleanSetting("Blocks", "You are not pushed out of blocks you stand inside", true));
    private final BooleanSetting water = add(new BooleanSetting("Water", "Flowing water does not carry you", false));
    private final BooleanSetting bubbles = add(new BooleanSetting("Bubbles", "Bubble columns do not lift you, jump and sneak move you up and down", false));

    private static volatile @Nullable NoPush instance;

    public NoPush() {
        super("NoPush", "Other entities, blocks and water do not push you", Category.PLAYER);
        instance = this;
    }

    private static boolean on(java.util.function.Function<NoPush, BooleanSetting> setting) {
        NoPush module = instance;
        return module != null && module.isEnabled() && setting.apply(module).isEnabled();
    }

    public static boolean cancelsEntityPush(Entity self, Entity other) {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && (self == player || other == player) && on(module -> module.entities);
    }

    public static boolean cancelsBlockPush() {
        return on(module -> module.blocks);
    }

    public static boolean cancelsFluidPush(Entity entity) {
        return entity == Minecraft.getInstance().player && on(module -> module.water);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!bubbles.isEnabled() || player == null || mc.level == null || !player.isUnderWater()) return;
        BlockState state = mc.level.getBlockState(player.blockPosition());
        if (!state.is(Blocks.BUBBLE_COLUMN) || state.getValue(BubbleColumnBlock.DRAG_DOWN)) return;
        Vec3 motion = player.getDeltaMovement();
        double vertical = mc.options.keyShift.isDown() ? -0.6 : mc.options.keyJump.isDown() ? 0.6 : 0;
        player.setDeltaMovement(motion.x, vertical, motion.z);
    }
}
