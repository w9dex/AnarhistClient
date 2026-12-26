package dev.features.pizza.visuals;

import dev.boot.Ruhtles;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import java.util.Set;

public class NoCherry extends Module {
    private static final Set<String> SMOKE_MODELS = Set.of("878a9ff04dc5c833", "c311cb98515820ef");

    private final BooleanSetting antiF5 = add(new BooleanSetting("Anti F5", "The thing on your head is not drawn on you", true));
    private final BooleanSetting flashNotify = add(new BooleanSetting("Flash Alert", "A notification when you get flashed", true));
    private final BooleanSetting antiFlash = add(new BooleanSetting("Anti Flash", "The white flash over the screen is not drawn", true));
    private final BooleanSetting noScope = add(new BooleanSetting("No Scope", "The black sniper scope mask is not drawn", false));
    private final BooleanSetting keepCross = add(new BooleanSetting("Custom Scope", "No Scope draws its own scope lines while you are scoped, fading out like in CS cheats", false)
        .visibleWhen(this.noScope::isEnabled).alias("Keep Cross"));
    private final dev.core.module.setting.ColorSetting scopeColor = add(new dev.core.module.setting.ColorSetting("Scope Color", "", 0xFFFFFFFF)
        .visibleWhen(() -> this.noScope.isEnabled() && this.keepCross.isEnabled()));
    private final dev.core.module.setting.NumberSetting scopeGap = add(new dev.core.module.setting.NumberSetting("Scope Gap", "Space between the middle and the lines", 6, 0, 40, 1)
        .visibleWhen(() -> this.noScope.isEnabled() && this.keepCross.isEnabled()));
    private final dev.core.module.setting.NumberSetting scopeLength = add(new dev.core.module.setting.NumberSetting("Scope Length", "How far the lines reach, a share of the screen", 0.35, 0.05, 1, 0.05)
        .visibleWhen(() -> this.noScope.isEnabled() && this.keepCross.isEnabled()));
    private final dev.core.module.setting.NumberSetting scopeThickness = add(new dev.core.module.setting.NumberSetting("Scope Thickness", "", 1, 0.5, 4, 0.5)
        .visibleWhen(() -> this.noScope.isEnabled() && this.keepCross.isEnabled()));
    private final dev.ui.kit.Animation scopeIn = new dev.ui.kit.Animation(0);
    private long scopeFrame;
    private final BooleanSetting noCrosshair = add(new BooleanSetting("No Crosshair", "The server's crosshair in its HUD is not drawn", false));
    private final dev.core.module.setting.ModeSetting smoke = add(new dev.core.module.setting.ModeSetting("Smoke",
        "Smoke clouds: as they are, see-through, or not drawn at all", "Off", java.util.List.of("Off", "See-through", "Hide")));
    private final dev.core.module.setting.NumberSetting smokeAlpha = add(new dev.core.module.setting.NumberSetting("Smoke Opacity", "How solid a see-through smoke stays",
        0.2, 0.05, 0.8, 0.05).visibleWhen(() -> this.smoke.is("See-through")));

    public NoCherry() {
        super("NoCherry", "CherryPizza: anti F5, anti flash, no smoke", Category.RENDER);
    }

    @Override
    public boolean enabledByDefault() {
        return true;
    }

    private static final char FLASH_GLYPH = (char) 0xEC6A;
    private static final String SCOPE_GLYPHS = "";

