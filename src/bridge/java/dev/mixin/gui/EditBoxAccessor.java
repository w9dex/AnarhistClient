package dev.mixin.gui;

import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(EditBox.class)
public interface EditBoxAccessor {
    @Accessor("formatters")
    List<EditBox.TextFormatter> ruhtles$getFormatters();
}
