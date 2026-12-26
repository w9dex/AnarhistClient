package dev.features.music;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.StringJoiner;

public final class MusicHttp {
    public static final String BROWSER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/152.0.0.0 Safari/537.36";
    public static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    private MusicHttp() {
    }

    public static final class StatusException extends IOException {
        public final int status;

        StatusException(int status, String url) {
            super("status " + status + " for " + url.replaceAll("(client_id|token|sign)=[^&]+", "$1=…"));
            this.status = status;
        }
    }

    public static HttpRequest.Builder request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(12)).header("User-Agent", BROWSER_AGENT);
    }

    public static String text(HttpRequest request) throws IOException {
        long started = System.currentTimeMillis();
        try {
            HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            trace(request.method(), request.uri().toString(), response.statusCode(), started);
            if (response.statusCode() / 100 != 2) throw new StatusException(response.statusCode(), request.uri().toString());
            return response.body();
        } catch (IOException e) {
            if (!(e instanceof StatusException)) dev.lib.Trace.warn("http", request.method() + " " + safe(request.uri().toString()) + " failed: " + e);
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
    }

    public static JsonElement json(HttpRequest request) throws IOException {
        return JsonParser.parseString(text(request));
    }

    public static JsonObject object(HttpRequest request) throws IOException {
        return json(request).getAsJsonObject();
    }

    static void trace(String method, String url, int status, long started) {
        dev.lib.Trace.log("http", method + " " + safe(url) + " -> " + status + " in " + (System.currentTimeMillis() - started) + " ms");
    }

    static String safe(String url) {
        String cut = url.replaceAll("(client_id|client_secret|token|access_token|sign|code|s)=[^&]+", "$1=…");
        return cut.length() > 160 ? cut.substring(0, 160) + "…" : cut;
    }

    public static byte[] bytes(String url) throws IOException {
        try {
            HttpResponse<byte[]> response = CLIENT.send(request(url).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() / 100 != 2) throw new StatusException(response.statusCode(), url);
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
    }

    public static String form(Map<String, String> fields) {
        StringJoiner joiner = new StringJoiner("&");
        fields.forEach((key, value) -> joiner.add(encode(key) + "=" + encode(value)));
        return joiner.toString();
    }

    public static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    public static String string(@Nullable JsonObject object, String key) {
        if (object == null) return "";
        JsonElement value = object.get(key);
        return value == null || value.isJsonNull() || !value.isJsonPrimitive() ? "" : value.getAsString();
    }

    public static long number(@Nullable JsonObject object, String key) {
        if (object == null) return -1;
        JsonElement value = object.get(key);
        try {
            return value == null || value.isJsonNull() ? -1 : value.getAsLong();
        } catch (RuntimeException e) {
            return -1;
        }
    }

    public static @Nullable JsonObject object(@Nullable JsonObject object, String key) {
        if (object == null) return null;
        JsonElement value = object.get(key);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
    }

    public static com.google.gson.JsonArray array(@Nullable JsonObject object, String key) {
        if (object == null) return new com.google.gson.JsonArray();
        JsonElement value = object.get(key);
        return value != null && value.isJsonArray() ? value.getAsJsonArray() : new com.google.gson.JsonArray();
    }
}
