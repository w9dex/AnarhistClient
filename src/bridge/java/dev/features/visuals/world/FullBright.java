package dev.features.visuals.world;

import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ModeSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class FullBright extends Module {
    private static final float MAX_GAMMA = 200;

    private final ModeSetting mode = add(new ModeSetting("Mode", "How the world is lit up", "Gamma", List.of("Gamma", "Night Vision", "Dynamic")));

    private static volatile @Nullable FullBright instance;
    private float darkness;
    private long lastUpdate;

    public FullBright() {
        super("FullBright", "Lights up dark places", Category.RENDER);
        instance = this;
    }

    @Override
    protected void onEnable() {
        darkness = 0;
        lastUpdate = 0;
    }

    public static void apply(LightmapRenderState state) {
        FullBright module = instance;
        if (module == null || !module.isEnabled()) return;
        switch (module.mode.get()) {
            case "Night Vision" -> state.nightVisionEffectIntensity = 1;
            case "Dynamic" -> state.brightness = state.brightness + module.darkness() * (MAX_GAMMA - state.brightness);
            default -> state.brightness = MAX_GAMMA;
        }
    }

    private float darkness() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return 0;
        BlockPos at = BlockPos.containing(mc.player.getEyePosition());
        int sky = mc.level.getBrightness(LightLayer.SKY, at);
        int block = mc.level.getBrightness(LightLayer.BLOCK, at);
        float target = mc.level.canSeeSky(at) || sky >= 15 ? 0 : (15 - Math.max(sky, block)) / 15f;

        long now = System.nanoTime();
        float seconds = lastUpdate == 0 ? 1 : Math.min(1, (now - lastUpdate) / 1.0e9f);
        lastUpdate = now;
        darkness += (target - darkness) * (1 - (float) Math.exp(-4 * seconds));
        return darkness * darkness;
    }
}
