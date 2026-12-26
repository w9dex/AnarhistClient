package dev.features.afk;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public final class Messenger {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles-afk");
    private static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(8)).build();
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ruhtles-afk-messenger");
        t.setDaemon(true);
        return t;
    });

    public record Target(boolean telegram, String token, String chatId, boolean discord, String webhook) {
        boolean telegramReady() {
            return telegram && !token.isBlank() && !chatId.isBlank();
        }

        boolean discordReady() {
            return discord && webhook.startsWith("https://");
        }

        public boolean any() {
            return telegramReady() || discordReady();
        }
    }

    private Messenger() {
    }

    public static void send(Target target, String text, boolean screenshot, @Nullable Consumer<String> result) {
        if (!target.any()) {
            if (result != null) result.accept("no messenger is set up");
            return;
        }
        if (screenshot) capture(png -> POOL.execute(() -> deliver(target, text, png, result)));
        else POOL.execute(() -> deliver(target, text, null, result));
    }

    private static void deliver(Target target, String text, byte @Nullable [] png, @Nullable Consumer<String> result) {
        StringBuilder errors = new StringBuilder();
        if (target.telegramReady()) {
            String error = png != null ? telegramPhoto(target, text, png) : telegramText(target.token, target.chatId, text);
            if (error != null) errors.append("Telegram: ").append(error).append(' ');
        }
        if (target.discordReady()) {
            String error = discord(target.webhook, text, png);
            if (error != null) errors.append("Discord: ").append(error);
        }
        if (!errors.isEmpty()) LOGGER.warn("AFK Guard message failed: {}", errors);
        if (result != null) result.accept(errors.isEmpty() ? null : errors.toString().strip());
    }

    public static void capture(Consumer<byte @Nullable []> done) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            try {
                var target = mc.gameRenderer.mainRenderTarget();
                int scale = target.width > 1600 && target.width % 2 == 0 && target.height % 2 == 0 ? 2 : 1;
                Screenshot.takeScreenshot(target, scale, image -> {
                    byte[] bytes = null;
                    try (NativeImage img = image) {
                        Path file = Files.createTempFile("ruhtles-afk", ".png");
                        img.writeToFile(file);
                        bytes = Files.readAllBytes(file);
                        Files.deleteIfExists(file);
                    } catch (Exception e) {
                        LOGGER.warn("AFK Guard screenshot failed", e);
                    }
                    byte[] out = bytes;
                    CompletableFuture.runAsync(() -> done.accept(out), POOL);
                });
            } catch (RuntimeException e) {
                LOGGER.warn("AFK Guard screenshot failed", e);
                CompletableFuture.runAsync(() -> done.accept(null), POOL);
            }
        });
    }

    static @Nullable String telegramText(String token, String chatId, String text) {
        String body = "chat_id=" + enc(chatId) + "&text=" + enc(text) + "&disable_web_page_preview=true";
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.telegram.org/bot" + token.strip() + "/sendMessage"))
            .timeout(Duration.ofSeconds(15))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return run(request);
    }

    private static @Nullable String telegramPhoto(Target target, String text, byte[] png) {
        Multipart form = new Multipart();
        form.field("chat_id", target.chatId);
        form.field("caption", text.length() > 1000 ? text.substring(0, 1000) : text);
        form.file("photo", "screen.png", "image/png", png);
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.telegram.org/bot" + target.token.strip() + "/sendPhoto"))
            .timeout(Duration.ofSeconds(30))
            .header("Content-Type", form.contentType())
            .POST(HttpRequest.BodyPublishers.ofByteArray(form.finish())).build();
        String error = run(request);
        return error == null ? null : telegramText(target.token, target.chatId, text);
    }

    private static @Nullable String discord(String webhook, String text, byte @Nullable [] png) {
        JsonObject payload = new JsonObject();
        payload.addProperty("username", "Ruhtles AFK Guard");
        payload.addProperty("content", text.length() > 1900 ? text.substring(0, 1900) : text);
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(webhook.strip())).timeout(Duration.ofSeconds(30));
        if (png == null) {
            builder.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(payload.toString()));
        } else {
            Multipart form = new Multipart();
            form.field("payload_json", payload.toString());
            form.file("files[0]", "screen.png", "image/png", png);
            builder.header("Content-Type", form.contentType()).POST(HttpRequest.BodyPublishers.ofByteArray(form.finish()));
        }
        return run(builder.build());
    }

    static @Nullable JsonArray updates(String token, long offset) {
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.telegram.org/bot" + token.strip() + "/getUpdates?timeout=25&offset=" + offset
                + "&allowed_updates=%5B%22message%22%5D"))
            .timeout(Duration.ofSeconds(40)).GET().build();
        try {
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) return null;
            JsonElement root = JsonParser.parseString(response.body());
            if (!root.isJsonObject() || !root.getAsJsonObject().get("ok").getAsBoolean()) return null;
            return root.getAsJsonObject().getAsJsonArray("result");
        } catch (Exception e) {
            return null;
        }
    }

    private static @Nullable String run(HttpRequest request) {
        try {
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int code = response.statusCode();
            if (code >= 200 && code < 300) return null;
            String body = response.body();
            return "HTTP " + code + (body == null ? "" : ": " + (body.length() > 160 ? body.substring(0, 160) : body));
        } catch (Exception e) {
            return e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static final class Multipart {
        private final String boundary = "----ruhtles" + UUID.randomUUID().toString().replace("-", "");
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        void field(String name, String value) {
            write("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n");
            write(value);
            write("\r\n");
        }

        void file(String name, String filename, String type, byte[] data) {
            write("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"; filename=\"" + filename + "\"\r\nContent-Type: " + type + "\r\n\r\n");
            out.writeBytes(data);
            write("\r\n");
        }

        byte[] finish() {
            write("--" + boundary + "--\r\n");
            return out.toByteArray();
        }

        String contentType() {
            return "multipart/form-data; boundary=" + boundary;
        }

        private void write(String s) {
            out.writeBytes(s.getBytes(StandardCharsets.UTF_8));
        }
    }
}
