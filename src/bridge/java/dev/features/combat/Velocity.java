package dev.features.combat;

import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.entity.MoveInput;
import dev.game.net.PacketBypass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

public class Velocity extends Module {
    private final ModeSetting mode = add(new ModeSetting("Mode", "Cancel", "Cancel", "Legit"));
    private final NumberSetting horizontal = add(new NumberSetting("Horizontal", "Share of the sideways push kept, percent (Cancel)", 0, 0, 100, 1));
    private final NumberSetting vertical = add(new NumberSetting("Vertical", "Share of the upward push kept, percent (Cancel)", 0, 0, 100, 1));
    private final BooleanSetting explosions = add(new BooleanSetting("Explosions", "Also scale the push of crystals, anchors and TNT (Cancel)", true));
    private final BooleanSetting jump = add(new BooleanSetting("Jump", "Jump in the tick of the hit (Legit)", true));

    public Velocity() {
        super("Velocity", "Cancels or reduces knockback", Category.COMBAT);
    }

    private Vec3 scale(Vec3 push) {
        double h = horizontal.get() / 100;
        return new Vec3(push.x * h, push.y * vertical.get() / 100, push.z * h);
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !mode.is("Cancel")) return;
        if (event.packet instanceof ClientboundSetEntityMotionPacket motion && motion.id() == player.getId()) {
            event.cancel();
            if (horizontal.get() <= 0 && vertical.get() <= 0) return;
            ClientboundSetEntityMotionPacket scaled = new ClientboundSetEntityMotionPacket(motion.id(), scale(motion.movement()));
            mc.execute(() -> PacketBypass.handle(scaled));
        } else if (explosions.isEnabled() && event.packet instanceof ClientboundExplodePacket explode && explode.playerKnockback().isPresent()) {
            event.cancel();
            Vec3 push = scale(explode.playerKnockback().get());
            ClientboundExplodePacket scaled = new ClientboundExplodePacket(explode.center(), explode.radius(), explode.blockCount(),
                push.lengthSqr() > 0 ? Optional.of(push) : Optional.empty(), explode.explosionParticle(), explode.explosionSound(),
                explode.blockParticles(), explode.playSound());
            mc.execute(() -> PacketBypass.handle(scaled));
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !mode.is("Legit") || player.hurtTime != 9) return;
        MoveInput.holdForward();
        if (jump.isEnabled() && player.onGround()) MoveInput.holdJump();
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(motion.x * 0.6, motion.y, motion.z * 0.6);
    }
}
