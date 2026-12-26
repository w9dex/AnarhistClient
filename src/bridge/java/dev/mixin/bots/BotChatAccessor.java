package dev.mixin.bots;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** The chat box of the Bots panel reads a session's own chat history (newest first). */
@Mixin(ChatComponent.class)
public interface BotChatAccessor {
    @Accessor("allMessages")
    List<GuiMessage> ruhtles$messages();
}
