package dev.features.combat;

import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.entity.MoveInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;

import java.util.concurrent.ThreadLocalRandom;

public class JumpReset extends Module {
    private final NumberSetting chance = add(new NumberSetting("Chance", "How often it jumps on a hit, in percent. Below 100 looks more human", 100, 10, 100, 5));

    private volatile int pendingTicks;

    public JumpReset() {
        super("JumpReset", "Jumps the moment knockback arrives to take less of it", Category.COMBAT);
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundSetEntityMotionPacket motion)) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || motion.id() != player.getId()) return;
        if (motion.movement().y <= 0.1 || Math.hypot(motion.movement().x, motion.movement().z) < 0.1) return;
        if (ThreadLocalRandom.current().nextInt(100) >= chance.getInt()) return;
        pendingTicks = 2;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (pendingTicks <= 0) return;
        pendingTicks--;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gui.screen() != null) return;
        if (!player.onGround() || player.isInWater() || player.isInLava() || player.onClimbable() || player.isPassenger()) return;
        MoveInput.holdJump();
        pendingTicks = 0;
    }
}
