package dev.core.cloud;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** The ruhtles cloud on the VDS: configs shared by a short code and the IRC chat (server in tools/cloud). */
public final class CloudApi {
    private static final String SERVER = "http://65.108.13.123:8088/api/";
    private static final String TOKEN = "4ff8300fef8cdf43ed88da95e06c8488";
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private CloudApi() {
    }

    public static final class CloudException extends IOException {
        public final int status;

        public CloudException(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    private static HttpRequest.Builder request(String path, int timeoutSeconds) {
        return HttpRequest.newBuilder(URI.create(SERVER + path)).timeout(Duration.ofSeconds(timeoutSeconds)).header("X-Ruhtles", TOKEN);
    }

    private static String send(HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() / 100 != 2) throw new CloudException(response.statusCode(), "HTTP " + response.statusCode());
        return response.body();
    }

    /** Uploads a config share code and returns its short code. */
    public static String uploadConfig(String shareCode) throws IOException, InterruptedException {
        String body = send(request("configs", 20).POST(HttpRequest.BodyPublishers.ofString(shareCode, StandardCharsets.UTF_8)).build());
        return com.google.gson.JsonParser.parseString(body).getAsJsonObject().get("code").getAsString();
    }

    public static String downloadConfig(String code) throws IOException, InterruptedException {
        return send(request("configs/" + URLEncoder.encode(code.trim().toUpperCase(java.util.Locale.ROOT), StandardCharsets.UTF_8), 20).GET().build());
    }

    public static void sendChat(String name, String text) throws IOException, InterruptedException {
        com.google.gson.JsonObject json = new com.google.gson.JsonObject();
        json.addProperty("name", name);
        json.addProperty("text", text);
        send(request("irc/send", 15).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json.toString(), StandardCharsets.UTF_8)).build());
    }

    /** Waits up to 25 seconds for chat messages after {@code since}. */
    public static com.google.gson.JsonObject poll(long since, String name) throws IOException, InterruptedException {
        String body = send(request("irc/poll?since=" + since + "&name=" + URLEncoder.encode(name, StandardCharsets.UTF_8), 40).GET().build());
        return com.google.gson.JsonParser.parseString(body).getAsJsonObject();
    }
}
