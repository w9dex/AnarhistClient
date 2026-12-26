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
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;

public class Timer extends Module {
    private static final float TICK_MS = 50;

    private final NumberSetting speed = add(new NumberSetting("Speed", "How much faster the game runs. 1.1 is ten percent faster", 1.08, 1.01, 2, 0.01));
    private final BooleanSetting balance = add(new BooleanSetting("Balance", "Slow down for a moment before Grim's timer check would flag, then speed up again", true));
    private final NumberSetting limit = add(new NumberSetting("Limit", "How far ahead the game may get, in ms. Grim allows 120 plus your ping, keep a margin for ping jitter", 70, 10, 115, 5));
    private final NumberSetting slow = add(new NumberSetting("Slow", "Speed while the lead drains", 0.85, 0.5, 0.99, 0.01));

    private float lead;
    private boolean recovering;

    public Timer() {
        super("Timer", "Runs the game a little faster", Category.MOVEMENT);
    }

    @Override
    protected void onEnable() {
        lead = 0;
        recovering = false;
        apply();
    }

    @Override
    protected void onDisable() {
        GameTimer.resetBase();
    }

    private void apply() {
        GameTimer.setBase(recovering ? slow.get().floatValue() : speed.get().floatValue());
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (Minecraft.getInstance().player == null) {
            lead = 0;
            return;
        }
        if (!balance.isEnabled()) {
            recovering = false;
            apply();
            return;
        }
        lead = Math.max(0, lead + TICK_MS - TICK_MS / GameTimer.speed());
        if (!recovering && lead >= limit.get()) recovering = true;
        else if (recovering && lead <= 0) recovering = false;
        apply();
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        if (event.packet instanceof ClientboundPlayerPositionPacket) {
            Minecraft.getInstance().execute(() -> {
                lead = Math.max(lead, limit.get().floatValue());
                recovering = balance.isEnabled();
            });
        }
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        lead = 0;
        recovering = false;
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        lead = 0;
        recovering = false;
    }
}
