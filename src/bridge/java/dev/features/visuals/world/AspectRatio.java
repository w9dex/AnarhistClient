package dev.features.visuals.world;

import dev.boot.Ruhtles;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;

public class AspectRatio extends Module {
    private final NumberSetting ratio = add(new NumberSetting("Ratio", "Width to height the world is drawn with, 1.33 is 4:3", 1.333, 0.5, 2.5, 0.01));

    public AspectRatio() {
        super("AspectRatio", "Stretches the world to another aspect ratio, like 4:3 stretched in CS", Category.RENDER);
    }

    public static Matrix4f apply(Matrix4f projection) {
        AspectRatio module = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(AspectRatio.class);
        if (module == null || !module.isEnabled()) return projection;
        var window = Minecraft.getInstance().getWindow();
        if (window.getHeight() <= 0) return projection;
        float screen = (float) window.getWidth() / window.getHeight();
        float factor = screen / Math.max(0.1f, module.ratio.getFloat());
        return new Matrix4f().scaling(factor, 1, 1).mul(projection);
    }
}
