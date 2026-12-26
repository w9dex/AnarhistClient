package dev.core.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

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
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Signs in to a Microsoft account with the device code flow and turns it into a Minecraft session:
 * Microsoft (live.com) -> Xbox Live -> XSTS -> Minecraft services. The client id is the public
 * live.com app that allows device codes for Xbox sign-in, the same one other launchers and proxies use.
 */
public final class MicrosoftAuth {
    private static final String CLIENT_ID = "00000000441cc96b";
    private static final String SCOPE = "service::user.auth.xboxlive.com::MBI_SSL";
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    private MicrosoftAuth() {
    }

    /** What the player has to do: open the page and type the code. */
    public record DeviceCode(String userCode, String deviceCode, String verificationUri, int interval, long expiresAt) {
        public String link() {
            return "https://www.microsoft.com/link?otc=" + userCode;
        }
    }

    /** A signed in Minecraft account. {@code refreshToken} keeps it signed in next time. */
    public record Session(String name, UUID uuid, String accessToken, String refreshToken, String xuid) {
    }

    public static final class AuthException extends Exception {
        public AuthException(String message) {
            super(message);
        }
    }

    public static DeviceCode requestCode() throws IOException, InterruptedException, AuthException {
        JsonObject json = postForm("https://login.live.com/oauth20_connect.srf", Map.of(
            "client_id", CLIENT_ID, "scope", SCOPE, "response_type", "device_code"));
        if (!json.has("user_code")) throw new AuthException("Microsoft did not give a code");
        return new DeviceCode(json.get("user_code").getAsString(), json.get("device_code").getAsString(),
            json.has("verification_uri") ? json.get("verification_uri").getAsString() : "https://www.microsoft.com/link",
            json.has("interval") ? json.get("interval").getAsInt() : 5,
            System.currentTimeMillis() + (json.has("expires_in") ? json.get("expires_in").getAsLong() : 900) * 1000);
    }

    /** Waits until the player has entered the code, then signs in to Minecraft. */
    public static Session awaitLogin(DeviceCode code, Consumer<String> status) throws IOException, InterruptedException, AuthException {
        while (System.currentTimeMillis() < code.expiresAt) {
            Thread.sleep(Math.max(1, code.interval) * 1000L);
            JsonObject json = postForm("https://login.live.com/oauth20_token.srf", Map.of(
                "client_id", CLIENT_ID, "grant_type", "urn:ietf:params:oauth:grant-type:device_code", "device_code", code.deviceCode));
            if (json.has("access_token")) {
                status.accept("Signing in to Xbox Live");
                return minecraft(json.get("access_token").getAsString(), json.get("refresh_token").getAsString(), status);
            }
            String error = json.has("error") ? json.get("error").getAsString() : "";
            if (error.equals("authorization_pending")) continue;
            if (error.equals("slow_down")) {
                Thread.sleep(5000);
                continue;
            }
            throw new AuthException(error.equals("expired_token") ? "The code has expired" : "Microsoft refused: " + error);
        }
        throw new AuthException("The code has expired");
    }

    /** Signs in again with a saved refresh token. */
    public static Session refresh(String refreshToken, Consumer<String> status) throws IOException, InterruptedException, AuthException {
        JsonObject json = postForm("https://login.live.com/oauth20_token.srf", Map.of(
            "client_id", CLIENT_ID, "scope", SCOPE, "grant_type", "refresh_token", "refresh_token", refreshToken));
        if (!json.has("access_token")) throw new AuthException("The saved sign-in has expired, add the account again");
        return minecraft(json.get("access_token").getAsString(), json.has("refresh_token") ? json.get("refresh_token").getAsString() : refreshToken, status);
    }

