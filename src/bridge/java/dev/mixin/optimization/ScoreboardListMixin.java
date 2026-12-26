package dev.mixin.optimization;

import dev.features.misc.Optimization;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.Scoreboard;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@Mixin(Scoreboard.class)
public abstract class ScoreboardListMixin {
    @Unique
    private int ruhtles$changes;
    @Unique
    private int ruhtles$listedAt = -1;
    @Unique
    private @Nullable Objective ruhtles$listedObjective;
    @Unique
    private List<PlayerScoreEntry> ruhtles$listed = List.of();

    @Inject(method = { "resetAllPlayerScores", "resetSinglePlayerScore", "removeObjective", "onScoreChanged" }, at = @At("HEAD"))
    private void ruhtles$changed(CallbackInfo ci) {
        ruhtles$changes++;
    }

    @Inject(method = "getOrCreatePlayerScore(Lnet/minecraft/world/scores/ScoreHolder;Lnet/minecraft/world/scores/Objective;Z)Lnet/minecraft/world/scores/ScoreAccess;", at = @At("HEAD"))
    private void ruhtles$touched(CallbackInfoReturnable<?> cir) {
        ruhtles$changes++;
    }

    @Inject(method = "listPlayerScores(Lnet/minecraft/world/scores/Objective;)Ljava/util/Collection;", at = @At("HEAD"), cancellable = true)
    private void ruhtles$sameList(Objective objective, CallbackInfoReturnable<Collection<PlayerScoreEntry>> cir) {
        if (Optimization.running() && objective == ruhtles$listedObjective && ruhtles$changes == ruhtles$listedAt) cir.setReturnValue(new ArrayList<>(ruhtles$listed));
    }

    @Inject(method = "listPlayerScores(Lnet/minecraft/world/scores/Objective;)Ljava/util/Collection;", at = @At("RETURN"))
    private void ruhtles$rememberList(Objective objective, CallbackInfoReturnable<Collection<PlayerScoreEntry>> cir) {
        ruhtles$listedObjective = objective;
        ruhtles$listedAt = ruhtles$changes;
        ruhtles$listed = List.copyOf(cir.getReturnValue());
    }
}
