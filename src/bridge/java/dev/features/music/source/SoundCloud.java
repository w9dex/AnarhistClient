package dev.features.music.source;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.features.music.MusicAccounts;
import dev.features.music.MusicHttp;
import dev.features.music.MusicLibrary;
import dev.features.music.MusicLibrary.Track;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SoundCloud implements MusicSource {
    public static final String ID = "soundcloud";
    private static final String API = "https://api.soundcloud.com";
    private static final String API_V2 = "https://api-v2.soundcloud.com";
    private static final Pattern SCRIPT = Pattern.compile("<script crossorigin src=\"(https://a-v2\\.sndcdn\\.com/assets/[^\"]+\\.js)\"");
    private static final Pattern CLIENT_ID = Pattern.compile("client_id[:=]\"?([a-zA-Z0-9]{32})");
    private static final SoundCloud INSTANCE = new SoundCloud();
    private static final HttpClient NO_REDIRECT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build();

    private @Nullable String verifier;
    private @Nullable String state;

    public static SoundCloud get() {
        return INSTANCE;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String name() {
        return "SoundCloud";
    }

    @Override
    public boolean available() {
        return true;
    }

    private static boolean official() {
        MusicAccounts accounts = MusicAccounts.get();
        return accounts.soundcloudApp() && !accounts.soundcloudAccess.isEmpty();
    }

    public synchronized @Nullable String loginUrl() {
        MusicAccounts accounts = MusicAccounts.get();
        if (!accounts.soundcloudApp()) return null;
        byte[] random = new byte[48];
        new SecureRandom().nextBytes(random);
        verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        state = Long.toHexString(new SecureRandom().nextLong());
        String challenge;
        try {
            challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        return "https://secure.soundcloud.com/authorize?client_id=" + MusicHttp.encode(accounts.soundcloudClientId)
                + "&redirect_uri=" + MusicHttp.encode(accounts.soundcloudRedirect) + "&response_type=code"
                + "&code_challenge=" + challenge + "&code_challenge_method=S256&state=" + state;
    }

    public synchronized boolean acceptRedirect(String url) {
        MusicAccounts accounts = MusicAccounts.get();
        if (!url.startsWith(accounts.soundcloudRedirect)) return false;
        Map<String, String> query = query(URI.create(url).getRawQuery());
        String code = query.get("code");
        if (code == null || verifier == null || !String.valueOf(state).equals(query.get("state"))) return true;
        String codeVerifier = verifier;
        verifier = null;
        Thread thread = new Thread(() -> {
            try {
                Map<String, String> form = new LinkedHashMap<>();
                form.put("grant_type", "authorization_code");
                form.put("client_id", accounts.soundcloudClientId);
                form.put("client_secret", accounts.soundcloudClientSecret);
                form.put("redirect_uri", accounts.soundcloudRedirect);
                form.put("code_verifier", codeVerifier);
                form.put("code", code);
                tokens(form);
                me();
            } catch (IOException e) {
                MusicLibrary.LOGGER.warn("SoundCloud: the login did not go through", e);
            }
        }, "ruhtles soundcloud login");
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    public static void logout() {
        MusicAccounts accounts = MusicAccounts.get();
        accounts.soundcloudAccess = "";
        accounts.soundcloudRefresh = "";
        accounts.soundcloudExpires = 0;
        accounts.soundcloudUser = "";
        accounts.save();
    }

    private static void tokens(Map<String, String> form) throws IOException {
        JsonObject json = MusicHttp.object(MusicHttp.request("https://secure.soundcloud.com/oauth/token")
                .header("Content-Type", "application/x-www-form-urlencoded").header("Accept", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(MusicHttp.form(form))).build());
        MusicAccounts accounts = MusicAccounts.get();
        accounts.soundcloudAccess = MusicHttp.string(json, "access_token");
        String refresh = MusicHttp.string(json, "refresh_token");
        if (!refresh.isEmpty()) accounts.soundcloudRefresh = refresh;
        long expires = MusicHttp.number(json, "expires_in");
        accounts.soundcloudExpires = System.currentTimeMillis() + Math.max(expires, 60) * 1000L - 30_000;
        accounts.save();
    }

    private static void me() throws IOException {
        JsonObject me = MusicHttp.object(official("/me").GET().build());
        MusicAccounts accounts = MusicAccounts.get();
        accounts.soundcloudUser = MusicHttp.string(me, "username");
        accounts.save();
    }

    private static HttpRequest.Builder official(String path) throws IOException {
        MusicAccounts accounts = MusicAccounts.get();
        if (System.currentTimeMillis() > accounts.soundcloudExpires && !accounts.soundcloudRefresh.isEmpty()) {
            Map<String, String> form = new LinkedHashMap<>();
            form.put("grant_type", "refresh_token");
            form.put("client_id", accounts.soundcloudClientId);
            form.put("client_secret", accounts.soundcloudClientSecret);
            form.put("refresh_token", accounts.soundcloudRefresh);
            tokens(form);
        }
        return MusicHttp.request(API + path).header("Authorization", "OAuth " + accounts.soundcloudAccess).header("Accept", "application/json; charset=utf-8");
    }

    private static synchronized String clientId(boolean fresh) throws IOException {
        MusicAccounts accounts = MusicAccounts.get();
        if (!fresh && !accounts.soundcloudWebClientId.isEmpty()) return accounts.soundcloudWebClientId;
        String page = MusicHttp.text(MusicHttp.request("https://soundcloud.com/").GET().build());
        List<String> scripts = new ArrayList<>();
        Matcher matcher = SCRIPT.matcher(page);
        while (matcher.find()) scripts.add(matcher.group(1));
        for (int i = scripts.size() - 1; i >= 0 && i >= scripts.size() - 6; i--) {
            Matcher id = CLIENT_ID.matcher(MusicHttp.text(MusicHttp.request(scripts.get(i)).GET().build()));
            if (id.find()) {
                accounts.soundcloudWebClientId = id.group(1);
                accounts.save();
                return accounts.soundcloudWebClientId;
            }
        }
        throw new IOException("no SoundCloud client id in the website scripts");
    }

    private static HttpRequest v2(String path, String query) throws IOException {
        return v2(path, query, false);
    }

    private static HttpRequest v2(String path, String query, boolean fresh) throws IOException {
        String url = API_V2 + path + "?client_id=" + clientId(fresh) + (query.isEmpty() ? "" : "&" + query);
        return MusicHttp.request(url).header("Accept", "application/json").GET().build();
    }

    private static JsonElement v2json(String path, String query) throws IOException {
        try {
            return MusicHttp.json(v2(path, query));
        } catch (MusicHttp.StatusException e) {
            if (e.status != 401 && e.status != 403) throw e;
            return MusicHttp.json(v2(path, query, true));
        }
    }

    @Override
    public List<Track> search(String query) throws IOException {
        if (official()) return tracks(MusicHttp.json(official("/tracks?access=playable&limit=30&linked_partitioning=true&q=" + MusicHttp.encode(query)).GET().build()));
        return tracks(v2json("/search/tracks", "limit=30&q=" + MusicHttp.encode(query)));
    }

    public List<Track> related(Track track) throws IOException {
        if (official()) return tracks(MusicHttp.json(official("/tracks/" + track.id() + "/related?access=playable&limit=20").GET().build()));
        return tracks(v2json("/tracks/" + track.id() + "/related", "limit=20"));
    }

    public List<Track> trending() throws IOException {
        JsonObject json = v2json("/charts", "kind=trending&genre=soundcloud%3Agenres%3Aall-music&limit=30").getAsJsonObject();
        List<Track> tracks = new ArrayList<>();
        for (JsonElement element : MusicHttp.array(json, "collection")) {
            JsonObject track = MusicHttp.object(element.getAsJsonObject(), "track");
            if (track != null) tracks.add(track(track));
        }
        return tracks;
    }

    @Override
    public Stream stream(Track track) throws IOException {
        if (official()) {
            JsonObject streams = MusicHttp.object(official("/tracks/" + track.id() + "/streams").GET().build());
            String mp3 = MusicHttp.string(streams, "http_mp3_128_url");
            if (!mp3.isEmpty()) return new Stream(signed(mp3), Kind.FILE);
            String hls = MusicHttp.string(streams, "hls_mp3_128_url");
            if (!hls.isEmpty()) return new Stream(signed(hls), Kind.HLS);
            throw new IOException("no stream for track " + track.id());
        }
        JsonObject json = v2json("/tracks/" + track.id(), "").getAsJsonObject();
        String authorization = MusicHttp.string(json, "track_authorization");
        JsonObject best = null;
        int bestRank = 99;
        for (JsonElement element : MusicHttp.array(MusicHttp.object(json, "media"), "transcodings")) {
            JsonObject transcoding = element.getAsJsonObject();
            JsonObject format = MusicHttp.object(transcoding, "format");
            String protocol = MusicHttp.string(format, "protocol");
            String mime = MusicHttp.string(format, "mime_type");
            int rank = protocol.equals("progressive") && mime.contains("mpeg") ? 0 : protocol.equals("hls") && mime.contains("mpeg") ? 1 : 99;
            if (rank < bestRank) {
                best = transcoding;
                bestRank = rank;
            }
        }
        if (best == null) throw new IOException("no MP3 of track " + track.id());
        String url = MusicHttp.string(best, "url");
        String query = authorization.isEmpty() ? "" : "track_authorization=" + MusicHttp.encode(authorization);
        String path = url.substring(API_V2.length());
        JsonObject location = MusicHttp.json(v2(path, query)).getAsJsonObject();
        return new Stream(MusicHttp.string(location, "url"), bestRank == 0 ? Kind.FILE : Kind.HLS);
    }

    private static String signed(String url) throws IOException {
        try {
            HttpResponse<Void> response = NO_REDIRECT.send(official(url.substring(API.length())).GET().build(), HttpResponse.BodyHandlers.discarding());
            return response.headers().firstValue("Location").orElseThrow(() -> new IOException("status " + response.statusCode() + " without a redirect"));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
    }

    private static List<Track> tracks(JsonElement json) {
        JsonArray list = json.isJsonArray() ? json.getAsJsonArray() : MusicHttp.array(json.getAsJsonObject(), "collection");
        List<Track> tracks = new ArrayList<>();
        for (JsonElement element : list) {
            if (!element.isJsonObject()) continue;
            JsonObject track = element.getAsJsonObject();
            if (!"track".equals(MusicHttp.string(track, "kind"))) continue;
            if ("SNIP".equals(MusicHttp.string(track, "policy"))) continue;
            tracks.add(track(track));
        }
        return tracks;
    }

    private static Track track(JsonObject json) {
        JsonObject user = MusicHttp.object(json, "user");
        String artwork = MusicHttp.string(json, "artwork_url");
        if (artwork.isEmpty()) artwork = MusicHttp.string(user, "avatar_url");
        artwork = artwork.replace("-large.", "-t300x300.");
        long duration = MusicHttp.number(json, "full_duration");
        if (duration <= 0) duration = MusicHttp.number(json, "duration");
        return new Track(MusicHttp.string(json, "id"), MusicHttp.string(json, "title"), MusicHttp.string(user, "username"), "",
                artwork, duration, MusicHttp.string(json, "genre"), ID);
    }

    private static Map<String, String> query(@Nullable String raw) {
        Map<String, String> map = new LinkedHashMap<>();
        if (raw == null) return map;
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            map.put(java.net.URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8), java.net.URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
        }
        return map;
    }
}
