package dev.features.claude;

import dev.boot.Ruhtles;
import dev.core.event.entity.EntityRemovedEvent;
import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.event.entity.player.BreakBlockEvent;
import dev.core.event.entity.player.InteractBlockEvent;
import dev.core.event.entity.player.PlayerJumpEvent;
import dev.core.event.game.KeyAction;
import dev.core.event.game.MouseButtonEvent;
import dev.core.event.game.ReceiveMessageEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.features.claude.Claude;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;

import java.util.Locale;

public final class ClawdEvents {
    private static final ClawdEvents INSTANCE = new ClawdEvents();

    private ClawdEvents() {
    }

    public static ClawdEvents get() {
        return INSTANCE;
    }

    public void init() {
        Ruhtles.EVENT_BUS.subscribe(this);
    }

    private static ClawdCompanion pet() {
        return ClawdCompanion.get();
    }

    private static Claude settings() {
        return Ruhtles.MODULES.get(Claude.class);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (Ruhtles.MODULES == null) return;
        pet().tick();
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        if (pet().active()) pet().render(event.world, event.partialTicks);
    }

    @EventHandler
    private void onMouse(MouseButtonEvent event) {
        if (event.button != 1 || event.action != KeyAction.Press || !pet().active()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null) return;
        if (settings().reactions.isEnabled() && pet().onRightClick()) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    private void onInteractBlock(InteractBlockEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!pet().active() || mc.player == null || !settings().building.isEnabled()) return;
        if (mc.player.getItemInHand(event.hand).getItem() instanceof BlockItem) pet().react(ClawdCompanion.State.BUILDING, 50);
    }

    @EventHandler
    private void onBreakBlock(BreakBlockEvent event) {
        if (pet().active() && settings().building.isEnabled()) pet().react(ClawdCompanion.State.BUILDING, 40);
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (event.entity != null) pet().onHit();
    }

    @EventHandler
    private void onJump(PlayerJumpEvent event) {
        pet().hop();
    }

    @EventHandler
    private void onEntityRemoved(EntityRemovedEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!pet().active() || mc.player == null || !(event.entity instanceof LivingEntity living) || living == mc.player) return;
        if (living.isDeadOrDying() && living.distanceToSqr(mc.player) < 144) pet().react(ClawdCompanion.State.DONE, 70);
    }

    @EventHandler
    private void onMessage(ReceiveMessageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!pet().active() || !settings().mentions.isEnabled() || mc.player == null || event.message == null) return;
        String name = mc.player.getGameProfile().name();
        if (name == null || name.isEmpty()) return;
        String lower = event.message.getString().toLowerCase(Locale.ROOT);
        String own = name.toLowerCase(Locale.ROOT);
        if (lower.contains(own) && !lower.startsWith("<" + own + ">") && !lower.startsWith(own + ":")) {
            pet().react(ClawdCompanion.State.NOTIFY, 70);
        }
    }
}
