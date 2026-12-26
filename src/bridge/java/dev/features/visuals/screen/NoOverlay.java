package dev.features.visuals.screen;

import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.features.misc.Optimization;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class NoOverlay extends Module {
    private final ModeSetting fire = add(new ModeSetting("Fire", "The fire on the screen while burning: shown, lowered out of the way, or gone", "Hide", List.of("Show", "Lower", "Hide")));
    private final NumberSetting fireHeight = add(new NumberSetting("Fire Height", "How far the fire is lowered", 0.3, 0.05, 0.6, 0.01).visibleWhen(() -> fire.is("Lower")));
    private final BooleanSetting water = add(new BooleanSetting("Water Overlay", "The watery texture over the screen under water", true));
    private final BooleanSetting inWall = add(new BooleanSetting("In Wall", "The block texture when your head is inside a block", true));
    private final BooleanSetting totem = add(new BooleanSetting("Totem Animation", "The totem flying over the screen when it pops", false));
    private final BooleanSetting vignette = add(new BooleanSetting("Vignette", "The dark edges of the screen", true));
    private final BooleanSetting pumpkin = add(new BooleanSetting("Pumpkin", "The pumpkin mask and other worn overlays", true));
    private final BooleanSetting powderSnow = add(new BooleanSetting("Powder Snow", "The frost on the screen while freezing", true));
    private final BooleanSetting spyglass = add(new BooleanSetting("Spyglass", "The round mask while looking through a spyglass", false));
    private final BooleanSetting portal = add(new BooleanSetting("Portal Overlay", "The purple swirl inside a nether portal", true));
    private final BooleanSetting portalWarp = add(new BooleanSetting("Portal Warp", "The world stretching inside a nether portal", true));
    private final BooleanSetting nausea = add(new BooleanSetting("Nausea", "The world warping and the green tint of nausea", true));
    private final BooleanSetting hurtCam = add(new BooleanSetting("Hurt Cam", "The camera tilting when you get hit", true));
    private final BooleanSetting blindness = add(new BooleanSetting("Blindness Fog", "The black fog of blindness", true));
    private final BooleanSetting darkness = add(new BooleanSetting("Darkness Fog", "The pulsing dark of the warden's darkness", true));
    private final BooleanSetting lavaFog = add(new BooleanSetting("Lava Fog", "The thick orange fog inside lava", true));
    private final BooleanSetting waterFog = add(new BooleanSetting("Water Fog", "The blue fog under water", false));
    private final BooleanSetting snowFog = add(new BooleanSetting("Snow Fog", "The white fog inside powder snow", true));
    private final BooleanSetting bossBar = add(new BooleanSetting("Boss Bar", "Boss health bars at the top", false));
    private final BooleanSetting scoreboard = add(new BooleanSetting("Scoreboard", "The scoreboard on the side", false));
    private final BooleanSetting titles = add(new BooleanSetting("Titles", "Big titles and subtitles in the middle", false));
    private final BooleanSetting actionBar = add(new BooleanSetting("Action Bar", "The message above the hotbar", false));
    private final BooleanSetting effects = add(new BooleanSetting("Effect Icons", "The vanilla potion icons in the corner", false));
    private final BooleanSetting toasts = add(new BooleanSetting("Toasts", "Advancement, recipe and tutorial popups", true));
    private final BooleanSetting itemName = add(new BooleanSetting("Item Name", "The name of the held item over the hotbar", false));
    private final BooleanSetting sleep = add(new BooleanSetting("Sleep Overlay", "The screen going dark while sleeping", false));
    private final BooleanSetting cameraClip = add(new BooleanSetting("Camera Clip", "The third person camera goes through walls instead of in front of them", false));

    private static volatile @Nullable NoOverlay instance;

    public NoOverlay() {
        super("NoOverlay", "Removes fire, fog, masks, warping and HUD clutter from the screen", Category.RENDER);
        instance = this;
    }

    public enum Overlay {
        WATER, IN_WALL, TOTEM, VIGNETTE, PUMPKIN, POWDER_SNOW, SPYGLASS, PORTAL, PORTAL_WARP, NAUSEA, HURT_CAM,
        BLINDNESS, DARKNESS, LAVA_FOG, WATER_FOG, SNOW_FOG,
        BOSS_BAR, SCOREBOARD, TITLES, ACTION_BAR, EFFECTS, TOASTS, ITEM_NAME, SLEEP, CAMERA_CLIP
    }

    public static boolean hides(Overlay overlay) {
        if (Optimization.skipsCavaOverlay(overlay)) return true;
        NoOverlay module = instance;
        if (module == null || !module.isEnabled()) return false;
        return switch (overlay) {
            case WATER -> module.water.isEnabled();
            case IN_WALL -> module.inWall.isEnabled();
            case TOTEM -> module.totem.isEnabled();
            case VIGNETTE -> module.vignette.isEnabled();
            case PUMPKIN -> module.pumpkin.isEnabled();
            case POWDER_SNOW -> module.powderSnow.isEnabled();
            case SPYGLASS -> module.spyglass.isEnabled();
            case PORTAL -> module.portal.isEnabled();
            case PORTAL_WARP -> module.portalWarp.isEnabled();
            case NAUSEA -> module.nausea.isEnabled();
            case HURT_CAM -> module.hurtCam.isEnabled();
            case BLINDNESS -> module.blindness.isEnabled();
            case DARKNESS -> module.darkness.isEnabled();
            case LAVA_FOG -> module.lavaFog.isEnabled();
            case WATER_FOG -> module.waterFog.isEnabled();
            case SNOW_FOG -> module.snowFog.isEnabled();
            case BOSS_BAR -> module.bossBar.isEnabled();
            case SCOREBOARD -> module.scoreboard.isEnabled();
            case TITLES -> module.titles.isEnabled();
            case ACTION_BAR -> module.actionBar.isEnabled();
            case EFFECTS -> module.effects.isEnabled();
            case TOASTS -> module.toasts.isEnabled();
            case ITEM_NAME -> module.itemName.isEnabled();
            case SLEEP -> module.sleep.isEnabled();
            case CAMERA_CLIP -> module.cameraClip.isEnabled();
        };
    }

    public static float fireOffset() {
        if (Optimization.skipsFireOverlay()) return -1;
        NoOverlay module = instance;
        if (module == null || !module.isEnabled()) return 0;
        return switch (module.fire.get()) {
            case "Hide" -> -1;
            case "Lower" -> module.fireHeight.getFloat();
            default -> 0;
        };
    }
}
