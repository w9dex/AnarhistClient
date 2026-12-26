package dev.mixin.optimization.entity;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.features.misc.Optimization;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

@Mixin(RenderTypes.class)
public abstract class TranslucentTypeMixin {
    @Unique
    private static final Map<Identifier, RenderType> ruhtles$outlined = new ConcurrentHashMap<>();

    @WrapOperation(method = "entityTranslucent(Lnet/minecraft/resources/Identifier;Z)Lnet/minecraft/client/renderer/rendertype/RenderType;",
        at = @At(value = "INVOKE", target = "Ljava/util/function/BiFunction;apply(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private static Object ruhtles$direct(BiFunction<Object, Object, Object> memo, Object texture, Object outline, Operation<Object> original) {
        if (!(Boolean) outline || !Optimization.running()) return original.call(memo, texture, outline);
        RenderType known = ruhtles$outlined.get(texture);
        if (known != null) return known;
        RenderType made = (RenderType) original.call(memo, texture, outline);
        ruhtles$outlined.put((Identifier) texture, made);
        return made;
    }
}
