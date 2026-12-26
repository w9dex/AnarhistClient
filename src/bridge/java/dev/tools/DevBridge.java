package dev.tools;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.boot.Ruhtles;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Module;
import dev.core.module.setting.Setting;
import dev.core.event.bus.EventHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.Scoreboard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.Writer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public final class  DevBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/bridge");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final int PORT = Integer.getInteger("ruhtles.bridge.port", 7777);
    private static final DevBridge INSTANCE = new DevBridge();

    private HttpServer server;
    private volatile PrintWriter packetLog;

    private DevBridge() {
    }

    public static DevBridge get() {
        return INSTANCE;
    }

    public void init() {
        boolean wanted = FabricLoader.getInstance().isDevelopmentEnvironment() || Boolean.getBoolean("ruhtles.bridge");
        if (!wanted || server != null) return;
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 0);
            server.setExecutor(Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "ruhtles bridge");
                thread.setDaemon(true);
                return thread;
            }));
            server.createContext("/", this::handle);
            server.start();
            Ruhtles.EVENT_BUS.subscribe(this);
            LOGGER.info("Dev bridge on http://127.0.0.1:{}", PORT);
        } catch (IOException e) {
            LOGGER.warn("Dev bridge could not start on port {}", PORT, e);
        }
    }

    public void stop() {
        if (server == null) return;
        server.stop(0);
        server = null;
    }

    private void handle(HttpExchange exchange) throws IOException {
        Map<String, String> query = query(exchange.getRequestURI().getRawQuery());
        String path = exchange.getRequestURI().getPath();
        JsonElement answer;
        int status = 200;
        try {
            answer = route(path, query);
        } catch (Exception e) {
            status = 500;
            JsonObject error = new JsonObject();
            error.addProperty("error", e.toString());
            answer = error;
        }
        byte[] body = GSON.toJson(answer).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private JsonElement route(String path, Map<String, String> q) throws Exception {
        return switch (path) {
            case "/", "/help" -> new JsonPrimitive("state entities inventory screen ui modules module set chat click look connect key debug tune rec close gui screenshot packets dump files");
            case "/state" -> onClient(this::state);
            case "/entities" -> onClient(() -> entities(Double.parseDouble(q.getOrDefault("r", "32"))));
            case "/inventory" -> onClient(this::inventory);
            case "/screen" -> onClient(this::screen);
            case "/ui" -> onClient(this::ui);
            case "/modules" -> onClient(this::modules);
            case "/module" -> onClient(() -> module(q.get("name"), q.get("on")));
            case "/set" -> onClient(() -> set(q.get("module"), q.get("setting"), q.get("value")));
            case "/chat" -> onClient(() -> chat(q.getOrDefault("text", "")));
            case "/cmd" -> onClient(() -> clientCommand(q.getOrDefault("text", "")));
            case "/world" -> onClient(() -> openWorld(q.getOrDefault("name", "New World")));
            case "/click" -> onClient(() -> click(Integer.parseInt(q.getOrDefault("slot", "0")), Integer.parseInt(q.getOrDefault("button", "0")),
                q.getOrDefault("type", "PICKUP")));
            case "/look" -> onClient(() -> look(Float.parseFloat(q.getOrDefault("yaw", "0")), Float.parseFloat(q.getOrDefault("pitch", "0"))));
            case "/connect" -> onClient(() -> connect(q.getOrDefault("ip", "")));
            case "/key" -> onClient(() -> key(q.getOrDefault("name", ""), !"false".equals(q.get("down"))));
            case "/debug" -> {
                debug = !"false".equals(q.get("on"));
                yield ok("debug " + debug);
            }
            case "/tune" -> {
                if ("true".equals(q.get("clear"))) Tune.clear();
                q.forEach((k, v) -> {
                    if (!k.equals("clear")) Tune.set(k, Float.parseFloat(v));
                });
                yield GSON.toJsonTree(Tune.all());
            }
            case "/rec" -> onClient(() -> {
                AimRecorder rec = AimRecorder.get();
                String on = q.get("on");
                boolean start = on == null ? !rec.isRecording() : !"false".equals(on);
                return ok(start ? rec.start() : rec.stop());
            });
            case "/close" -> onClient(() -> {
                Minecraft.getInstance().gui.setScreen(null);
                return ok("closed");
            });
            case "/screenshot" -> onClient(this::screenshot);
            case "/gui" -> onClient(() -> gui(q.getOrDefault("page", "menu")));
            case "/packets" -> packets(!"false".equals(q.get("on")));
            case "/dump" -> onClient(this::dump);
            case "/files" -> files();
            default -> throw new IllegalArgumentException("unknown " + path + ", see /help");
        };
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> map = new HashMap<>();
        if (raw == null || raw.isEmpty()) return map;
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            String key = URLDecoder.decode(eq < 0 ? pair : pair.substring(0, eq), StandardCharsets.UTF_8);
            String value = eq < 0 ? "" : URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            map.put(key, value);
        }
        return map;
    }

    private static JsonElement onClient(Supplier<JsonElement> task) throws Exception {
        CompletableFuture<JsonElement> future = new CompletableFuture<>();
        Minecraft.getInstance().execute(() -> {
            try {
                future.complete(task.get());
            } catch (Throwable e) {
                future.completeExceptionally(e);
            }
        });
        return future.get(5, TimeUnit.SECONDS);
    }

    private static JsonObject ok(String message) {
        JsonObject json = new JsonObject();
        json.addProperty("ok", message);
        return json;
    }

    private static DynamicOps<JsonElement> ops() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? JsonOps.INSTANCE : mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
    }

    private static JsonElement text(Component component) {
        JsonObject json = new JsonObject();
        if (component == null) return json;
        json.addProperty("text", component.getString());
        ComponentSerialization.CODEC.encodeStart(ops(), component).result().ifPresent(full -> json.add("json", full));
        return json;
    }

    private static JsonElement item(ItemStack stack) {
        JsonObject json = new JsonObject();
        if (stack == null || stack.isEmpty()) return json;
        json.addProperty("name", stack.getHoverName().getString());
        json.addProperty("count", stack.getCount());
        json.addProperty("item", stack.getItem().toString());
        ItemStack.CODEC.encodeStart(ops(), stack).result().ifPresent(full -> json.add("full", full));
        return json;
    }

    private static JsonArray vec(double x, double y, double z) {
        JsonArray array = new JsonArray();
        array.add(Math.round(x * 100) / 100.0);
        array.add(Math.round(y * 100) / 100.0);
        array.add(Math.round(z * 100) / 100.0);
        return array;
    }

    private JsonElement state() {
        Minecraft mc = Minecraft.getInstance();
        JsonObject json = new JsonObject();
        json.addProperty("fps", mc.getFps());
        JsonObject render2d = new JsonObject();
        for (int pass = 0; pass < 2; pass++) {
            int[] stats = dev.gfx.canvas.Renderer2D.get().passStats(pass == 0);
            JsonObject o = new JsonObject();
            o.addProperty("instances", stats[0]);
            o.addProperty("culled", stats[1]);
            o.addProperty("drawCalls", stats[2]);
            o.addProperty("blurChains", stats[3]);
            render2d.add(pass == 0 ? "hud" : "overlay", o);
        }
        json.add("render2d", render2d);
        if (mc.getCurrentServer() != null) json.addProperty("server", mc.getCurrentServer().ip);
        Screen screen = mc.gui.screen();
        if (screen != null) {
            json.addProperty("screen", screen.getClass().getName());
            json.add("screenTitle", text(screen.getTitle()));
        }
        if (mc.player == null || mc.level == null) return json;
        json.addProperty("name", mc.player.getGameProfile().name());
        json.addProperty("dimension", mc.level.dimension().identifier().toString());
        json.add("position", vec(mc.player.getX(), mc.player.getY(), mc.player.getZ()));
        json.addProperty("yaw", mc.player.getYRot());
        json.addProperty("pitch", mc.player.getXRot());
        json.addProperty("health", mc.player.getHealth());
        json.addProperty("food", mc.player.getFoodData().getFoodLevel());
        json.addProperty("selectedSlot", mc.player.getInventory().getSelectedSlot());
        if (mc.gameMode != null) json.addProperty("gameMode", mc.gameMode.getPlayerMode().getName());
        JsonArray effects = new JsonArray();
        for (MobEffectInstance effect : mc.player.getActiveEffects()) {
            effects.add(effect.getEffect().getRegisteredName() + " " + (effect.getAmplifier() + 1) + " " + effect.getDuration() / 20 + "s");
        }
        json.add("effects", effects);
        JsonObject attributes = new JsonObject();
        for (net.minecraft.world.entity.ai.attributes.AttributeInstance instance : mc.player.getAttributes().getSyncableAttributes()) {
            if (instance.getModifiers().isEmpty()) continue;
            JsonArray modifiers = new JsonArray();
            modifiers.add("base " + instance.getBaseValue() + " value " + instance.getValue());
            for (net.minecraft.world.entity.ai.attributes.AttributeModifier modifier : instance.getModifiers()) {
                modifiers.add(modifier.id() + " " + modifier.operation() + " " + modifier.amount());
            }
            attributes.add(instance.getAttribute().getRegisteredName(), modifiers);
        }
        json.add("attributes", attributes);
        json.addProperty("usingItem", mc.player.isUsingItem());
        json.addProperty("sneaking", mc.player.isShiftKeyDown());
        if (mc.hitResult != null) json.addProperty("lookingAt", mc.hitResult.getType() + " " + mc.hitResult.getLocation());
        return json;
    }

    private JsonElement entities(double radius) {
        Minecraft mc = Minecraft.getInstance();
        JsonArray array = new JsonArray();
        if (mc.player == null || mc.level == null) return array;
        for (Entity entity : mc.level.entitiesForRendering()) {
            double distance = entity.distanceTo(mc.player);
            if (distance > radius || entity == mc.player) continue;
            JsonObject json = new JsonObject();
            json.addProperty("id", entity.getId());
            json.addProperty("type", entity.getType().toString());
            json.addProperty("uuid", entity.getUUID().toString());
            json.add("name", text(entity.getName()));
            if (entity.getCustomName() != null) json.add("customName", text(entity.getCustomName()));
            json.add("position", vec(entity.getX(), entity.getY(), entity.getZ()));
            json.addProperty("distance", Math.round(distance * 10) / 10.0);
            json.addProperty("invisible", entity.isInvisible());
            json.addProperty("glowing", entity.isCurrentlyGlowing());
            if (entity.getVehicle() != null) json.addProperty("vehicle", entity.getVehicle().getId());
            if (!entity.getPassengers().isEmpty()) {
                JsonArray passengers = new JsonArray();
                for (Entity passenger : entity.getPassengers()) passengers.add(passenger.getId());
                json.add("passengers", passengers);
            }
            if (entity instanceof Display.TextDisplay display) json.add("displayText", text(display.getText()));
            if (entity instanceof Display.ItemDisplay display) {
                var state = display.itemRenderState();
                json.add("displayItem", item(state != null ? state.itemStack() : display.getSlot(0).get()));
                if (state != null) json.addProperty("itemTransform", state.itemTransform().toString());
            }
            if (entity instanceof Display display) json.add("display", display(display));
            if (entity instanceof Display.BlockDisplay display) json.addProperty("displayBlock", display.getBlockState().toString());
            if (entity instanceof ItemEntity itemEntity) json.add("item", item(itemEntity.getItem()));
            if (entity instanceof LivingEntity living) {
                json.addProperty("health", living.getHealth());
                JsonObject gear = new JsonObject();
                for (EquipmentSlot slot : EquipmentSlot.values()) {
                    ItemStack stack = living.getItemBySlot(slot);
                    if (!stack.isEmpty()) gear.add(slot.getName(), item(stack));
                }
                if (!gear.isEmpty()) json.add("equipment", gear);
            }
            if (entity instanceof ArmorStand stand) json.addProperty("marker", stand.isMarker());
            array.add(json);
        }
        return array;
    }

    private static JsonElement display(Display display) {
        JsonObject json = new JsonObject();
        Display.RenderState state = display.renderState();
        if (state == null) return json;
        com.mojang.math.Transformation transformation = state.transformation().get(1);
        org.joml.Vector3fc t = transformation.translation();
        org.joml.Vector3fc scale = transformation.scale();
        org.joml.Quaternionfc left = transformation.leftRotation();
        org.joml.Quaternionfc right = transformation.rightRotation();
        json.add("translation", vec(t.x(), t.y(), t.z()));
        json.add("scale", vec(scale.x(), scale.y(), scale.z()));
        json.addProperty("leftRotation", left.x() + " " + left.y() + " " + left.z() + " " + left.w());
        json.addProperty("rightRotation", right.x() + " " + right.y() + " " + right.z() + " " + right.w());
        json.addProperty("billboard", state.billboardConstraints().toString());
        json.addProperty("brightness", state.brightnessOverride());
        json.addProperty("glowColor", Integer.toHexString(state.glowColorOverride()));
        json.addProperty("yaw", display.getYRot());
        json.addProperty("pitch", display.getXRot());
        return json;
    }

    private JsonElement inventory() {
        Minecraft mc = Minecraft.getInstance();
        JsonObject json = new JsonObject();
        if (mc.player == null) return json;
        var inventory = mc.player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty()) json.add(String.valueOf(i), item(stack));
        }
        return json;
    }

    private JsonElement screen() {
        Minecraft mc = Minecraft.getInstance();
        JsonObject json = new JsonObject();
        Screen screen = mc.gui.screen();
        if (screen == null) return json;
        json.addProperty("class", screen.getClass().getName());
        json.add("title", text(screen.getTitle()));
        if (screen instanceof AbstractContainerScreen<?> container) {
            json.addProperty("containerId", container.getMenu().containerId);
            json.addProperty("menu", container.getMenu().getClass().getName());
            JsonObject slots = new JsonObject();
            for (Slot slot : container.getMenu().slots) {
                if (slot.hasItem()) slots.add(String.valueOf(slot.index), item(slot.getItem()));
            }
            json.add("slots", slots);
            json.add("carried", item(container.getMenu().getCarried()));
        }
        return json;
    }

    private JsonElement ui() {
        Minecraft mc = Minecraft.getInstance();
        JsonObject json = new JsonObject();
        if (mc.level != null) {
            Scoreboard scoreboard = mc.level.getScoreboard();
            Objective sidebar = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
            if (sidebar != null) {
                JsonObject board = new JsonObject();
                board.add("title", text(sidebar.getDisplayName()));
                JsonArray lines = new JsonArray();
                for (PlayerScoreEntry entry : scoreboard.listPlayerScores(sidebar)) {
                    JsonObject line = new JsonObject();
                    line.addProperty("owner", entry.owner());
                    line.addProperty("value", entry.value());
                    if (entry.display() != null) line.add("display", text(entry.display()));
                    var team = scoreboard.getPlayersTeam(entry.owner());
                    if (team != null) line.add("team", text(net.minecraft.world.scores.PlayerTeam.formatNameForTeam(team, Component.literal(entry.owner()))));
                    lines.add(line);
                }
                board.add("lines", lines);
                json.add("sidebar", board);
            }
        }
        JsonObject hudTexts = new JsonObject();
        for (java.lang.reflect.Field field : mc.gui.hud.getClass().getDeclaredFields()) {
            if (!Component.class.isAssignableFrom(field.getType())) continue;
            try {
                field.setAccessible(true);
                Object value = field.get(mc.gui.hud);
                if (value instanceof Component component) hudTexts.add(field.getName(), text(component));
            } catch (Throwable ignored) {
            }
        }
        json.add("hud", hudTexts);
        JsonArray bars = new JsonArray();
        try {
            Object overlay = mc.gui.hud.getBossOverlay();
            for (java.lang.reflect.Field field : overlay.getClass().getDeclaredFields()) {
                if (!Map.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                for (Object event : ((Map<?, ?>) field.get(overlay)).values()) {
                    if (event instanceof net.minecraft.world.BossEvent boss) {
                        JsonObject bar = new JsonObject();
                        bar.add("name", text(boss.getName()));
                        bar.addProperty("progress", boss.getProgress());
                        bars.add(bar);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        json.add("bossbars", bars);
        if (mc.getConnection() != null) {
            JsonArray tab = new JsonArray();
            for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
                JsonObject player = new JsonObject();
                player.addProperty("name", info.getProfile().name());
                if (info.getTabListDisplayName() != null) player.add("display", text(info.getTabListDisplayName()));
                player.addProperty("ping", info.getLatency());
                tab.add(player);
            }
            json.add("tab", tab);
        }
        return json;
    }

    private JsonElement modules() {
        JsonArray array = new JsonArray();
        for (Module module : Ruhtles.MODULES.getAll()) {
            JsonObject json = new JsonObject();
            json.addProperty("name", module.name);
            json.addProperty("category", module.category.name());
            json.addProperty("enabled", module.isEnabled());
            json.addProperty("bind", module.bind.keyName());
            JsonObject settings = new JsonObject();
            for (Setting<?> setting : module.getSettings()) settings.add(setting.name, setting.save());
            json.add("settings", settings);
            array.add(json);
        }
        return array;
    }

    private static Module find(String name) {
        for (Module module : Ruhtles.MODULES.getAll()) {
            if (module.name.equalsIgnoreCase(name)) return module;
        }
        throw new IllegalArgumentException("no module " + name);
    }

    private JsonElement module(String name, String on) {
        Module module = find(name);
        boolean target = on == null || on.isEmpty() ? !module.isEnabled() : Boolean.parseBoolean(on);
        if (module.isEnabled() != target) module.toggle();
        return ok(module.name + " " + (module.isEnabled() ? "on" : "off"));
    }

    private JsonElement set(String moduleName, String settingName, String value) {
        Module module = find(moduleName);
        for (Setting<?> setting : module.getSettings()) {
            if (!setting.name.equalsIgnoreCase(settingName)) continue;
            JsonElement parsed;
            try {
                parsed = JsonParser.parseString(value);
            } catch (Exception e) {
                parsed = new JsonPrimitive(value);
            }
            if (!setting.load(parsed) && !setting.load(new JsonPrimitive(value))) throw new IllegalArgumentException("bad value " + value);
            return ok(setting.name + " = " + setting.save());
        }
        throw new IllegalArgumentException("no setting " + settingName + " in " + module.name);
    }

    private JsonElement clientCommand(String text) {
        String[] parts = text.strip().split(" +");
        dev.core.command.Command command = dev.boot.Ruhtles.COMMANDS.get(parts[0]);
        if (command == null) throw new IllegalArgumentException("no command " + parts[0]);
        command.run(java.util.Arrays.copyOfRange(parts, 1, parts.length));
        return ok("ran ." + text);
    }

    private JsonElement openWorld(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) throw new IllegalStateException("already in a world");
        mc.createWorldOpenFlows().openWorld(name, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
        return ok("opening " + name);
    }

    private JsonElement chat(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null) throw new IllegalStateException("not connected");
        if (text.startsWith("/")) mc.getConnection().sendCommand(text.substring(1));
        else mc.getConnection().sendChat(text);
        return ok("sent");
    }

    public static volatile boolean debug;

    private JsonElement key(String name, boolean down) {
        var options = Minecraft.getInstance().options;
        net.minecraft.client.KeyMapping key = switch (name) {
            case "forward" -> options.keyUp;
            case "back" -> options.keyDown;
            case "left" -> options.keyLeft;
            case "right" -> options.keyRight;
            case "jump" -> options.keyJump;
            case "sneak" -> options.keyShift;
            case "sprint" -> options.keySprint;
            case "attack" -> options.keyAttack;
            case "use" -> options.keyUse;
            default -> throw new IllegalArgumentException("unknown key " + name);
        };
        key.setDown(down);
        return ok(name + (down ? " down" : " up"));
    }

    private JsonElement connect(String ip) {
        Minecraft mc = Minecraft.getInstance();
        if (ip.isBlank()) throw new IllegalArgumentException("ip is empty");
        if (mc.getConnection() != null) throw new IllegalStateException("already connected, leave first");
        net.minecraft.client.multiplayer.ServerData data = new net.minecraft.client.multiplayer.ServerData("bridge", ip,
                net.minecraft.client.multiplayer.ServerData.Type.OTHER);
        net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new net.minecraft.client.gui.screens.TitleScreen(), mc,
                net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(ip), data, false, null);
        return ok("connecting to " + ip);
    }

    private JsonElement click(int slot, int button, String type) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null) throw new IllegalStateException("no player");
        int container = mc.player.containerMenu.containerId;
        mc.gameMode.handleContainerInput(container, slot, button, ContainerInput.valueOf(type.toUpperCase(Locale.ROOT)), mc.player);
        return ok("clicked " + slot);
    }

    private JsonElement look(float yaw, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) throw new IllegalStateException("no player");
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        return ok("looking " + yaw + " " + pitch);
    }

    private JsonElement gui(String page) {
        Minecraft mc = Minecraft.getInstance();
        Module module = find("ClickGUI");
        if (!(mc.gui.screen() instanceof dev.ui.clickgui.ClickGuiScreen)) module.toggle();
        if (!(mc.gui.screen() instanceof dev.ui.clickgui.ClickGuiScreen screen)) throw new IllegalStateException("the menu did not open");
        switch (page) {
            case "browser" -> screen.showBrowser();
            case "music" -> screen.showMusic(0);
            case "browse" -> screen.showMusic(1);
            case "library" -> screen.showMusic(2);
            default -> {
            }
        }
        return ok("menu on " + page);
    }

    private JsonElement screenshot() {
        Minecraft mc = Minecraft.getInstance();
        CompletableFuture<String> name = new CompletableFuture<>();
        net.minecraft.client.Screenshot.grab(mc.gameDirectory, mc.gameRenderer.mainRenderTarget(), message -> name.complete(message.getString()));
        JsonObject json = ok("screenshot requested");
        json.addProperty("folder", mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().toString());
        return json;
    }

    private static Path dumps() throws IOException {
        Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve("dumps");
        Files.createDirectories(dir);
        return dir;
    }

    private JsonElement dump() {
        JsonObject all = new JsonObject();
        all.add("state", state());
        all.add("entities", entities(64));
        all.add("inventory", inventory());
        all.add("screen", screen());
        all.add("ui", ui());
        try {
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
            Path file = dumps().resolve("dump-" + stamp + ".json");
            Files.writeString(file, GSON.toJson(all));
            return ok(file.toAbsolutePath().toString());
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private JsonElement files() throws IOException {
        JsonArray array = new JsonArray();
        Path downloads = Minecraft.getInstance().gameDirectory.toPath().resolve("downloads");
        if (Files.isDirectory(downloads)) {
            try (var stream = Files.walk(downloads)) {
                stream.filter(Files::isRegularFile).forEach(path -> array.add(path.toAbsolutePath().toString()));
            }
        }
        return array;
    }

    private JsonElement packets(boolean on) throws IOException {
        PrintWriter old = packetLog;
        packetLog = null;
        if (old != null) old.close();
        if (!on) return ok("packet log off");
        Path file = dumps().resolve("packets.log");
        Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8);
        packetLog = new PrintWriter(writer, true);
        return ok(file.toAbsolutePath().toString());
    }

    private void logPacket(String direction, Object packet) {
        PrintWriter log = packetLog;
        if (log == null) return;
        String line = describe(packet);
        if (line.length() > 2000) line = line.substring(0, 2000) + "…";
        log.println(System.currentTimeMillis() + " " + direction + " " + packet.getClass().getSimpleName() + " " + line);
    }

    private static String describe(Object packet) {
        String own = packet.toString();
        if (!own.contains("@" + Integer.toHexString(packet.hashCode()))) return own;
        StringBuilder out = new StringBuilder("{");
        for (Class<?> type = packet.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(packet);
                    String text = value instanceof ItemStack stack ? item(stack).toString() : String.valueOf(value);
                    out.append(field.getName()).append('=').append(text).append(", ");
                } catch (Throwable ignored) {
                }
            }
        }
        return out.append('}').toString();
    }

    @EventHandler
    private void onSend(PacketEvent.Send event) {
        logPacket(">>", event.packet);
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        logPacket("<<", event.packet);
    }
}
