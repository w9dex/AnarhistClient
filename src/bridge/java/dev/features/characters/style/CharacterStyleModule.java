package dev.features.characters.style;

import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;

/**
 * Ruthless: dark glamour for the downloaded characters (Cosmetics, Characters). Each character gets its own concept:
 * its clothes recolored in a palette of black, burgundy, red and violet, latex, leather, satin and metal surfaces,
 * gear worn over the clothes (corsets, boots, gloves, harnesses, chokers, belts, chains) and a walk and poses of its
 * own. The face, the hair and the skin keep their look, and nothing of the original outfit is taken away.
 * <p>
 * Only the characters change: the vanilla player model and everything else stay as they are.
 */
public class CharacterStyleModule extends Module {
    private static CharacterStyleModule instance;

    private final BooleanSetting recolor = add(new BooleanSetting("Palette", "Recolors the clothes in the palette of the character's concept", true));
    private final BooleanSetting materials = add(new BooleanSetting("Materials", "Latex, leather, satin and metal with highlights and studio reflections", true));
    private final BooleanSetting gear = add(new BooleanSetting("Gear", "Corsets, boots, gloves, harnesses, chokers, belts and chains over the clothes", true));
    private final BooleanSetting motion = add(new BooleanSetting("Motion", "A runway walk and poses of its own for every character", true));
    private final NumberSetting motionAmount = add(new NumberSetting("Motion Amount", "How strongly the walk and the poses show", 1, 0.2, 1.5, 0.05).visibleWhen(motion::isEnabled));

    public CharacterStyleModule() {
        super("CharacterStyle", "Ruthless dark glamour styling for downloaded characters", Category.RENDER);
        instance = this;
    }

    @Override
    public boolean enabledByDefault() {
        return true;
    }

    private static boolean on() {
        return instance != null && instance.isEnabled();
    }

    public static boolean palette() {
        return on() && instance.recolor.isEnabled();
    }

    public static boolean materials() {
        return on() && instance.materials.isEnabled();
    }

    public static boolean gear() {
        return on() && instance.gear.isEnabled();
    }

    /** How much of the styled motion to blend in, 0 when off. */
    public static float motion() {
        return on() && instance.motion.isEnabled() ? instance.motionAmount.getFloat() : 0;
    }

    /** For the still pictures of the tests: the poses would differ between the before and after shots. */
    public static void setMotion(boolean enabled) {
        if (instance != null) instance.motion.set(enabled);
    }

    /** For the before and after pictures of the tests. */
    public static void setAll(boolean enabled) {
        if (instance != null) instance.setEnabled(enabled);
    }
}
