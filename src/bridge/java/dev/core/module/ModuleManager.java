package dev.core.module;

import dev.boot.Ruhtles;
import dev.core.event.game.KeyAction;
import dev.core.event.game.KeyEvent;
import dev.features.combat.aura.AttackAura;
import dev.features.movement.AutoSprint;
import dev.features.player.FreeLook;
import dev.features.visuals.screen.ClickGui;
import dev.features.visuals.world.Ambient;
import dev.features.visuals.world.AspectRatio;
import dev.features.visuals.self.AntiAim;
import dev.features.visuals.esp.ArrowTrails;
import dev.features.visuals.esp.BlockHighlight;
import dev.features.visuals.self.ChinaHat;
import dev.features.visuals.screen.Crosshair;
import dev.features.visuals.hit.HitParticles;
import dev.features.visuals.world.ItemPhysics;
import dev.features.visuals.hit.KillEffect;
import dev.features.visuals.world.JumpCircles;
import dev.features.visuals.world.JoinWave;
import dev.features.visuals.world.Shader;
import dev.features.visuals.self.SwingAnimation;
import dev.features.visuals.esp.Chams;
import dev.features.visuals.screen.NoOverlay;
import dev.features.combat.AimAssist;
import dev.features.visuals.self.Afterimage;
import dev.features.visuals.world.Footprints;
import dev.features.visuals.world.GrassWind;
import dev.features.visuals.world.Flower;
import dev.features.visuals.hit.CritLightning;
import dev.features.visuals.hit.DamageVignette;
import dev.features.visuals.world.MotionBlur;
import dev.features.visuals.hit.HitShockwave;
import dev.features.visuals.world.SSR;
import dev.features.visuals.world.SSAO;
import dev.features.visuals.world.Caustics;
import dev.features.visuals.world.VolumetricLight;
import dev.features.visuals.world.AtmosphericFog;
import dev.features.visuals.world.NightSky;
import dev.features.visuals.world.SkyShader;
import dev.features.visuals.world.DynamicLights;
import dev.features.visuals.world.RTXSounds;
import dev.features.visuals.world.Bloom;
import dev.features.visuals.self.HandShader;
import dev.features.visuals.self.ElytraEffects;
import dev.features.visuals.world.Sparkles;
import dev.features.visuals.self.Wings;
import dev.features.visuals.esp.Glow;
import dev.features.visuals.self.Svyatach;
import dev.features.visuals.hit.DamageInk;
import dev.features.visuals.hit.ComboKanji;
import dev.features.visuals.hit.Kirisute;
import dev.features.visuals.hit.HitRipple;
import dev.features.visuals.self.KitsuneTails;
import dev.features.visuals.hit.DeathEffect;
import dev.features.visuals.hit.DeathAnimation;
import dev.features.visuals.world.GlassVapor;
import dev.features.visuals.world.Rain;
import dev.features.visuals.camera.Zoom;
import dev.features.visuals.esp.ArrowPredict;
import dev.features.visuals.esp.ItemESP;
import dev.features.visuals.esp.Nametags;
import dev.features.visuals.esp.ESP;
import dev.features.visuals.world.CustomTime;
import dev.features.visuals.world.CustomWeather;
import dev.features.visuals.screen.Notifications;
import dev.features.visuals.world.Sounds;
import dev.features.visuals.esp.TargetESP;
import dev.features.visuals.world.Trails;
import dev.features.visuals.world.WorldColor;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ModuleManager {
    private final List<Module> modules = new ArrayList<>();
    private final Map<Class<? extends Module>, Module> byClass = new HashMap<>();
    private final Map<Category, List<Module>> byCategory = new EnumMap<>(Category.class);

    public ModuleManager() {
        for (Category category : Category.values()) byCategory.put(category, new ArrayList<>());

        add(new AttackAura());
        add(new dev.features.combat.TriggerBot());
        add(new dev.features.combat.ElytraTarget());
        add(new dev.features.combat.AutoWeapon());
        add(new dev.features.combat.BowAimbot());
        add(new dev.features.combat.AutoSwap());
        add(new dev.features.combat.AutoGapple());
        add(new dev.features.combat.AutoSoup());
        add(new dev.features.combat.FriendsModule());
        add(new dev.features.combat.Teams());
        add(new dev.features.combat.AntiBot());
        add(new AutoSprint());
        add(new dev.features.movement.GuiMove());
        add(new dev.features.movement.AutoWalk());
        add(new dev.features.movement.AntiAFK());
        add(new dev.features.movement.SafeWalk());
        add(new dev.features.movement.NoFall());
        add(new dev.features.movement.Timer());
        add(new dev.features.movement.TimerBurst());
        add(new dev.features.movement.NoWeb());
        add(new dev.features.movement.NoSlow());
        add(new dev.features.movement.Parkour());
        add(new dev.features.movement.Step());
        add(new dev.features.movement.TargetStrafe());
        add(new dev.features.movement.BoatFly());
        add(new dev.features.movement.Strafe());
        add(new dev.features.movement.Speed());
        add(new dev.features.movement.AirStuck());
        add(new dev.features.combat.JumpReset());
        add(new dev.features.combat.AutoCrystal());
        add(new dev.features.combat.AutoAnchor());
        add(new dev.features.combat.explosive.CrystalAura());
        add(new dev.features.combat.explosive.AnchorAura());
        add(new dev.features.combat.explosive.TargetPearl());
        add(new dev.features.rw.RwHelper());
        add(new dev.features.rw.RWFixer());
        add(new dev.features.rw.AhHelper());
        add(new dev.features.rw.LootTracker());
        add(new dev.features.combat.AutoMace());
        add(new dev.features.combat.AutoWeb());
        add(new dev.features.combat.Criticals());
        add(new dev.features.combat.Velocity());
        add(new dev.features.combat.NoFriendDamage());
        add(new dev.features.player.AutoFarm());
        add(new dev.features.player.LeafCutter());
        add(new dev.features.combat.MobFarm());
        add(new dev.features.player.AuctionHelper());
        add(new dev.features.movement.ElytraSwap());
        add(new dev.features.movement.AutoFirework());
        add(new dev.features.movement.ElytraHelper());
        add(new FreeLook());
        add(new dev.features.player.AutoTool());
        add(new dev.features.player.AutoArmor());
        add(new dev.features.player.AutoTotem());
        add(new dev.features.player.ChestStealer());
        add(new dev.features.player.InventoryCleaner());
        add(new dev.features.player.ShulkerPreview());
        add(new dev.features.player.ItemScroller());
        add(new dev.features.player.AutoExp());
        add(new dev.features.player.AutoLeave());
        add(new dev.features.afk.AfkGuard());
        add(new dev.features.chain.TaskChain());
        add(new dev.features.player.AutoEat());
        add(new dev.features.player.AutoPot());
        add(new dev.features.misc.ClickHelper());
        add(new dev.features.player.AutoAccept());
        add(new dev.features.player.AutoRespawn());
        add(new dev.features.player.AutoFish());
        add(new dev.features.player.FreeCam());
        add(new dev.features.player.FakeLag());
        add(new dev.features.player.Backtrack());
        add(new dev.features.player.NoPush());
        add(new dev.features.player.FastPlace());
        add(new ClickGui());
        add(new ChinaHat());
        add(new dev.features.visuals.self.InvokerSpheres());
        add(new dev.features.visuals.world.TNTTimer());
        add(new dev.features.visuals.hit.TotemPopFx());
        add(new dev.features.visuals.hit.FortniteDamage());
        add(new dev.features.visuals.screen.LowHP());
        add(new dev.features.visuals.world.BlackholeFog());
        add(new dev.features.visuals.self.BackItem());
        add(new dev.features.visuals.world.Cubes());
        add(new dev.features.visuals.world.WetWorld());
        add(new dev.features.visuals.world.WaterSplash());
        add(new dev.features.visuals.screen.DynamicIsland());
        add(new dev.features.combat.PotionTracker());
        add(new dev.features.misc.FlagDetector());
        add(new dev.features.misc.AutoMessage());
        add(new dev.features.misc.Panic());
        add(new dev.features.misc.IRC());
        add(new dev.features.player.LockSlot());
        add(new dev.features.player.Nuker());
        add(new dev.features.player.AutoBrew());
        add(new dev.features.combat.AutoClicker());
        add(new dev.features.movement.AutoDodge());
        add(new dev.features.combat.ShiftTap());
        add(new dev.features.visuals.TrapTimer());
        add(new dev.features.misc.AutoJoin());
        add(new dev.features.visuals.newyear.NewYear());
        add(new AntiAim());
        add(new Trails());
        add(new dev.features.visuals.world.Breadcrumbs());
        add(new JumpCircles());
        add(new JoinWave());
        add(new dev.features.visuals.world.SpawnHeatmap());
        add(new dev.features.visuals.world.FarmPlanner());
        add(new dev.features.visuals.esp.BossLens());
        add(new dev.features.warden.AutoWarden());
        add(new Shader());
        add(new HitParticles());
        add(new KillEffect());
        add(new TargetESP());
        add(new NoOverlay());
        add(new AimAssist());
        add(new Afterimage());
        add(new Footprints());
        add(new GrassWind());
        add(new Flower());
        add(new CritLightning());
        add(new DamageVignette());
        add(new MotionBlur());
        add(new HitShockwave());
        add(new SSR());
        add(new SSAO());
        add(new Caustics());
        add(new VolumetricLight());
        add(new AtmosphericFog());
        add(new NightSky());
        add(new SkyShader());
        add(new DynamicLights());
        add(new RTXSounds());
        add(new Bloom());
        add(new HandShader());
        add(new ElytraEffects());
        add(new Sparkles());
        add(new Wings());
        add(new Svyatach());
        add(new DamageInk());
        add(new ComboKanji());
        add(new Kirisute());
        add(new HitRipple());
        add(new KitsuneTails());
        add(new DeathEffect());
        add(new Zoom());
        add(new AspectRatio());
        add(new ArrowPredict());
        add(new ItemESP());
        add(new dev.features.visuals.esp.StorageESP());
        add(new dev.features.visuals.esp.Search());
        add(new Nametags());
        add(new dev.features.visuals.Bunnies());
        add(new dev.features.visuals.PvpItemHelper());
        add(new dev.features.misc.ClientSpoof());
        add(new dev.features.misc.AutoAuth());
        add(new dev.features.misc.AutoClanInvest());
        add(new dev.features.player.ClanUpgrade());
        add(new dev.features.player.AppleFarmer());
        add(new dev.features.player.FastEXP());
        add(new dev.features.misc.AutoDeliver());
        add(new dev.features.player.ItemCrafter());
        add(new dev.features.misc.AutoCaptcha());
        add(new dev.features.visuals.warden.WardenESP());
        add(new dev.features.visuals.StructureInfo());
        add(new dev.features.visuals.StyleBaritone());
        add(new dev.features.events.EventTracker());
        add(new dev.features.events.Markers());
        add(new dev.features.autosell.AutoSell());
        add(new ESP());
        add(new dev.features.visuals.esp.ScoreboardHealth());
        add(new dev.features.visuals.esp.SeeInvisible());
        add(new dev.features.visuals.self.ViewModel());
        add(new dev.features.visuals.world.FullBright());
        add(new dev.features.visuals.esp.Arrows());
        add(new dev.features.visuals.hit.ImpactFx());
        add(new dev.features.pizza.visuals.NoCherry());
        add(new dev.features.pizza.visuals.CherryESP());
        add(new dev.features.pizza.visuals.Bomb());
        add(new dev.features.pizza.visuals.WeaponESP());
        add(new dev.features.pizza.visuals.WeaponView());
        add(new dev.features.pizza.visuals.SkinChanger());
        add(new dev.features.pizza.legitbot.AimBot());
        add(new dev.features.pizza.legitbot.TriggerBot());
        add(new dev.features.pizza.legitbot.Wallbang());
        add(new dev.features.pizza.ragebot.AirStrafe());
        add(new dev.features.pizza.ragebot.BunnyHop());
        add(new dev.features.pizza.ragebot.AutoStrafe());
        add(new dev.features.pizza.ragebot.RageBot());
        add(new dev.features.pizza.ragebot.AutoScope());
        add(new dev.features.pizza.ragebot.AntiAims());
        add(new dev.features.pizza.ragebot.NoRecoil());
        add(new dev.features.pizza.legitbot.AutoStop());
        add(new dev.features.pizza.ragebot.FastStop());
        add(new dev.features.pizza.visuals.GrenadeHelper());
        new dev.features.visuals.self.Cape();
        add(new dev.features.pizza.visuals.HitMarker());
        add(new dev.features.pizza.visuals.HitTracer());
        add(new dev.features.pizza.visuals.GrenadePredict());
        add(new dev.features.pizza.visuals.SoundESP());
        add(new dev.features.pizza.misc.CombatLogger());
        add(new dev.features.pizza.ragebot.PeekReturn());
        add(new dev.features.pizza.ragebot.DoubleTap());
        dev.features.pizza.logic.CherryCombat.init();
        add(new CustomTime());
        add(new CustomWeather());
        add(new Sounds());
        add(new Notifications());
        add(new Ambient());
        add(new dev.features.visuals.world.ChunkAnimator());
        add(new dev.features.visuals.world.Snow());
        add(new dev.features.music.FloatingLyrics());
        add(new ArrowTrails());
        add(new Crosshair());
        add(new BlockHighlight());
        add(new ItemPhysics());
        add(new SwingAnimation());
        add(new dev.features.characters.style.CharacterStyleModule());
        add(new WorldColor());
        add(new Rain());
        add(new DeathAnimation());
        add(new GlassVapor());
        add(new dev.features.map.Gps());
        add(new dev.features.claude.Claude());
        add(new dev.features.misc.StreamerMode());
        add(new dev.features.misc.AutoReconnect());
        add(new dev.features.misc.ChatTranslator());
        add(new dev.features.misc.DeathInfo());
        add(new dev.features.misc.StaffAlert());
        add(new dev.features.misc.TotemPops());
        add(new dev.features.misc.CherryDebug());
        add(new dev.features.misc.Macros());
        add(new dev.features.misc.ScreenshotHelper());
        add(new dev.features.recorder.RecorderModule());
        add(new dev.features.misc.Optimization());
        add(new dev.features.multi.MultiAccount());

        for (Module module : modules) {
            if (module.enabledByDefault()) module.setEnabled(true);
        }

        Ruhtles.EVENT_BUS.subscribe(this);
    }

    private void add(Module module) {
        if (byClass.putIfAbsent(module.getClass(), module) != null) {
            throw new IllegalStateException("Module " + module.name + " is already registered");
        }

        modules.add(module);
        byCategory.get(module.category).add(module);
    }

    private int revision;

    /** Grows on every runtime register/unregister, screens that cache per-module state compare it to resync. */
    public int revision() {
        return revision;
    }

    /**
     * Adds a module at runtime (user scripts, dev.scripting). Script modules share one class, so they are kept out of
     * the by-class index and looked up by name. Returns false when the name is already taken. Game thread only.
     */
    public boolean register(Module module) {
        if (byName(module.name) != null) return false;
        modules.add(module);
        byCategory.get(module.category).add(module);
        revision++;
        return true;
    }

    /** Disables and removes a module added with {@link #register}. Game thread only. */
    public boolean unregister(Module module) {
        if (byClass.get(module.getClass()) == module) return false;
        if (!modules.remove(module)) return false;
        module.setEnabled(false);
        byCategory.get(module.category).remove(module);
        revision++;
        return true;
    }

    public @org.jetbrains.annotations.Nullable Module byName(String name) {
        for (Module module : modules) {
            if (module.name.equalsIgnoreCase(name)) return module;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    public <T extends Module> T get(Class<T> klass) {
        T module = (T) byClass.get(klass);
        if (module == null) throw new IllegalArgumentException(klass.getSimpleName() + " is not registered");
        return module;
    }

    public List<Module> getAll() {
        return Collections.unmodifiableList(modules);
    }

    private static final java.util.Set<String> PIZZA_WHITELIST = java.util.Set.of(
        "GuiMove", "AutoSprint", "FreeCam", "FreeLook",
        "CherryDebug",
        "ClickGui", "Notifications", "Sounds", "NoOverlay", "Backtrack", "Ambient", "Crosshair", "CustomTime", "CustomWeather",
        "GlassVapor", "JumpCircles", "JoinWave", "Snow", "Rain", "WaterSplash", "Shader", "SwingAnimation", "Trails", "WorldColor",
        "Zoom", "AspectRatio", "ChinaHat", "Claude", "KitsuneTails", "Sparkles", "Svyatach", "AntiAim",
        "SSR", "SSAO", "Caustics", "VolumetricLight", "AtmosphericFog", "NightSky", "DynamicLights", "RTXSounds", "Bloom");

    public boolean available(Module module) {
        ClickGui gui = get(ClickGui.class);
        boolean pizza = gui != null && gui.mode.is("CherryPizza");
        if (module.getClass().getPackageName().startsWith("dev.features.pizza")) return pizza;
        if (module.category == Category.LEGITBOT || module.category == Category.RAGEBOT) return pizza;
        if (!pizza) return true;
        return PIZZA_WHITELIST.contains(module.getClass().getSimpleName());
    }

    public List<Module> get(Category category) {
        List<Module> list = category == null ? null : byCategory.get(category);
        return list == null ? List.of() : Collections.unmodifiableList(list);
    }

    @EventHandler
    private void onMouse(dev.core.event.game.MouseButtonEvent event) {
        if (event.button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT
            || event.button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) return;
        bindPressed(dev.core.module.setting.KeybindSetting.mouse(event.button), event.action);
    }

    @EventHandler
    private void onKey(KeyEvent event) {
        bindPressed(event.key, event.action);
    }

    private void bindPressed(int key, KeyAction action) {
        KeyEvent event = new KeyEvent();
        event.key = key;
        event.action = action;
        if (event.action == KeyAction.Release) {
            for (Module module : modules) {
                if (module.bind.matches(event.key) && module.bindMode.is("Hold") && module.isEnabled()) module.toggle();
            }
            return;
        }
        if (event.action != KeyAction.Press) return;
        var open = Minecraft.getInstance().gui.screen();
        if (open instanceof net.minecraft.client.gui.screens.TitleScreen || open instanceof net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen) {
            dev.features.visuals.screen.ClickGui gui = get(dev.features.visuals.screen.ClickGui.class);
            if (gui != null && gui.bind.matches(event.key)) gui.toggle();
            return;
        }
        if (open != null) return;

        for (Module module : modules) {
            if (!module.bind.matches(event.key) || !available(module)) continue;
            if (module.bindMode.is("Hold")) {
                if (!module.isEnabled()) module.toggle();
            } else {
                module.toggle();
            }
        }
    }
}
