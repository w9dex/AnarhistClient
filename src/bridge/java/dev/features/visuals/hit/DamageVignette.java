package dev.features.visuals.hit;

import dev.features.visuals.world.PostFxModule;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

public class DamageVignette extends PostFxModule {
    private final ColorSetting color = add(new ColorSetting("Color", "The color of the ink", 0xFFB01024));
    private final NumberSetting strength = add(new NumberSetting("Strength", "How far the ink runs in", 1, 0.2, 2, 0.05));
    private final NumberSetting distortion = add(new NumberSetting("Distortion", "How much the ink bends the picture", 1, 0, 3, 0.05));
    private final BooleanSetting lowHealth = add(new BooleanSetting("Low Health", "The ink beats at the edges at low health", true));

    private float amount;
    private float lastHealth = -1;
    private long hitAt;
    private float dirX;
    private float dirY;
    private long lastFrame;

    public DamageVignette() {
        super("DamageVignette", "Ink runs in from the screen edges when you are hurt", 100, "fx_ink", 8);
    }

    @Override
    protected void onDisable() {
        super.onDisable();
        amount = 0;
        lastHealth = -1;
    }

    @Override
    protected void fxTick() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        float health = player.getHealth();
        if (lastHealth >= 0 && health < lastHealth - 0.01f) {
            float damage = lastHealth - health;
            amount = Math.min(1.2f, amount + 0.45f + damage / 8f);
            hitAt = System.currentTimeMillis();
            dirX = 0;
            dirY = 0;
            DamageSource source = player.getLastDamageSource();
            Vec3 from = source == null ? null : source.getSourcePosition();
            if (from != null) {
                Vec3 rel = from.subtract(player.getEyePosition());
                double yaw = Math.toRadians(Minecraft.getInstance().gameRenderer.mainCamera().yRot());
                double forward = -Math.sin(yaw) * rel.x + Math.cos(yaw) * rel.z;
                double right = -Math.cos(yaw) * rel.x - Math.sin(yaw) * rel.z;
                double length = Math.hypot(forward, right);
                if (length > 0.01) {
                    dirX = (float) (right / length);
                    dirY = (float) (forward / length);
                }
            }
        }
        lastHealth = health;
    }

    @Override
    protected void write(float partialTicks) {
        long now = System.currentTimeMillis();
        float seconds = lastFrame == 0 ? 0.016f : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        amount *= (float) Math.exp(-seconds * 0.9);
        LocalPlayer player = Minecraft.getInstance().player;
        float low = 0;
        if (lowHealth.isEnabled() && player != null) low = Math.clamp((0.35f - player.getHealth() / player.getMaxHealth()) / 0.25f, 0, 1);
        slot(0, amount * strength.getFloat());
        slot(1, (now - hitAt) / 1000f);
        slot(2, dirX);
        slot(3, dirY);
        slotColor(4, color.getColor());
        slot(7, low);
        slot(8, distortion.getFloat());
    }

    @Override
    protected boolean wanted() {
        return amount > 0.01f || (lowHealth.isEnabled() && Minecraft.getInstance().player != null
            && Minecraft.getInstance().player.getHealth() / Minecraft.getInstance().player.getMaxHealth() < 0.35f);
    }
}