    public static boolean scoped() {
        if (dev.features.misc.CherryDebug.scoped()) return true;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui == null) return false;
        try {
            for (Object field : bossEvents(mc)) {
                if (field instanceof net.minecraft.world.BossEvent boss && containsScope(boss.getName().getString())) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static Iterable<?> bossEvents(Minecraft mc) throws IllegalAccessException {
        Object overlay = mc.gui.hud.getBossOverlay();
        for (java.lang.reflect.Field field : overlay.getClass().getDeclaredFields()) {
            if (!java.util.Map.class.isAssignableFrom(field.getType())) continue;
            field.setAccessible(true);
            return ((java.util.Map<?, ?>) field.get(overlay)).values();
        }
        return java.util.List.of();
    }

    private static boolean containsScope(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (SCOPE_GLYPHS.indexOf(text.charAt(i)) >= 0) return true;
        }
        return false;
    }

    private static Set<Character> crosshairGlyphs;
    private static Object crosshairFrom;

    private static Set<Character> crosshairGlyphs() {
        Object resources = Minecraft.getInstance().getResourceManager();
        if (crosshairGlyphs != null && crosshairFrom == resources) return crosshairGlyphs;
        crosshairFrom = resources;
        Set<Character> glyphs = new java.util.HashSet<>();
        try {
            var resource = Minecraft.getInstance().getResourceManager().getResource(Identifier.fromNamespaceAndPath("glyphs", "font/font.json"));
            if (resource.isPresent()) {
                try (var reader = resource.get().openAsReader()) {
                    var font = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
                    for (var element : font.getAsJsonArray("providers")) {
                        var provider = element.getAsJsonObject();
                        if (!provider.has("file") || !provider.get("file").getAsString().startsWith("cstrike:dialog/crosshair_span")) continue;
                        for (var line : provider.getAsJsonArray("chars")) for (char c : line.getAsString().toCharArray()) glyphs.add(c);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        crosshairGlyphs = glyphs;
        return glyphs;
    }

    public static net.minecraft.network.chat.Component filterBossName(net.minecraft.network.chat.Component name) {
        NoCherry module = active();
        if (module == null) return name;
        boolean scope = module.noScope.isEnabled() && containsScope(name.getString());
        boolean cross = module.noCrosshair.isEnabled();
        boolean flash = false;
        if (!scope && !cross && !flash) return name;
        Set<Character> crossGlyphs = cross ? crosshairGlyphs() : Set.of();
        net.minecraft.network.chat.MutableComponent out = net.minecraft.network.chat.Component.empty();
        name.visit((style, text) -> {
            StringBuilder kept = new StringBuilder(text.length());
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                boolean scopePart = scope && SCOPE_GLYPHS.indexOf(c) >= 0;
                if (!scopePart && !crossGlyphs.contains(c) && !(flash && c == FLASH_GLYPH)) kept.append(c);
            }
            if (!kept.isEmpty()) out.append(net.minecraft.network.chat.Component.literal(kept.toString()).withStyle(style));
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        return out;
    }

    private static final float SMOKE_SECONDS = 18;
    private final java.util.Map<Integer, Long> puffSeen = new java.util.HashMap<>();

    @dev.core.event.bus.EventHandler
    private void onTick(dev.core.event.game.TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = System.currentTimeMillis();
        java.util.Set<Integer> puffs = new java.util.HashSet<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Display.ItemDisplay display && smokePuff(display)) {
                puffs.add(entity.getId());
                puffSeen.putIfAbsent(entity.getId(), now);
            }
        }
        puffSeen.keySet().retainAll(puffs);
        boolean flashed = false;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Display.ItemDisplay display && flashModel(display) && entity.distanceTo(mc.player) < 6) flashed = true;
        }
        if (flashed && !wasFlashed && flashNotify.isEnabled()) dev.features.visuals.screen.Notifications.show("Flashed", "A flash hit you", true);
        wasFlashed = flashed;
    }

    private boolean wasFlashed;

    public static boolean blocksTitle(net.minecraft.network.chat.Component title) {
        NoCherry module = active();
        if (module == null || title.getString().indexOf(FLASH_GLYPH) < 0) return false;
        if (module.flashNotify.isEnabled() && !Minecraft.getInstance().isSameThread()) {
            Minecraft.getInstance().execute(() -> dev.features.visuals.screen.Notifications.show("Flashed", "A flash hit you", true));
        }
        return module.antiFlash.isEnabled();
    }

    private static final Set<String> FLASH_ITEMS = Set.of("snow_block", "snow", "powder_snow", "white_concrete", "white_wool", "white_stained_glass");

    public static boolean hidesFlash(Display.ItemDisplay display) {
        NoCherry module = active();
        return module != null && module.antiFlash.isEnabled() && flashModel(display);
    }

    private static boolean flashModel(Display.ItemDisplay display) {
        Display.ItemDisplay.ItemRenderState state = display.itemRenderState();
        return state != null && FLASH_ITEMS.contains(BuiltInRegistries.ITEM.getKey(state.itemStack().getItem()).getPath());
    }

    private static boolean bossHas(char glyph) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui == null) return false;
        try {
            for (Object event : bossEvents(mc)) {
                if (event instanceof net.minecraft.world.BossEvent boss && boss.getName().getString().indexOf(glyph) >= 0) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private void drawScope(dev.gfx.canvas.Renderer2D r) {
        long now = System.nanoTime();
        float delta = scopeFrame == 0 ? 0 : Math.min((now - scopeFrame) / 1.0e9f, 0.05f);
        scopeFrame = now;
        boolean on = noScope.isEnabled() && keepCross.isEnabled() && scoped();
        float raw = scopeIn.update(on ? 1 : 0, delta, 6);
        if (raw <= 0.01f) return;
        float shown = 1 - (float) Math.pow(1 - Math.min(1, raw), 4);
        float cx = r.width() / 2;
        float cy = r.height() / 2;
        float gap = scopeGap.getFloat() + 18 * (1 - shown);
        float length = Math.min(r.width(), r.height()) / 2 * scopeLength.getFloat() * (0.35f + 0.65f * shown);
        float t = scopeThickness.getFloat();
        float round = t / 2;
        int solid = dev.lib.Color.multiplyAlpha(scopeColor.getColor(), shown);
        int clear = dev.lib.Color.withAlpha(scopeColor.getColor(), 0);
        r.gradient(cx + gap, cy - t / 2, length, t, round, solid, clear, clear, solid);
        r.gradient(cx - gap - length, cy - t / 2, length, t, round, clear, solid, solid, clear);
        r.gradient(cx - t / 2, cy + gap, t, length, round, solid, solid, clear, clear);
        r.gradient(cx - t / 2, cy - gap - length, t, length, round, clear, clear, solid, solid);
    }

    @dev.core.event.bus.EventHandler
    private void onHud(dev.core.event.render.RenderHudEvent event) {
        drawScope(event.renderer);
    }

    private static NoCherry active() {
        NoCherry module = Ruhtles.MODULES.get(NoCherry.class);
        return module != null && module.isEnabled() ? module : null;
    }

    public static void strip(Entity entity, EntityRenderState state) {
        NoCherry module = active();
        if (module == null || !module.antiF5.isEnabled() || entity != Minecraft.getInstance().player) return;
        if (state instanceof HumanoidRenderState humanoid) {
            humanoid.headEquipment = ItemStack.EMPTY;
            humanoid.headItem.clear();
            humanoid.wornHeadType = null;
            humanoid.wornHeadProfile = null;
        }
    }

    public static boolean smokePuff(Display.ItemDisplay display) {
        Display.ItemDisplay.ItemRenderState state = display.itemRenderState();
        if (state == null) return false;
        Identifier model = state.itemStack().get(DataComponents.ITEM_MODEL);
        return model != null && SMOKE_MODELS.contains(model.getPath()) && display.getVehicle() == null;
    }

    public static void seeThrough(Entity entity, EntityRenderState state) {
    }

    @dev.core.event.bus.EventHandler
    private void onWorld(dev.core.event.render.WorldRenderEvent event) {
        if (!smoke.is("See-through") || puffSeen.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        java.util.List<java.util.List<net.minecraft.world.phys.Vec3>> clouds = new java.util.ArrayList<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!puffSeen.containsKey(entity.getId())) continue;
            net.minecraft.world.phys.Vec3 pos = entity.getPosition(event.partialTicks);
            if (entity instanceof Display display && display.renderState() != null) {
                var t = display.renderState().transformation().get(1).translation();
                pos = pos.add(t.x(), t.y(), t.z());
            }
            java.util.List<net.minecraft.world.phys.Vec3> cloud = null;
            for (var c : clouds) {
                if (c.getFirst().distanceToSqr(pos) < 25) {
                    cloud = c;
                    break;
                }
            }
            if (cloud == null) clouds.add(cloud = new java.util.ArrayList<>());
            cloud.add(pos);
        }
        dev.gfx.world.World3D.Mesh mesh = event.world.mesh(dev.gfx.world.World3D.Layer.FILL);
        int color = dev.lib.Color.withAlpha(0xFFC8C2B8, smokeAlpha.getFloat());
        int edge = dev.lib.Color.withAlpha(0xFFC8C2B8, 0);
        for (var cloud : clouds) {
            net.minecraft.world.phys.Vec3 center = net.minecraft.world.phys.Vec3.ZERO;
            for (var p : cloud) center = center.add(p);
            center = center.scale(1.0 / cloud.size());
            double radius = 1;
            for (var p : cloud) radius = Math.max(radius, p.distanceTo(center) + 0.8);
            sphere(mesh, center, Math.min(radius, 6), color, edge);
        }
        mesh.submit();
    }

    private static void sphere(dev.gfx.world.World3D.Mesh mesh, net.minecraft.world.phys.Vec3 center, double radius, int color, int clear) {
        Minecraft mc = Minecraft.getInstance();
        net.minecraft.world.phys.Vec3 camera = mc.gameRenderer.mainCamera().position();
        int rings = 12;
        int sides = 20;
        for (int i = 0; i < rings; i++) {
            double a0 = Math.PI * i / rings;
            double a1 = Math.PI * (i + 1) / rings;
            for (int j = 0; j < sides; j++) {
                double b0 = Math.PI * 2 * j / sides;
                double b1 = Math.PI * 2 * (j + 1) / sides;
                net.minecraft.world.phys.Vec3[] p = {
                    point(center, radius, a0, b0), point(center, radius, a0, b1), point(center, radius, a1, b1), point(center, radius, a1, b0)
                };
                int[] c = new int[4];
                for (int k = 0; k < 4; k++) {
                    net.minecraft.world.phys.Vec3 normal = p[k].subtract(center).normalize();
                    net.minecraft.world.phys.Vec3 view = camera.subtract(p[k]).normalize();
                    float facing = (float) Math.abs(normal.dot(view));
                    c[k] = dev.lib.Color.lerp(clear, color, facing * facing);
                }
                mesh.quad(p[0], c[0], p[1], c[1], p[2], c[2], p[3], c[3]);
            }
        }
    }

    private static net.minecraft.world.phys.Vec3 point(net.minecraft.world.phys.Vec3 center, double radius, double a, double b) {
        return center.add(Math.sin(a) * Math.cos(b) * radius, Math.cos(a) * radius, Math.sin(a) * Math.sin(b) * radius);
    }

    public static boolean hides(Entity entity) {
        if (!(entity instanceof Display.ItemDisplay display)) return false;
        NoCherry module = active();
        if (module == null) return false;
        Display.ItemDisplay.ItemRenderState state = display.itemRenderState();
        if (state == null) return false;
        ItemStack stack = state.itemStack();
        if (!module.smoke.is("Off") && smokePuff(display)) return true;
        return false;
    }
}
