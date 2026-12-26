package dev.features.visuals.screen;

import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import dev.features.visuals.world.PostFxModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/** At low health the world turns grey, the edges throb red with a heartbeat you can hear. */
public class LowHP extends PostFxModule {
    private final NumberSetting threshold = add(new NumberSetting("Health", "Starts below this many hearts", 5, 1, 10, 0.5));
    private final ColorSetting color = add(new ColorSetting("Color", "The color of the throb", 0xFFC8102E));
    private final NumberSetting grey = add(new NumberSetting("Grey", "How much color the world loses", 0.8, 0, 1, 0.05));
    private final NumberSetting split = add(new NumberSetting("Split", "How far the colors split on a beat", 1, 0, 3, 0.05));
    private final NumberSetting swell = add(new NumberSetting("Swell", "How much the screen swells on a beat", 1, 0, 3, 0.05));
    private final BooleanSetting sound = add(new BooleanSetting("Heartbeat", "You hear your heart", true));
    private final NumberSetting volume = add(new NumberSetting("Volume", "", 0.7, 0.05, 1, 0.05).visibleWhen(sound::isEnabled));

    private float low;
    private double phase;
    private long lastFrame;

    /** Forces the effect to a level for the game tests, or -1 to follow your health. */
    public float forced = -1;

    public LowHP() {
        super("LowHP", "At low health the world turns grey and the screen throbs with your heartbeat", 105, "fx_lowhp", 9);
    }

    @Override
    protected void onDisable() {
        super.onDisable();
        low = 0;
        phase = 0;
    }

    private float target() {
        if (forced >= 0) return forced;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.isDeadOrDying() || player.isCreative() || player.isSpectator()) return 0;
        float hearts = (player.getHealth() + player.getAbsorptionAmount()) / 2;
        float limit = threshold.getFloat();
        return Math.clamp((limit - hearts) / limit + 0.25f, 0, 1) * (hearts < limit ? 1 : 0);
    }

    /** The lub-dub: a strong beat, a softer one right after it, then rest. */
    private static float beat(double phase) {
        double lub = Math.exp(-Math.pow((phase - 0.06) / 0.05, 2));
        double dub = 0.65 * Math.exp(-Math.pow((phase - 0.28) / 0.06, 2));
        return (float) Math.min(1, lub + dub);
    }

    @Override
    protected void write(float partialTicks) {
        long now = System.nanoTime();
        float seconds = lastFrame == 0 ? 0.016f : Math.min(0.1f, (now - lastFrame) / 1.0e9f);
        lastFrame = now;
        float goal = target();
        low += (goal - low) * Math.min(1, seconds * 3);
        if (low < 0.005f) {
            phase = 0;
            return;
        }
        // the heart beats faster the lower you are
        double bpm = 70 + 70 * low;
        double before = phase;
        phase = (phase + seconds * bpm / 60) % 1.0;
        Minecraft mc = Minecraft.getInstance();
        if (sound.isEnabled() && mc.player != null && phase < before) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.WARDEN_HEARTBEAT, 1.0f, volume.getFloat() * low));
        }
        slot(0, low);
        slot(1, beat(phase));
        slot(2, grey.getFloat());
        slotColor(3, color.getColor());
        slot(6, split.getFloat());
        slot(7, swell.getFloat());
    }

    @Override
    protected boolean wanted() {
        return low > 0.005f;
    }
}
