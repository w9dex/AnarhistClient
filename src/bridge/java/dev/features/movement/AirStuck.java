package dev.features.movement;

import dev.core.event.entity.player.PlayerMoveEvent;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.game.net.PacketBypass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;

public class AirStuck extends Module {
    private final NumberSetting maxSeconds = add(new NumberSetting("Max Seconds", "Turns off by itself after this long; the server drops a client that says nothing for 15 seconds", 6, 1, 12, 0.5));

    private static @Nullable AirStuck instance;

    private final ArrayDeque<Packet<?>> waiting = new ArrayDeque<>();
    private Vec3 savedMotion = Vec3.ZERO;
    private double savedFall;
    private int ticks;
    private boolean stepping;

    public AirStuck() {
        super("AirStuck", "Freezes you in the air like a lag spike; with AttackAura every hit is a short real tick, a crit", Category.MOVEMENT);
        instance = this;
    }

    @Override
    protected void onEnable() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            toggle();
            return;
        }
        save(player);
        ticks = 0;
        stepping = false;
    }

    @Override
    protected void onDisable() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) restore(player);
        stepping = false;
        flush();
    }

    private void save(LocalPlayer player) {
        savedMotion = player.getDeltaMovement();
        savedFall = player.fallDistance;
    }

    private void restore(LocalPlayer player) {
        player.setDeltaMovement(savedMotion);
        player.fallDistance = savedFall;
    }

    private void flush() {
        while (true) {
            Packet<?> packet;
            synchronized (waiting) {
                packet = waiting.pollFirst();
            }
            if (packet == null) break;
            PacketBypass.send(packet);
        }
    }

    public static void beforeHit() {
        AirStuck self = instance;
        if (self == null || !self.isEnabled() || self.stepping) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        self.stepping = true;
        self.restore(player);
        self.flush();
    }

    public static boolean frozen() {
        AirStuck self = instance;
        return self != null && self.isEnabled() && !self.stepping;
    }

    @EventHandler
    private void onMove(PlayerMoveEvent event) {
        if (!stepping && event.type == MoverType.SELF) event.movement = Vec3.ZERO;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        if (stepping) {
            stepping = false;
            save(player);
        } else {
            restore(player);
        }
        if (++ticks >= maxSeconds.get() * 20) toggle();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onSend(PacketEvent.Send event) {
        if (stepping || event.isCancelled() || !PacketBypass.inGame()) return;
        Packet<?> packet = event.packet;
        if (packet.isTerminal()) {
            flush();
            return;
        }
        if (packet instanceof ServerboundMovePlayerPacket || packet instanceof ServerboundClientTickEndPacket) {
            event.cancel();
            return;
        }
        synchronized (waiting) {
            waiting.addLast(packet);
        }
        event.cancel();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        if (isEnabled()) toggle();
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        synchronized (waiting) {
            waiting.clear();
        }
        if (isEnabled()) toggle();
    }

    public static boolean active() {
        AirStuck self = instance;
        return self != null && self.isEnabled();
    }
}
