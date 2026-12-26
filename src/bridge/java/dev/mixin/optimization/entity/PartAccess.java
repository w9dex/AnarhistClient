package dev.mixin.optimization.entity;

import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;
import java.util.Map;

@Mixin(ModelPart.class)
public interface PartAccess {
    @Accessor("cubes")
    List<ModelPart.Cube> ruhtles$cubes();

    @Accessor("children")
    Map<String, ModelPart> ruhtles$children();
}
