package dev.features.visuals.world;

import com.mojang.blaze3d.platform.NativeImage;
import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.gfx.world.BuiltinPack;
import dev.gfx.world.FlowerPetals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public class Flower extends Module {
    private static final Identifier EFFECT = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "flowers");
    private static final Identifier PARAMS = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "textures/effect/flower_params.png");
    private static final BuiltinPack PACK = new BuiltinPack("flowers", "ruhtless flowers");

    private final NumberSetting glow = add(new NumberSetting("Glow", "How brightly the petals glow", 1, 0, 2, 0.05));
    private final NumberSetting radius = add(new NumberSetting("Radius", "How far the glow spreads", 0.5, 0, 1, 0.05));

    private static volatile boolean wantsPetals;
    private static volatile @Nullable Identifier active;
    private @Nullable DynamicTexture params;
    private boolean waiting;

    public Flower() {
        super("Flower", "Flowers glow at night like neon: brighter petals and a soft bloom around them (reloads resources once)", Category.RENDER);
    }

    public static void registerPack() {
        PACK.register();
    }

    public static boolean wantsPetals() {
        return wantsPetals;
    }

    public static @Nullable Identifier activeEffect() {
        return active;
    }

    @Override
    protected void onEnable() {
        wantsPetals = true;
        waiting = true;
    }

    @Override
    protected void onDisable() {
        wantsPetals = false;
        active = null;
        PACK.apply(false, FlowerPetals.isPainted());
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (waiting && PACK.apply(true, !FlowerPetals.isPainted())) waiting = false;
        if (waiting || !PACK.isSelected()) return;
        writeParams();
        active = EFFECT;
    }

    private void writeParams() {
        Minecraft mc = Minecraft.getInstance();
        if (params == null) params = new DynamicTexture(() -> "ruhtles flower params", 4, 1, true);
        boolean fresh = mc.getTextureManager().getTexture(PARAMS) != params;
        if (fresh) mc.getTextureManager().register(PARAMS, params);
        NativeImage pixels = params.getPixels();
        int value = 0xFF000000 | channel(glow.getFloat() / 2) << 16 | channel(radius.getFloat());
        if (!fresh && pixels.getPixel(0, 0) == value) return;
        pixels.setPixel(0, 0, value);
        params.upload();
    }

    private static int channel(float value) {
        return Math.clamp(Math.round(value * 255), 0, 255);
    }
}
