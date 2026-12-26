package dev.features.misc;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.platform.win32.Kernel32;
import dev.core.event.game.GameJoinedEvent;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.features.visuals.screen.NoOverlay.Overlay;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

public class Optimization extends Module {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/optimization");

    // Off until asked for: it switches off some fifty modules, and nobody should find half their client dark because
    // the client guessed something about their computer.
    private final BooleanSetting weakPc = add(new BooleanSetting("Weak PC", "One switch for weak computers: the world drawn at 75% resolution and lowered further when frames drop, far mobs animate slower, one item per stack, and every module that only costs frames to look nice switched off. Turn one of them back on and this unticks itself", false)
        .onChange(on -> {
            // The config carries the module states itself, so loading one must not switch anything on or off.
            if (releasingWeakPc || (dev.boot.Ruhtles.CONFIGS != null && dev.boot.Ruhtles.CONFIGS.isLoading())) return;
            dev.optimization.LightMode.apply(on);
        }));
    private final BooleanSetting occlusion = add(new BooleanSetting("Occlusion", "Mobs, items and the like fully behind walls are not drawn. Players, holograms, named and glowing entities and everything ESP, Glow or Chams highlights are always drawn", true));
    private final NumberSetting renderScale = add(new NumberSetting("Render scale", "The world is drawn at this share of the screen resolution and stretched, the interface stays sharp. Lower is blurrier and faster", 100, 50, 100, 5));
    private final NumberSetting backgroundFps = add(new NumberSetting("Background FPS", "Frames a second while the game window is not focused, 0 leaves it as it is", 15, 0, 60, 1));
    private final NumberSetting minimizedFps = add(new NumberSetting("Minimized FPS", "Frames a second while the game is minimized", 1, 1, 10, 1));
    private final BooleanSetting maxFps = add(new BooleanSetting("Max FPS", "The fastest video settings while it is on: no clouds, shadows, smooth lighting, mipmaps, fancy transparency, biome blend or fade, no FPS cap or vsync, render distance at most 8. Your own settings come back when it is turned off", true));
    private final NumberSetting entityRange = add(new NumberSetting("Entity range", "Mobs, items and the like farther than this are not drawn, players always are; 0 off", 48, 0, 256, 8));
    private final NumberSetting particleLimit = add(new NumberSetting("Particle limit", "At most this many particles at once, 0 off", 1000, 0, 16000, 250));
    private final BooleanSetting skipScoreboard = add(new BooleanSetting("Skip scoreboard rendering", "Hides the vanilla sidebar to skip drawing its rows", false));
    private final BooleanSetting skipBossBars = add(new BooleanSetting("Skip boss bar rendering", "Hides the vanilla boss bars to skip drawing their overlays", false));
    private final BooleanSetting cavaRendering = add(new BooleanSetting("Cava rendering", "Enables the original Cava rendering options", false));
    private final BooleanSetting skipFireOverlay = add(new BooleanSetting("Skip fire overlay", "Skips the first-person fire overlay", true)
        .visibleWhen(cavaRendering::isEnabled));
    private final BooleanSetting skipLavaFog = add(new BooleanSetting("Skip lava fog", "Skips the dense fog under lava", true)
        .visibleWhen(cavaRendering::isEnabled));
    private final BooleanSetting skipScreenEffects = add(new BooleanSetting("Skip screen effects", "Skips the in-wall texture, nausea, blindness and darkness rendering", true)
        .visibleWhen(cavaRendering::isEnabled));
    private final BooleanSetting skipActivation = add(new BooleanSetting("Skip activation animation", "Skips the floating item animation, including the totem", true)
        .visibleWhen(cavaRendering::isEnabled));
    private final BooleanSetting skipHandSway = add(new BooleanSetting("Skip hand sway", "Skips the delayed hand rotation when turning the camera", true)
        .visibleWhen(cavaRendering::isEnabled));
    private final BooleanSetting skipHurtShake = add(new BooleanSetting("Skip camera shake", "Skips the camera tilt when taking damage", true)
        .visibleWhen(cavaRendering::isEnabled));
    private final BooleanSetting skipCameraCollision = add(new BooleanSetting("Skip camera collision", "Skips the third-person camera collision check", false)
        .visibleWhen(cavaRendering::isEnabled));
    private final BooleanSetting smartGc = add(new BooleanSetting("Smart GC", "Collects garbage on the loading screen of a world and while minimized, never during play", true));
    private final BooleanSetting priority = add(new BooleanSetting("Priority", "Windows: the game process above other programs, the render thread first", true));
    private final BooleanSetting slowFarAnimation = add(new BooleanSetting("Slow far animation", "Mobs and players farther than 16 blocks change pose 20 times a second instead of every frame; far movement looks a bit jerky", false));
    private final BooleanSetting oneItemPerStack = add(new BooleanSetting("One item per stack", "A stack lying on the ground is drawn as one item instead of up to five copies", false));
    private final BooleanSetting bestCores = add(new BooleanSetting("Best cores", "Keeps the game on the fastest cores: Intel P-cores or the big-cache cores of Ryzen X3D. Does nothing when all cores are alike", false)
        .visibleWhen(dev.optimization.BestCores::available));
    private final BooleanSetting timer = add(new BooleanSetting("Timer", "Windows: the system timer at 1 ms, the frame limiter sleeps exactly and frames come evenly", true));

