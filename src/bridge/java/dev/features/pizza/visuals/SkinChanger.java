package dev.features.pizza.visuals;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.event.bus.EventHandler;
import dev.gfx.world.WeaponPreview;
import dev.features.pizza.logic.CherryPlayers;
import dev.features.pizza.logic.CherryWeapons;
import dev.features.pizza.logic.WeaponSkins;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

public class SkinChanger extends Module {
    public final MultiModeSetting scopes = add(new MultiModeSetting("Apply To", "Whose weapons get the skins",
        List.of("Own", "Players", "Dropped"), "Own"));
    public final ModeSetting team = add(new ModeSetting("Team", "Which team's skins you use; Auto tells it by the server's team or the weapons only one side buys",
        "Auto", List.of("Auto", "CT", "T")));

    private static final int MARK = 0x00C0FFEF;

    private static volatile @Nullable SkinChanger instance;
    private static int current;

    public SkinChanger() {
        super("SkinChanger", "CherryPizza: skins for the weapons, only you see them; pick them on the Skins page of the menu", Category.RENDER);
        instance = this;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        WeaponSkins.flush();
        CherryWeapons.packScanned();
    }

    public WeaponSkins.Team myTeam() {
        if (team.is("CT")) return WeaponSkins.Team.CT;
        if (team.is("T")) return WeaponSkins.Team.T;
        return WeaponSkins.detectTeam();
    }

    private static int contextOf(WeaponSkins.Team team) {
        return team == WeaponSkins.Team.CT ? WeaponSkins.CT : WeaponSkins.T;
    }

    public static @Nullable SkinChanger active() {
        SkinChanger module = instance;
        return module != null && module.isEnabled() ? module : null;
    }

    public static int contextFor(Display.ItemDisplay display) {
        WeaponSkins.flush();
        if (display == WeaponPreview.entity()) return WeaponSkins.PREVIEW;
        SkinChanger module = active();
        if (module == null || CherryWeapons.weaponOf(display) == null) return 0;
        Minecraft mc = Minecraft.getInstance();
        WeaponSkins.Team mine = module.myTeam();
        Entity vehicle = display.getVehicle();
        if (vehicle != null && vehicle == mc.player) return module.scopes.isEnabled("Own") ? contextOf(mine) : 0;
        if (vehicle == null) return module.scopes.isEnabled("Dropped") ? contextOf(mine) : 0;
        if (!module.scopes.isEnabled("Players")) return 0;
        CherryPlayers.Rig rig = CherryPlayers.get().rigOf(vehicle);
        if (rig == null) return 0;
        WeaponSkins.Team other = mine == WeaponSkins.Team.CT ? WeaponSkins.Team.T : WeaponSkins.Team.CT;
        return contextOf(rig.teammate ? mine : other);
    }

    public static void beginTestGun() {
        SkinChanger module = active();
        current = module != null && module.scopes.isEnabled("Own") ? contextOf(module.myTeam()) : 0;
    }

    public static void begin(int context) {
        current = context;
    }

    public static void end() {
        current = 0;
    }

    public static int[] markTints(int[] tints) {
        if (current == 0) return tints;
        int[] marked = Arrays.copyOf(tints, tints.length + 2);
        marked[tints.length] = current;
        marked[tints.length + 1] = MARK;
        return marked;
    }

    public static int contextOf(int[] tints) {
        int n = tints.length;
        if (n >= 2 && tints[n - 1] == WeaponView.MARK) n -= 2;
        return n >= 2 && tints[n - 1] == MARK ? tints[n - 2] : 0;
    }
}
