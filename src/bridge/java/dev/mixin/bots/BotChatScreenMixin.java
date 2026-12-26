package dev.mixin.bots;

import dev.features.bots.ui.BotChatTabs;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Bot chat tabs: clicks on a tab, and typed lines sent by the selected bot. */
@Mixin(ChatScreen.class)
public abstract class BotChatScreenMixin {
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void ruhtles$botPanelClick(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (BotChatTabs.click(event.x(), event.y())) cir.setReturnValue(true);
    }

    @Inject(method = "handleChatInput", at = @At("HEAD"), cancellable = true)
    private void ruhtles$botPanelSend(String message, boolean addToRecentChat, CallbackInfo ci) {
        if (BotChatTabs.send(message)) ci.cancel();
    }
}
