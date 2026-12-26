package dev.mixin.entity;

import dev.boot.Ruhtles;
import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.event.entity.player.BreakBlockEvent;
import dev.core.event.entity.player.DropItemsEvent;
import dev.core.event.entity.player.InteractBlockEvent;
import dev.core.event.entity.player.InteractEntityEvent;
import dev.core.event.entity.player.InteractItemEvent;
import dev.core.event.entity.player.StartBreakingBlockEvent;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
    @Inject(method = "startDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void onStartDestroyGun(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (dev.features.misc.CherryDebug.gunHeld()) cir.setReturnValue(false);
    }

    @Inject(method = "continueDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void onContinueDestroyGun(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (dev.features.misc.CherryDebug.gunHeld()) cir.setReturnValue(false);
    }

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void onAttack(Player player, Entity entity, CallbackInfo ci) {
        if (Ruhtles.EVENT_BUS.post(AttackEntityEvent.get(entity)).isCancelled()) ci.cancel();
    }

    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void onInteract(Player player, Entity entity, EntityHitResult hitResult, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (Ruhtles.EVENT_BUS.post(InteractEntityEvent.get(entity, hand)).isCancelled()) cir.setReturnValue(InteractionResult.FAIL);
    }

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void onUseItemOn(LocalPlayer player, InteractionHand hand, BlockHitResult blockHit, CallbackInfoReturnable<InteractionResult> cir) {
        if (Ruhtles.EVENT_BUS.post(InteractBlockEvent.get(hand, blockHit)).isCancelled()) cir.setReturnValue(InteractionResult.FAIL);
    }

    @Inject(method = "useItem", at = @At("HEAD"), cancellable = true)
    private void onUseItem(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (Ruhtles.EVENT_BUS.post(InteractItemEvent.get(hand)).isCancelled()) cir.setReturnValue(InteractionResult.FAIL);
    }

    @Inject(method = "startDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void onStartDestroyBlock(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (Ruhtles.EVENT_BUS.post(StartBreakingBlockEvent.get(pos, direction)).isCancelled()) cir.setReturnValue(false);
    }

    @Inject(method = "destroyBlock", at = @At("HEAD"), cancellable = true)
    private void onDestroyBlock(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (Ruhtles.EVENT_BUS.post(BreakBlockEvent.get(pos)).isCancelled()) cir.setReturnValue(false);
    }

    @Inject(method = "dropItem", at = @At("HEAD"), cancellable = true)
    private void onDropItem(LocalPlayer player, boolean all, CallbackInfo ci) {
        if (Ruhtles.EVENT_BUS.post(DropItemsEvent.get(player.getInventory().getSelectedItem(), all)).isCancelled()) ci.cancel();
    }
}
