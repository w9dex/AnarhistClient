package dev.mixin.render;

import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.frontend.shaders.GlslCompiler;
import com.mojang.renderpearl.frontend.shaders.SPIRVModule;
import com.mojang.renderpearl.backend.api.SpvModule;
import dev.gfx.world.ShaderCache;
import net.minecraft.client.renderer.ShaderDefines;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.ByteBuffer;

@Mixin(GlslCompiler.class)
public abstract class ShaderCacheMixin {
    @Shadow @Final private boolean isZeroToOne;
    @Shadow @Final private boolean shaderDrawParameters;

    private String ruhtles$key(String name, String source, ShaderType type, ShaderDefines defines) {
        return ShaderCache.key(name, source, type.name(), defines.values(), defines.flags(), isZeroToOne, shaderDrawParameters);
    }

    @Inject(method = "compileToSpv", at = @At("HEAD"), cancellable = true)
    private void onCompile(String name, String source, ShaderType type, ShaderDefines defines, ShaderSource shaderSource, CallbackInfoReturnable<SpvModule> cir) {
        ByteBuffer cached = ShaderCache.load(ruhtles$key(name, source, type, defines));
        if (cached != null) cir.setReturnValue(new SPIRVModule(cached, type));
    }

    @Inject(method = "compileToSpv", at = @At("RETURN"))
    private void onCompiled(String name, String source, ShaderType type, ShaderDefines defines, ShaderSource shaderSource, CallbackInfoReturnable<SpvModule> cir) {
        SpvModule module = cir.getReturnValue();
        if (module != null) ShaderCache.store(ruhtles$key(name, source, type, defines), module.spv());
    }
}
