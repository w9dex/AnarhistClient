package dev.mixin.gui;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.brigadier.CommandDispatcher;
import dev.core.command.VanillaCommands;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(CommandSuggestions.class)
public abstract class CommandSuggestionsMixin {
    @Shadow
    @Final
    private EditBox input;

    @ModifyConstant(method = "updateCommandInfo", constant = @Constant(intValue = '/'))
    private int dotIsCommand(int slash) {
        return VanillaCommands.startsDot(input.getValue()) ? dev.core.command.CommandManager.PREFIX.charAt(0) : slash;
    }

    @org.spongepowered.asm.mixin.injection.Inject(method = "formatChat", at = @At("HEAD"), cancellable = true)
    private void dotColors(String visible, int offset, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<net.minecraft.util.FormattedCharSequence> cir) {
        String text = input.getValue();
        if (VanillaCommands.isDotCommand(text) && offset + visible.length() <= text.length()) cir.setReturnValue(VanillaCommands.highlight(text, visible, offset));
    }

    @WrapOperation(method = "updateCommandInfo", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;getCommands()Lcom/mojang/brigadier/CommandDispatcher;"))
    private CommandDispatcher<ClientSuggestionProvider> dotCommands(ClientPacketListener listener, Operation<CommandDispatcher<ClientSuggestionProvider>> original) {
        return VanillaCommands.startsDot(input.getValue()) ? VanillaCommands.dispatcher() : original.call(listener);
    }
}
