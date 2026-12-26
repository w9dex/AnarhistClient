package dev.mixin.gui;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.boot.Ruhtles;
import dev.core.event.game.ReceiveMessageEvent;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @WrapMethod(method = "addMessage")
    private void onAddMessage(Component contents, @Nullable MessageSignature signature, GuiMessageSource source, @Nullable GuiMessageTag tag, Operation<Void> original) {
        ReceiveMessageEvent event = Ruhtles.EVENT_BUS.post(ReceiveMessageEvent.get(contents));
        if (event.isCancelled()) return;
        original.call(event.message, signature, source, tag);
    }




}
