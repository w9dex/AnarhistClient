package dev.features.music;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.boot.Ruhtles;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class MusicAccounts {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/music");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static MusicAccounts instance;

    public String yandexToken = "";
    public String yandexUid = "";
    public String yandexLogin = "";

    public String soundcloudClientId = "";
    public String soundcloudClientSecret = "";
    public String soundcloudRedirect = "http://127.0.0.1:47613/soundcloud";
    public String soundcloudAccess = "";
    public String soundcloudRefresh = "";
    public long soundcloudExpires;
    public String soundcloudUser = "";
    public String soundcloudWebClientId = "";
    public float volume = -1;

    public static synchronized MusicAccounts get() {
        if (instance == null) {
            instance = new MusicAccounts();
            try {
                if (Files.exists(file())) {
                    MusicAccounts read = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), MusicAccounts.class);
                    if (read != null) instance = read;
                }
            } catch (Exception e) {
                LOGGER.warn("Could not read the music accounts", e);
            }
        }
        return instance;
    }

    public synchronized void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOGGER.warn("Could not save the music accounts", e);
        }
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("music_accounts.json");
    }

    public void saveLater() {
        long stamp = ++saveStamp;
        Thread thread = new Thread(() -> {
            try {
                Thread.sleep(800);
            } catch (InterruptedException e) {
                return;
            }
            if (stamp == saveStamp) save();
        }, "ruhtles music save");
        thread.setDaemon(true);
        thread.start();
    }

    private transient volatile long saveStamp;

    public boolean yandex() {
        return yandexToken != null && !yandexToken.isEmpty();
    }

    public boolean soundcloudApp() {
        return soundcloudClientId != null && !soundcloudClientId.isEmpty() && soundcloudClientSecret != null && !soundcloudClientSecret.isEmpty();
    }

    public boolean soundcloud() {
        return soundcloudApp() && soundcloudAccess != null && !soundcloudAccess.isEmpty();
    }
}
