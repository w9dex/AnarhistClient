package dev.mixin.optimization;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

public final class MixinPlugin implements IMixinConfigPlugin {
    private static final boolean STANDALONE = FabricLoader.getInstance().isModLoaded("ferritecore");
    private static final boolean FAST_RENDER_INSTALLED = FabricLoader.getInstance().isModLoaded("immediatelyfast");
    private static final List<String> FAST_RENDER_OVERLAP = List.of(
            "dev.mixin.optimization.text.",
            "dev.mixin.optimization.map.",
            "dev.mixin.optimization.hud.AnimatedItemsMixin",
            "dev.mixin.optimization.ScissorEqualityMixin",
            "dev.mixin.optimization.BatchReorderMixin"
    );

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (STANDALONE) {
            return false;
        }
        return !FAST_RENDER_INSTALLED || FAST_RENDER_OVERLAP.stream().noneMatch(mixinClassName::startsWith);
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