    private static Session minecraft(String msToken, String refreshToken, Consumer<String> status) throws IOException, InterruptedException, AuthException {
        JsonObject xbl = new JsonObject();
        JsonObject properties = new JsonObject();
        properties.addProperty("AuthMethod", "RPS");
        properties.addProperty("SiteName", "user.auth.xboxlive.com");
        properties.addProperty("RpsTicket", msToken);
        xbl.add("Properties", properties);
        xbl.addProperty("RelyingParty", "http://auth.xboxlive.com");
        xbl.addProperty("TokenType", "JWT");
        JsonObject xblReply = postJson("https://user.auth.xboxlive.com/user/authenticate", xbl, null);
        if (!xblReply.has("Token")) throw new AuthException("Xbox Live refused the sign-in");
        String xblToken = xblReply.get("Token").getAsString();

        status.accept("Getting the Xbox token");
        JsonObject xsts = new JsonObject();
        JsonObject xstsProperties = new JsonObject();
        xstsProperties.addProperty("SandboxId", "RETAIL");
        JsonArray tokens = new JsonArray();
        tokens.add(xblToken);
        xstsProperties.add("UserTokens", tokens);
        xsts.add("Properties", xstsProperties);
        xsts.addProperty("RelyingParty", "rp://api.minecraftservices.com/");
        xsts.addProperty("TokenType", "JWT");
        JsonObject xstsReply = postJson("https://xsts.auth.xboxlive.com/xsts/authorize", xsts, null);
        if (!xstsReply.has("Token")) {
            long code = xstsReply.has("XErr") ? xstsReply.get("XErr").getAsLong() : 0;
            throw new AuthException(switch ((int) (code - 2148916000L)) {
                case 233 -> "This Microsoft account has no Xbox profile, create one on xbox.com first";
                case 235 -> "Xbox Live is not available in this account's country";
                case 236, 237 -> "This account needs adult verification on xbox.com";
                case 238 -> "This is a child account, it must be added to a family by an adult";
                default -> "Xbox refused the sign-in (" + code + ")";
            });
        }
        String xstsToken = xstsReply.get("Token").getAsString();
        JsonObject claims = xstsReply.getAsJsonObject("DisplayClaims").getAsJsonArray("xui").get(0).getAsJsonObject();
        String userHash = claims.get("uhs").getAsString();
        String xuid = claims.has("xid") ? claims.get("xid").getAsString() : "";

        status.accept("Signing in to Minecraft");
        JsonObject login = new JsonObject();
        login.addProperty("identityToken", "XBL3.0 x=" + userHash + ";" + xstsToken);
        JsonObject loginReply = postJson("https://api.minecraftservices.com/authentication/login_with_xbox", login, null);
        if (!loginReply.has("access_token")) throw new AuthException("Minecraft refused the Xbox sign-in");
        String accessToken = loginReply.get("access_token").getAsString();

        status.accept("Reading the profile");
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.minecraftservices.com/minecraft/profile"))
            .timeout(Duration.ofSeconds(20)).header("Authorization", "Bearer " + accessToken).GET().build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 404) throw new AuthException("This account does not own Minecraft");
        if (response.statusCode() / 100 != 2) throw new AuthException("Minecraft profile error " + response.statusCode());
        JsonObject profile = JsonParser.parseString(response.body()).getAsJsonObject();
        String id = profile.get("id").getAsString();
        UUID uuid = UUID.fromString(id.replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5"));
        return new Session(profile.get("name").getAsString(), uuid, accessToken, refreshToken, xuid);
    }

    private static JsonObject postForm(String url, Map<String, String> form) throws IOException, InterruptedException {
        StringJoiner body = new StringJoiner("&");
        form.forEach((k, v) -> body.add(URLEncoder.encode(k, StandardCharsets.UTF_8) + "=" + URLEncoder.encode(v, StandardCharsets.UTF_8)));
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20))
            .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
        return parse(HTTP.send(request, HttpResponse.BodyHandlers.ofString()).body());
    }

    private static JsonObject postJson(String url, JsonObject json, String bearer) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20))
            .header("Content-Type", "application/json").header("Accept", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.toString()));
        if (bearer != null) builder.header("Authorization", "Bearer " + bearer);
        return parse(HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString()).body());
    }

    private static JsonObject parse(String body) {
        try {
            return body == null || body.isBlank() ? new JsonObject() : JsonParser.parseString(body).getAsJsonObject();
        } catch (RuntimeException e) {
            return new JsonObject();
        }
    }
}
