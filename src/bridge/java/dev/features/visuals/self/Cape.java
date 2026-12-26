package dev.features.visuals.self;

import dev.boot.Ruhtles;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;

public class Cape extends Module {
    public static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "textures/entity/cape.png");

    private final NumberSetting wind = add(new NumberSetting("Wind", "How much the wind moves it while you stand", 1, 0, 3, 0.05));
    private final NumberSetting springiness = add(new NumberSetting("Springiness", "How much it swings past and bounces back", 1, 0, 2, 0.05));

    private static volatile Cape instance;
    private float flap;
    private float flapSpeed;
    private float lean;
    private float leanSpeed;
    private float side;
    private float sideSpeed;
    private long lastNanos;
    private final long start = System.currentTimeMillis();

    public Cape() {
        super("Cape", "A white cape with a red sakura mon and the client logo", Category.RENDER);
        instance = this;
    }

    public static boolean applies(AvatarRenderState state) {
        Cape module = instance;
        if (state.isInvisible) return false;
        boolean wanted = module != null && module.isEnabled() || dev.features.characters.cosmetic.Cosmetics.capeTexture() != null;
        if (!wanted) return false;
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && (state.id == mc.player.getId() || dev.features.combat.FriendsModule.visualsFor(state.id));
    }

    public static Identifier texture() {
        Identifier cosmetic = dev.features.characters.cosmetic.Cosmetics.capeTexture();
        return cosmetic != null ? cosmetic : TEXTURE;
    }

    public static void physics(AvatarRenderState state) {
        Cape module = instance;
        if (module == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || state.id != mc.player.getId()) {
            state.showCape = true;
            return;
        }
        module.simulate(state);
    }

    private void simulate(AvatarRenderState state) {
        long now = System.nanoTime();
        float delta = lastNanos == 0 ? 0 : Math.min((now - lastNanos) / 1.0e9f, 0.05f);
        lastNanos = now;
        float time = (System.currentTimeMillis() - start) / 1000f;
        float windAmount = wind.getFloat();
        float targetFlap = state.capeFlap + windAmount * (3 + 2.5f * (float) Math.sin(time * 1.7) + 1.2f * (float) Math.sin(time * 3.3 + 1));
        float targetLean = state.capeLean;
        float targetSide = state.capeLean2 + windAmount * 5 * (float) Math.sin(time * 0.8);

        float stiffness = 90;
        float damping = 13 - 6 * Math.min(1, springiness.getFloat() / 2) * 1.5f;
        flapSpeed += ((targetFlap - flap) * stiffness - flapSpeed * damping) * delta;
        flap += flapSpeed * delta;
        leanSpeed += ((targetLean - lean) * stiffness - leanSpeed * damping) * delta;
        lean += leanSpeed * delta;
        sideSpeed += ((targetSide - side) * stiffness - sideSpeed * damping) * delta;
        side += sideSpeed * delta;

        state.capeFlap = Math.clamp(flap, -12, 45);
        state.capeLean = Math.clamp(lean, -5, 160);
        state.capeLean2 = Math.clamp(side, -30, 30);
        state.showCape = true;
    }
}
