package dev.mixin.bots;

import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Every bot session has its own chat and boss bars; a swap puts them into the shared Hud. */
@Mixin(Hud.class)
public interface BotHudAccessor {
    @Accessor("chat")
    ChatComponent ruhtles$botChat();

    @Mutable
    @Accessor("chat")
    void ruhtles$setBotChat(ChatComponent chat);

    @Accessor("bossOverlay")
    BossHealthOverlay ruhtles$botBossOverlay();

    @Mutable
    @Accessor("bossOverlay")
    void ruhtles$setBotBossOverlay(BossHealthOverlay overlay);
}
