package dev.mixin.optimization.text;

import dev.features.misc.Optimization;
import dev.optimization.StableText;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.LinkedHashMap;
import java.util.Map;

@Mixin(ClientLanguage.class)
public abstract class VisualOrderMixin {
    @Unique
    private static final int KEPT = 1024;

    @Unique
    private final Map<Component, FormattedCharSequence> ruhtles$ordered = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Component, FormattedCharSequence> eldest) {
            return size() > KEPT;
        }
    };

    @Inject(method = "getVisualOrder", at = @At("HEAD"), cancellable = true)
    private void ruhtles$known(FormattedText text, CallbackInfoReturnable<FormattedCharSequence> cir) {
        if (!(text instanceof Component component) || !Optimization.running()) return;
        FormattedCharSequence known;
        synchronized (ruhtles$ordered) {
            known = ruhtles$ordered.get(component);
        }
        if (known != null) cir.setReturnValue(known);
    }

    @Inject(method = "getVisualOrder", at = @At("RETURN"), cancellable = true)
    private void ruhtles$learn(FormattedText text, CallbackInfoReturnable<FormattedCharSequence> cir) {
        if (!(text instanceof Component component) || !Optimization.running() || cir.getReturnValue() instanceof StableText) return;
        StableText stable = new StableText(cir.getReturnValue());
        synchronized (ruhtles$ordered) {
            ruhtles$ordered.put(component, stable);
        }
        cir.setReturnValue(stable);
    }
}
