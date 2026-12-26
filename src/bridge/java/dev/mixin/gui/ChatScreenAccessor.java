package dev.mixin.gui;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChatScreen.class)
public interface ChatScreenAccessor {
    @Accessor("input")
    EditBox ruhtles$getInput();

    @Invoker("handleComponentClicked")
    boolean ruhtles$handleComponentClicked(net.minecraft.network.chat.Style clicked, boolean allowInsertions);
}
