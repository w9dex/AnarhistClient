package dev.features.movement;

import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.net.GameTimer;
import dev.game.net.PacketBypass;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundPongPacket;

import java.util.ArrayDeque;

public class TimerBurst extends Module {
    private static final float TICK_MS = 50;
    private static final float GRIM_DRIFT = 120;
    private static final long MAX_HOLD_MS = 950;

    private final NumberSetting charge = add(new NumberSetting("Charge", "How much time is banked before the burst, in ms", 250, 50, 700, 10));
    private final NumberSetting chargeSpeed = add(new NumberSetting("Charge Speed", "Game speed while banking. Lower banks faster but looks laggier", 0.5, 0.2, 0.9, 0.05));
    private final NumberSetting burstSpeed = add(new NumberSetting("Burst Speed", "Game speed during the burst", 2.5, 1.2, 5, 0.1));
    private final NumberSetting margin = add(new NumberSetting("Margin", "Safety left unspent against ping jitter, in ms", 60, 0, 150, 5));
    private final BooleanSetting repeat = add(new BooleanSetting("Repeat", "Charge again after each burst instead of turning off", false));

    private enum Phase { CHARGE, BURST }

    private final ArrayDeque<Packet<?>> pongs = new ArrayDeque<>();
    private volatile boolean holding;
    private Phase phase = Phase.CHARGE;
    private float bank;
    private long holdStart;

    public TimerBurst() {
        super("TimerBurst", "A short speed burst Grim's timer allows, banked by holding ping answers", Category.MOVEMENT);
    }

    @Override
    protected void onEnable() {
        start();
    }

    @Override
    protected void onDisable() {
        finish();
    }

    private void start() {
        phase = Phase.CHARGE;
        bank = 0;
        holdStart = System.currentTimeMillis();
        holding = true;
    }

    private void finish() {
        holding = false;
        GameTimer.reset();
        flush();
    }

    private void flush() {
        while (true) {
            Packet<?> next;
            synchronized (pongs) {
                next = pongs.pollFirst();
            }
            if (next == null) break;
            PacketBypass.send(next);
        }
    }

    @EventHandler
    private void onSend(PacketEvent.Send event) {
        if (!holding || !(event.packet instanceof ServerboundPongPacket)) return;
        synchronized (pongs) {
            pongs.addLast(event.packet);
        }
        event.setCancelled(true);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (Minecraft.getInstance().player == null || !holding) return;
        float speed = GameTimer.speed();
        bank += TICK_MS / speed - TICK_MS;
        boolean tooLong = System.currentTimeMillis() - holdStart > MAX_HOLD_MS;
        switch (phase) {
            case CHARGE -> {
                if (bank >= charge.get() || tooLong) {
                    phase = Phase.BURST;
                    GameTimer.set(burstSpeed.get().floatValue());
                } else {
                    GameTimer.set(chargeSpeed.get().floatValue());
                }
            }
            case BURST -> {
                float nextCost = TICK_MS - TICK_MS / burstSpeed.get().floatValue();
                if (bank + GRIM_DRIFT - margin.get() - nextCost < 0 || tooLong) {
                    finish();
                    if (repeat.isEnabled()) start();
                    else toggle();
                }
            }
        }
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        if (holding) {
            finish();
            toggle();
        }
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        holding = false;
        GameTimer.reset();
        synchronized (pongs) {
            pongs.clear();
        }
    }
}
