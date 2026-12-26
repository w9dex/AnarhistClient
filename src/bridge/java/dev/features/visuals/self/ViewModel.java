package dev.features.visuals.self;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import net.minecraft.world.entity.HumanoidArm;
import org.jspecify.annotations.Nullable;

public class ViewModel extends Module {
    public final NumberSetting x = add(new NumberSetting("X", "Moves the hands sideways", 0, -2, 2, 0.01));
    public final NumberSetting y = add(new NumberSetting("Y", "Moves the hands up and down", 0, -2, 2, 0.01));
    public final NumberSetting z = add(new NumberSetting("Z", "Moves the hands closer or further", 0, -2, 2, 0.01));
    public final NumberSetting scaleX = add(new NumberSetting("Scale X", "Stretches the hands sideways", 1, 0.1, 3, 0.05));
    public final NumberSetting scaleY = add(new NumberSetting("Scale Y", "Stretches the hands up and down", 1, 0.1, 3, 0.05));
    public final NumberSetting scaleZ = add(new NumberSetting("Scale Z", "Stretches the hands in depth", 1, 0.1, 3, 0.05));
    public final NumberSetting rotateX = add(new NumberSetting("Rotate X", "Tilts the hands forward and back", 0, -180, 180, 1));
    public final NumberSetting rotateY = add(new NumberSetting("Rotate Y", "Turns the hands left and right", 0, -180, 180, 1));
    public final NumberSetting rotateZ = add(new NumberSetting("Rotate Z", "Rolls the hands", 0, -180, 180, 1));

    private static volatile @Nullable ViewModel instance;

    public ViewModel() {
        super("ViewModel", "Moves, turns and scales the hands in first person", Category.RENDER);
        instance = this;
    }

    public static @Nullable ViewModel active() {
        ViewModel module = instance;
        return module != null && module.isEnabled() ? module : null;
    }

    public static void apply(PoseStack pose, HumanoidArm arm) {
        ViewModel module = instance;
        if (module == null || !module.isEnabled()) return;
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        pose.translate(module.x.getFloat() * side, module.y.getFloat(), module.z.getFloat());
        pose.rotateDegrees(Axis.XP, module.rotateX.getFloat());
        pose.rotateDegrees(Axis.YP, module.rotateY.getFloat() * side);
        pose.rotateDegrees(Axis.ZP, module.rotateZ.getFloat() * side);
        pose.scale(module.scaleX.getFloat(), module.scaleY.getFloat(), module.scaleZ.getFloat());
    }
}