    private static final float WEAK_SCALE = 0.75f;
    private static final int WEAK_TARGET_FPS = 60;
    private static final int RESTING_TICK_EVERY = 20;
    private static final double RESTING_MOTION = 1.0e-5;

    private static volatile Optimization instance;
    private static boolean releasingWeakPc;
    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase().contains("win");

    private boolean timerSet;
    private boolean maxFpsSet;
    private boolean prioritySet;
    private int renderPriority = Thread.NORM_PRIORITY;
    private long lastGc;
    private boolean gcOnJoin;

    @Override
    public boolean enabledByDefault() {
        return true;
    }

    public Optimization() {
        super("Optimization", "Background FPS, entity range, particle limit, smart garbage collection, priority and timer", Category.MISC);
        instance = this;
    }

    /**
     * Unticks Weak PC because the player turned one of the modules it had switched off back on. The rest stay off:
     * putting them all back would undo a choice nobody made.
     */
    public static void releaseWeakPc() {
        Optimization module = instance;
        if (module == null || !module.weakPc.isEnabled()) return;
        releasingWeakPc = true;
        try {
            module.weakPc.set(false);
        } finally {
            releasingWeakPc = false;
        }
        dev.game.ChatUtil.info("Weak PC off: you turned a module back on that it had switched off");
    }

    private static Optimization active() {
        Optimization module = instance;
        return module != null && module.isEnabled() ? module : null;
    }

    public static int frameLimit(int vanilla) {
        Optimization module = active();
        if (module == null) return vanilla;
        Minecraft mc = Minecraft.getInstance();
        var window = mc.getWindow();
        if (window.isIconified()) return Math.min(vanilla, module.minimizedFps.get().intValue());
        int background = module.backgroundFps.get().intValue();
        if (background > 0 && !window.isFocused()) return Math.min(vanilla, background);
        return vanilla;
    }

    public static boolean shouldDraw(Entity entity, double camX, double camY, double camZ) {
        Optimization module = active();
        if (module == null) return true;
        double range = module.entityRange.get();
        if (range <= 0 || entity instanceof Player) return true;
        return entity.distanceToSqr(camX, camY, camZ) <= range * range;
    }

