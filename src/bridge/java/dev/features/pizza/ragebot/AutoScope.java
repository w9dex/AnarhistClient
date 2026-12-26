package dev.features.pizza.ragebot;

import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.features.misc.CherryDebug;
import dev.features.pizza.logic.CherrySpread;
import dev.features.pizza.logic.CherryWeapons;
import dev.features.pizza.visuals.NoCherry;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Objects;

public class AutoScope extends Module {
    private final ModeSetting zoomLevel = add(new ModeSetting("Zoom", "Which zoom of a sniper rifle to go to: the first or the second, closer one",
        "First", List.of("First", "Second")));
    private final MultiModeSetting weapons = add(new MultiModeSetting("Weapons", "Which weapons are scoped in before the shot",
        List.of("Snipers", "AUG/SG 553"), "Snipers", "AUG/SG 553"));
    private final NumberSetting unscopeDelay = add(new NumberSetting("Unscope Delay", "Ticks with nobody asking for the scope before it comes off", 6, 0, 40, 1));
    private final BooleanSetting stayScoped = add(new BooleanSetting("Stay Scoped", "Keeps the scope on while a scopable weapon is held", false));
    private final BooleanSetting unscopeOnSwitch = add(new BooleanSetting("Unscope On Switch", "When the held weapon changes, the scope it put on comes off", true));

    private boolean usePressed;
    private int scopeCooldown;
    private boolean autoScoped;
    private int scopeIdle;
    private int autoPresses;
    private int outLeft;
    private boolean requested;
    private String lastWeapon;

    public AutoScope() {
        super("AutoScope", "CherryPizza: scopes a sniper, AUG or SG 553 in before the aim modules shoot", Category.RAGEBOT);
    }

    private static AutoScope module() {
        AutoScope module = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(AutoScope.class);
        return module != null && module.isEnabled() ? module : null;
    }

    public static void request(Object owner) {
        AutoScope module = module();
        if (module != null) module.requested = true;
    }

    public static boolean canShoot() {
        AutoScope module = module();
        return module == null || !module.needsScope();
    }

    public static boolean scoped() {
        if (CherryDebug.sniperHeld()) return CherryDebug.scoped();
        return NoCherry.scoped();
    }

    public static int zoom() {
        AutoScope module = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(AutoScope.class);
        if (module == null || !scoped()) return 0;
        return Math.max(1, Math.min(2, module.autoPresses));
    }

    private boolean scopable(String weapon) {
        if (CherrySpread.sniper(weapon)) return weapons.isEnabled("Snipers");
        if (CherrySpread.scopedRifle(weapon)) return weapons.isEnabled("AUG/SG 553");
        return false;
    }

    private boolean scopableHeld() {
        return CherryDebug.sniperHeld() || scopable(CherryWeapons.held());
    }

    private boolean needsScope() {
        if (CherryDebug.sniperHeld()) return CherryDebug.zoom() < (zoomLevel.is("Second") ? 2 : 1);
        String weapon = CherryWeapons.held();
        if (!scopable(weapon)) return false;
        return !NoCherry.scoped() || autoPresses < wantedPresses(weapon);
    }

    private int wantedPresses(String weapon) {
        return CherrySpread.sniper(weapon) && zoomLevel.is("Second") ? 2 : 1;
    }

    private int pressesOut(String weapon) {
        if (CherryDebug.sniperHeld()) return CherryDebug.zoom() >= 2 ? 1 : 2;
        if (!CherrySpread.sniper(weapon)) return 1;
        return autoPresses >= 2 ? 1 : 2;
    }

    private void forget() {
        autoScoped = false;
        autoPresses = 0;
        outLeft = 0;
        scopeIdle = 0;
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (autoScoped && scoped() && mc.player != null) {
            int presses = outLeft > 0 ? outLeft : pressesOut(CherryWeapons.held());
            for (int i = 0; i < presses; i++) toggleScope(mc, false);
        }
        if (usePressed) {
            mc.options.keyUse.setDown(false);
            usePressed = false;
        }
        forget();
        requested = false;
        lastWeapon = null;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        boolean wanted = requested;
        requested = false;
        if (usePressed) {
            mc.options.keyUse.setDown(false);
            usePressed = false;
        }
        if (scopeCooldown > 0) scopeCooldown--;
        if (mc.player == null) {
            forget();
            lastWeapon = null;
            return;
        }
        String weapon = CherryDebug.sniperHeld() ? "debug" : CherryWeapons.held();
        if (!Objects.equals(weapon, lastWeapon)) {
            lastWeapon = weapon;
            if (unscopeOnSwitch.isEnabled() && autoScoped && scoped() && scopableHeld()) {
                int presses = pressesOut(weapon);
                for (int i = 0; i < presses; i++) toggleScope(mc, false);
            }
            forget();
            return;
        }
        if (!wanted) {
            if (stayScoped.isEnabled() && scopableHeld()) {
                scopeIdle = 0;
                if (!scoped()) forget();
                return;
            }
            if (autoScoped && scoped() && scopeCooldown == 0 && ++scopeIdle >= unscopeDelay.get().intValue()) {
                outLeft = outLeft > 0 ? outLeft : pressesOut(weapon);
                toggleScope(mc, false);
                if (--outLeft <= 0) forget();
            } else if (!scoped()) {
                forget();
            }
            return;
        }
        scopeIdle = 0;
        outLeft = 0;
        if (!scoped()) autoPresses = 0;
        if (!needsScope() || scopeCooldown > 0) return;
        toggleScope(mc, true);
        autoPresses++;
        autoScoped = true;
    }

    private void toggleScope(Minecraft mc, boolean in) {
        scopeCooldown = 10;
        if (CherryDebug.sniperHeld()) {
            CherryDebug.scopeStep();
            return;
        }
        var use = mc.options.keyUse;
        use.setDown(true);
        net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.getKey(use.saveString()));
        usePressed = true;
    }
}
