package dev.features.music.source;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.features.music.MusicAccounts;
import dev.features.music.MusicHttp;
import dev.features.music.MusicLibrary.Track;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class YandexMusic implements MusicSource {
    public static final String ID = "yandex";
    private static final String CLIENT_ID = "23cabbbdc6cd418abb4b39c32c41195d";
    private static final String CLIENT_SECRET = "53bc75238f0c4d08a118e51fe9203300";
    private static final String API = "https://api.music.yandex.net";
    private static final String SALT = "XGRlBW9FXlekgbPrRHuSiA";
    private static final String WAVE = "user:onyourwave";
    private static final YandexMusic INSTANCE = new YandexMusic();

    private @Nullable String waveBatch;
    private boolean waveStarted;

    public static YandexMusic get() {
        return INSTANCE;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String name() {
        return "Yandex Music";
    }

    @Override
    public boolean available() {
        return MusicAccounts.get().yandex();
    }

    public record DeviceCode(String deviceCode, String userCode, String url, int interval, long expiresAt) {
    }

    public DeviceCode deviceCode() throws IOException {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", CLIENT_ID);
        form.put("device_id", UUID.randomUUID().toString().replace("-", ""));
        form.put("device_name", "Ruhtles");
        JsonObject json = MusicHttp.object(MusicHttp.request("https://oauth.yandex.ru/device/code")
                .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(MusicHttp.form(form))).build());
        String url = MusicHttp.string(json, "verification_url");
        long interval = MusicHttp.number(json, "interval");
        long expires = MusicHttp.number(json, "expires_in");
        return new DeviceCode(MusicHttp.string(json, "device_code"), MusicHttp.string(json, "user_code"), url.isEmpty() ? "https://ya.ru/device" : url,
                (int) Math.max(interval, 2), System.currentTimeMillis() + Math.max(expires, 60) * 1000);
    }

    public boolean pollToken(DeviceCode code) throws IOException {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", "device_code");
        form.put("code", code.deviceCode());
        form.put("client_id", CLIENT_ID);
        form.put("client_secret", CLIENT_SECRET);
        try {
            var response = MusicHttp.CLIENT.send(MusicHttp.request("https://oauth.yandex.ru/token").header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(MusicHttp.form(form))).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            JsonObject json = com.google.gson.JsonParser.parseString(response.body()).getAsJsonObject();
            String token = MusicHttp.string(json, "access_token");
            if (!token.isEmpty()) {
                MusicAccounts accounts = MusicAccounts.get();
                accounts.yandexToken = token;
                accounts.save();
                try {
                    account();
                } catch (IOException e) {
                    dev.features.music.MusicLibrary.LOGGER.debug("Yandex Music: could not read the account", e);
                }
                return true;
            }
            String error = MusicHttp.string(json, "error");
            if (error.equals("authorization_pending") || error.equals("slow_down")) return false;
            throw new IOException(error.isEmpty() ? "status " + response.statusCode() : error);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
    }

    public static void logout() {
        MusicAccounts accounts = MusicAccounts.get();
        accounts.yandexToken = "";
        accounts.yandexUid = "";
        accounts.yandexLogin = "";
        accounts.save();
    }

    private HttpRequest.Builder api(String path) {
        return MusicHttp.request(API + path)
                .header("Authorization", "OAuth " + MusicAccounts.get().yandexToken)
                .header("X-Yandex-Music-Client", "YandexMusicAndroid/24023621")
                .header("Accept-Language", "ru");
    }

    private JsonObject result(HttpRequest request) throws IOException {
        try {
            JsonObject json = MusicHttp.object(request);
            JsonObject result = MusicHttp.object(json, "result");
            if (result == null) throw new IOException("no result: " + json.get("error"));
            return result;
        } catch (MusicHttp.StatusException e) {
            if (e.status == 401) {
                logout();
                throw new IOException("the Yandex login expired, log in again", e);
            }
            throw e;
        }
    }

    public void account() throws IOException {
        JsonObject account = MusicHttp.object(result(api("/account/status").GET().build()), "account");
        MusicAccounts accounts = MusicAccounts.get();
        accounts.yandexUid = String.valueOf(MusicHttp.number(account, "uid"));
        String login = MusicHttp.string(account, "login");
        if (login.isEmpty()) login = MusicHttp.string(account, "displayName");
        accounts.yandexLogin = login;
        accounts.save();
    }

    @Override
    public List<Track> search(String query) throws IOException {
        JsonObject result = result(api("/search?type=track&page=0&nocorrect=false&text=" + MusicHttp.encode(query)).GET().build());
        List<Track> tracks = new ArrayList<>();
        for (JsonElement element : MusicHttp.array(MusicHttp.object(result, "tracks"), "results")) tracks.add(track(element.getAsJsonObject()));
        return tracks;
    }

    public synchronized List<Track> wave(@Nullable Track after) throws IOException {
        if (!waveStarted) {
            waveStarted = true;
            feedback("radioStarted", null, 0);
        }
        String query = "/rotor/station/" + WAVE + "/tracks?settings2=true" + (after != null ? "&queue=" + MusicHttp.encode(after.id()) : "");
        JsonObject result = result(api(query).GET().build());
        waveBatch = MusicHttp.string(result, "batchId");
        List<Track> tracks = new ArrayList<>();
        for (JsonElement element : MusicHttp.array(result, "sequence")) {
            JsonObject track = MusicHttp.object(element.getAsJsonObject(), "track");
            if (track != null) tracks.add(track(track));
        }
        return tracks;
    }

    public void feedback(String type, @Nullable Track track, double playedSeconds) {
        try {
            JsonObject body = new JsonObject();
            body.addProperty("type", type);
            body.addProperty("timestamp", java.time.Instant.now().toString());
            body.addProperty("from", "mobile-radio-user-onyourwave");
            if (track != null) {
                body.addProperty("trackId", track.id());
                if (!type.equals("trackStarted")) body.addProperty("totalPlayedSeconds", playedSeconds);
            }
            String batch = waveBatch;
            String path = "/rotor/station/" + WAVE + "/feedback" + (batch != null && !batch.isEmpty() ? "?batch-id=" + MusicHttp.encode(batch) : "");
            MusicHttp.text(api(path).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body.toString())).build());
        } catch (Exception e) {
            dev.features.music.MusicLibrary.LOGGER.debug("Yandex Music: wave feedback {} failed", type, e);
        }
    }

    public List<Track> likes(java.util.function.IntConsumer progress) throws IOException {
        MusicAccounts accounts = MusicAccounts.get();
        if (accounts.yandexUid.isEmpty() || accounts.yandexUid.equals("-1")) account();
        JsonObject library = MusicHttp.object(result(api("/users/" + accounts.yandexUid + "/likes/tracks").GET().build()), "library");
        List<String> ids = new ArrayList<>();
        for (JsonElement element : MusicHttp.array(library, "tracks")) {
            JsonObject item = element.getAsJsonObject();
            String id = MusicHttp.string(item, "id");
            String album = MusicHttp.string(item, "albumId");
            if (!id.isEmpty()) ids.add(album.isEmpty() ? id : id + ":" + album);
        }
        List<Track> tracks = new ArrayList<>();
        for (int from = 0; from < ids.size(); from += 100) {
            String batch = String.join(",", ids.subList(from, Math.min(from + 100, ids.size())));
            JsonElement json = MusicHttp.json(api("/tracks").header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString("track-ids=" + MusicHttp.encode(batch) + "&with-positions=false")).build());
            JsonElement result = json.getAsJsonObject().get("result");
            if (result != null && result.isJsonArray()) {
                for (JsonElement element : result.getAsJsonArray()) {
                    JsonObject track = element.getAsJsonObject();
                    if (track.has("available") && !track.get("available").getAsBoolean()) continue;
                    tracks.add(track(track));
                }
            }
            progress.accept(tracks.size());
        }
        return tracks;
    }

    public List<Track> similar(Track track) throws IOException {
        String id = track.id();
        int colon = id.indexOf(':');
        if (colon > 0) id = id.substring(0, colon);
        JsonObject result = result(api("/tracks/" + MusicHttp.encode(id) + "/similar").GET().build());
        List<Track> tracks = new ArrayList<>();
        for (JsonElement element : MusicHttp.array(result, "similarTracks")) tracks.add(track(element.getAsJsonObject()));
        return tracks;
    }

    @Override
    public Stream stream(Track track) throws IOException {
        JsonArray infos = MusicHttp.json(api("/tracks/" + MusicHttp.encode(track.id()) + "/download-info").GET().build())
                .getAsJsonObject().getAsJsonArray("result");
        if (infos == null || infos.isEmpty()) throw new IOException("no files for track " + track.id());
        JsonObject best = null;
        for (JsonElement element : infos) {
            JsonObject info = element.getAsJsonObject();
            if (!"mp3".equals(MusicHttp.string(info, "codec"))) continue;
            if (best == null || MusicHttp.number(info, "bitrateInKbps") > MusicHttp.number(best, "bitrateInKbps")) best = info;
        }
        if (best == null) throw new IOException("no MP3 of track " + track.id());
        String infoUrl = MusicHttp.string(best, "downloadInfoUrl");
        JsonObject file = MusicHttp.object(MusicHttp.request(infoUrl + (infoUrl.contains("?") ? "&" : "?") + "format=json")
                .header("Authorization", "OAuth " + MusicAccounts.get().yandexToken).GET().build());
        String host = MusicHttp.string(file, "host");
        String path = MusicHttp.string(file, "path");
        String ts = MusicHttp.string(file, "ts");
        String secret = MusicHttp.string(file, "s");
        if (host.isEmpty() || path.isEmpty()) throw new IOException("no download host for track " + track.id());
        return new Stream("https://" + host + "/get-mp3/" + md5(SALT + path.substring(1) + secret) + "/" + ts + path, Kind.FILE);
    }

    private static String md5(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Track track(JsonObject json) {
        String id = MusicHttp.string(json, "id");
        StringBuilder artists = new StringBuilder();
        for (JsonElement element : MusicHttp.array(json, "artists")) {
            if (!artists.isEmpty()) artists.append(", ");
            artists.append(MusicHttp.string(element.getAsJsonObject(), "name"));
        }
        JsonArray albums = MusicHttp.array(json, "albums");
        JsonObject album = albums.isEmpty() ? null : albums.get(0).getAsJsonObject();
        if (album != null && !MusicHttp.string(album, "id").isEmpty()) id = id + ":" + MusicHttp.string(album, "id");
        String cover = MusicHttp.string(json, "coverUri");
        if (cover.isEmpty() && album != null) cover = MusicHttp.string(album, "coverUri");
        String artwork = cover.isEmpty() ? "" : "https://" + cover.replace("%%", "200x200");
        return new Track(id, MusicHttp.string(json, "title"), artists.toString(), album == null ? "" : MusicHttp.string(album, "title"),
                artwork, MusicHttp.number(json, "durationMs"), album == null ? "" : MusicHttp.string(album, "genre"), ID);
    }
}