    public static boolean occlusion(Entity entity) {
        Optimization module = active();
        if (module == null || !module.occlusion.isEnabled()) return false;
        if (entity instanceof Player || entity instanceof net.minecraft.world.entity.Display || entity.shouldShowName()) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && (entity.hasIndirectPassenger(mc.player) || entity == mc.getCameraEntity())) return false;
        if (mc.shouldEntityAppearGlowing(entity)) return false;
        return dev.features.visuals.esp.Chams.colorFor(entity) == 0;
    }

    public static boolean skipsScoreboard() {
        Optimization module = active();
        return module != null && module.skipScoreboard.isEnabled();
    }

    public static boolean skipsBossBars() {
        Optimization module = active();
        return module != null && module.skipBossBars.isEnabled();
    }

    private static @Nullable Optimization cavaSettings() {
        Optimization module = active();
        return module != null && module.cavaRendering.isEnabled() ? module : null;
    }

    public static boolean skipsCavaOverlay(Overlay overlay) {
        Optimization module = cavaSettings();
        if (module == null) return false;
        return switch (overlay) {
            case IN_WALL, NAUSEA, BLINDNESS, DARKNESS -> module.skipScreenEffects.isEnabled();
            case LAVA_FOG -> module.skipLavaFog.isEnabled();
            case TOTEM -> module.skipActivation.isEnabled();
            case HURT_CAM -> module.skipHurtShake.isEnabled();
            case CAMERA_CLIP -> module.skipCameraCollision.isEnabled();
            default -> false;
        };
    }

    public static boolean skipsFireOverlay() {
        Optimization module = cavaSettings();
        return module != null && module.skipFireOverlay.isEnabled();
    }

    public static boolean skipsHandSway() {
        Optimization module = cavaSettings();
        return module != null && module.skipHandSway.isEnabled();
    }

    public static boolean running() {
        return active() != null;
    }

    public static boolean slowFarAnimation() {
        Optimization module = active();
        return module != null && (module.slowFarAnimation.isEnabled() || module.weakPc.isEnabled());
    }

    public static boolean oneItemPerStack() {
        Optimization module = active();
        return module != null && (module.oneItemPerStack.isEnabled() || module.weakPc.isEnabled());
    }

    private void applyScale() {
        float scale = renderScale.get().floatValue() / 100f;
        if (weakPc.isEnabled()) scale = Math.min(scale, WEAK_SCALE);
        dev.optimization.RenderScale.configure(scale, weakPc.isEnabled(), WEAK_TARGET_FPS);
    }

    public static boolean resting(net.minecraft.world.entity.item.ItemEntity item) {
        if (active() == null || !item.level().isClientSide() || !item.onGround() || item.isInWater()) return false;
        if (item.getDeltaMovement().horizontalDistanceSqr() > RESTING_MOTION) return false;
        return (item.tickCount + item.getId()) % RESTING_TICK_EVERY != 0;
    }

    public static boolean roomForParticle(int count) {
        Optimization module = active();
        if (module == null) return true;
        int limit = module.particleLimit.get().intValue();
        return limit <= 0 || count < limit;
    }

    @Override
    protected void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            applyPriority(priority.isEnabled());
            applyTimer(timer.isEnabled());
            applyMaxFps(maxFps.isEnabled());
        });
    }

    @Override
    protected void onDisable() {
        Minecraft.getInstance().execute(() -> {
            applyPriority(false);
            applyTimer(false);
            applyMaxFps(false);
            dev.optimization.BestCores.renderThread(false);
            dev.optimization.RenderScale.configure(1, false, 60);
        });
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (priority.isEnabled() != prioritySet) applyPriority(priority.isEnabled());
        if (timer.isEnabled() != timerSet) applyTimer(timer.isEnabled());
        if (maxFps.isEnabled() != maxFpsSet) applyMaxFps(maxFps.isEnabled());
        dev.optimization.BestCores.renderThread(bestCores.isEnabled());
        applyScale();
        if (!smartGc.isEnabled()) return;

        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        if (gcOnJoin && mc.level != null) {
            gcOnJoin = false;
            collect("world loaded");
            return;
        }
        if (mc.getWindow().isIconified() && now - lastGc > 60_000 && heapUse() > 0.75) collect("minimized, heap full");
    }

    @EventHandler
    private void onJoin(GameJoinedEvent event) {
        gcOnJoin = true;
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        if (smartGc.isEnabled()) collect("left the world");
    }

    private void collect(String why) {
        lastGc = System.currentTimeMillis();
        long before = usedMb();
        System.gc();
        LOGGER.info("Collected garbage ({}): {} MB -> {} MB", why, before, usedMb());
    }

    private interface WinMM extends Library {
        int timeBeginPeriod(int period);

        int timeEndPeriod(int period);
    }

    private static WinMM winmm;

    private void applyTimer(boolean on) {
        if (!WINDOWS || on == timerSet) return;
        try {
            if (winmm == null) winmm = Native.load("winmm", WinMM.class);
            if (on) winmm.timeBeginPeriod(1);
            else winmm.timeEndPeriod(1);
            timerSet = on;
        } catch (Throwable e) {
            LOGGER.warn("Could not change the system timer", e);
            timerSet = on;
        }
    }

    private static final int NORMAL_PRIORITY_CLASS = 0x20;
    private static final int ABOVE_NORMAL_PRIORITY_CLASS = 0x8000;

    private void applyPriority(boolean on) {
        if (on == prioritySet) return;
        Thread render = Thread.currentThread();
        if (on) {
            renderPriority = render.getPriority();
            render.setPriority(Thread.MAX_PRIORITY);
        } else {
            render.setPriority(renderPriority);
        }
        if (WINDOWS) {
            try {
                Kernel32 kernel = Kernel32.INSTANCE;
                kernel.SetPriorityClass(kernel.GetCurrentProcess(), new com.sun.jna.platform.win32.WinDef.DWORD(on ? ABOVE_NORMAL_PRIORITY_CLASS : NORMAL_PRIORITY_CLASS));
            } catch (Throwable e) {
                LOGGER.warn("Could not change the process priority", e);
            }
        }
        prioritySet = on;
    }

    private static long usedMb() {
        Runtime runtime = Runtime.getRuntime();
        return (runtime.totalMemory() - runtime.freeMemory()) >> 20;
    }

    private static double heapUse() {
        Runtime runtime = Runtime.getRuntime();
        return (runtime.totalMemory() - runtime.freeMemory()) / (double) runtime.maxMemory();
    }

    private record Tweak(String key, net.minecraft.client.OptionInstance<?> option, Object fast) {
    }

    private List<Tweak> tweaks(net.minecraft.client.Options o) {
        int distance = Math.min(o.renderDistance().get(), 8);
        return List.of(
            new Tweak("clouds", o.cloudStatus(), net.minecraft.client.CloudStatus.OFF),
            new Tweak("shadows", o.entityShadows(), false),
            new Tweak("smoothLighting", o.ambientOcclusion(), false),
            new Tweak("transparency", o.improvedTransparency(), false),
            new Tweak("cutoutLeaves", o.cutoutLeaves(), true),
            new Tweak("mipmaps", o.mipmapLevels(), 0),
            new Tweak("biomeBlend", o.biomeBlendRadius(), 0),
            new Tweak("fadeIn", o.chunkSectionFadeInTime(), 0.0),
            new Tweak("vignette", o.vignette(), false),
            new Tweak("vsync", o.enableVsync(), false),
            new Tweak("fpsLimit", o.framerateLimit(), 260),
            new Tweak("menuBlur", o.menuBackgroundBlurriness(), 0),
            new Tweak("chunkUpdates", o.prioritizeChunkUpdates(), net.minecraft.client.PrioritizeChunkUpdates.NONE),
            new Tweak("renderDistance", o.renderDistance(), distance));
    }

    private static java.nio.file.Path backupFile() {
        return net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().resolve("ruhtles").resolve("optimization_backup.txt");
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private void applyMaxFps(boolean on) {
        if (on == maxFpsSet) return;
        Minecraft mc = Minecraft.getInstance();
        net.minecraft.client.Options options = mc.options;
        java.nio.file.Path file = backupFile();
        try {
            if (on) {
                if (!java.nio.file.Files.exists(file)) {
                    List<String> lines = new ArrayList<>();
                    for (Tweak tweak : tweaks(options)) {
                        Object value = tweak.option().get();
                        lines.add(tweak.key() + "=" + (value instanceof Enum<?> e ? e.name() : String.valueOf(value)));
                    }
                    java.nio.file.Files.createDirectories(file.getParent());
                    java.nio.file.Files.write(file, lines);
                }
                for (Tweak tweak : tweaks(options)) ((net.minecraft.client.OptionInstance) tweak.option()).set(tweak.fast());
            } else if (java.nio.file.Files.exists(file)) {
                java.util.Map<String, String> saved = new java.util.HashMap<>();
                for (String line : java.nio.file.Files.readAllLines(file)) {
                    int split = line.indexOf('=');
                    if (split > 0) saved.put(line.substring(0, split), line.substring(split + 1));
                }
                for (Tweak tweak : tweaks(options)) {
                    String value = saved.get(tweak.key());
                    if (value == null) continue;
                    Object current = tweak.option().get();
                    Object back = current instanceof Boolean ? (Object) Boolean.parseBoolean(value)
                        : current instanceof Integer ? (Object) Integer.parseInt(value)
                        : current instanceof Double ? (Object) Double.parseDouble(value)
                        : current instanceof Enum<?> e ? Enum.valueOf(e.getDeclaringClass(), value) : null;
                    if (back != null) ((net.minecraft.client.OptionInstance) tweak.option()).set(back);
                }
                java.nio.file.Files.delete(file);
            }
            options.save();
        } catch (Exception e) {
            LOGGER.warn("Could not change the video settings", e);
        }
        maxFpsSet = on;
    }
}
