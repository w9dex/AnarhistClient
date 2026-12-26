package dev.optimization;

import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.client.ModuleToggleEvent;
import dev.core.module.Module;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The switching off half of the Weak PC setting: everything that costs frames purely to look nice goes off together.
 *
 * <p>Nothing is forced. Turn one of these modules back on and the Weak PC setting simply unticks itself, because a
 * setting that keeps undoing what you just asked for is worse than no setting at all. What it turned off comes back
 * when the setting is unticked by hand.
 */
public final class LightMode {
    /**
     * Modules whose whole job is decoration and which pay for it every frame: shaders and post effects, weather and
     * particles, trails and hit effects, the worn ornaments. Seeing through walls is left alone on purpose — that is
     * what the client is for, and a weak computer is no reason to go blind.
     */
    private static final Set<String> HEAVY = Set.of(
        "Bloom", "SSAO", "SSR", "VolumetricLight", "MotionBlur", "Caustics", "AtmosphericFog", "BlackholeFog",
        "SkyShader", "NightSky", "Shader", "GrassWind", "ChunkAnimator", "DynamicLights", "ItemPhysics",
        "Snow", "Rain", "CustomWeather", "WetWorld", "GlassVapor", "Sparkles", "Trails", "JumpCircles",
        "Breadcrumbs", "Footprints", "Cubes", "Flower", "JoinWave", "Ambient", "Bunnies", "SpawnHeatmap",
        "Afterimage", "KitsuneTails", "InvokerSpheres", "Svyatach", "Wings", "ChinaHat", "HandShader",
        "ElytraEffects", "SwingAnimation", "HitParticles", "ImpactFx", "HitShockwave", "HitRipple",
        "CritLightning", "TotemPopFx", "Kirisute", "DamageInk", "FortniteDamage", "DeathAnimation", "KillEffect"
    );

    /** What this turned off, so unticking by hand puts it back exactly as it was. */
    private static final Set<Module> SUSPENDED = new LinkedHashSet<>();
    private static boolean switching;

    private LightMode() {
    }

    public static void install() {
        Ruhtles.EVENT_BUS.subscribe(LightMode.class);
    }

    public static boolean heavy(Module module) {
        return HEAVY.contains(module.name);
    }

    /** Switches the heavy modules off, or puts back the ones this had switched off. */
    public static void apply(boolean on) {
        if (Ruhtles.MODULES == null) return;
        switching = true;
        try {
            if (on) {
                SUSPENDED.clear();
                for (Module module : Ruhtles.MODULES.getAll()) {
                    if (!module.isEnabled() || !heavy(module)) continue;
                    SUSPENDED.add(module);
                    module.setEnabled(false);
                }
            } else {
                for (Module module : SUSPENDED) module.setEnabled(true);
                SUSPENDED.clear();
            }
        } finally {
            switching = false;
        }
    }

    @EventHandler
    private static void onToggle(ModuleToggleEvent event) {
        // Turning one of them back on is a clear answer to the question the setting asks, so the setting gives way.
        if (switching || !event.enabled || !heavy(event.module)) return;
        SUSPENDED.remove(event.module);
        dev.features.misc.Optimization.releaseWeakPc();
    }
}
