package dev.features.music;

import com.sun.net.httpserver.HttpServer;
import dev.features.music.source.SoundCloud;
import dev.features.music.source.YandexMusic;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;

public final class MusicLogin {
    private static volatile YandexMusic.@Nullable DeviceCode yandexCode;
    private static volatile @Nullable String yandexError;
    private static volatile boolean yandexBusy;
    private static volatile @Nullable HttpServer soundcloudServer;
    private static volatile @Nullable String soundcloudError;

    private MusicLogin() {
    }

    public static YandexMusic.@Nullable DeviceCode yandexCode() {
        return yandexCode;
    }

    public static boolean yandexBusy() {
        return yandexBusy;
    }

    public static @Nullable String yandexError() {
        return yandexError;
    }

    public static boolean soundcloudWaiting() {
        return soundcloudServer != null;
    }

    public static @Nullable String soundcloudError() {
        return soundcloudError;
    }

    public static synchronized void startYandex() {
        if (yandexBusy) return;
        yandexBusy = true;
        yandexError = null;
        Thread thread = new Thread(() -> {
            try {
                YandexMusic.DeviceCode code = YandexMusic.get().deviceCode();
                yandexCode = code;
                while (yandexCode == code && System.currentTimeMillis() < code.expiresAt()) {
                    Thread.sleep(code.interval() * 1000L);
                    if (yandexCode != code) return;
                    if (YandexMusic.get().pollToken(code)) {
                        yandexCode = null;
                        return;
                    }
                }
                if (yandexCode == code) yandexError = "The code ran out, try again";
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                MusicLibrary.LOGGER.warn("Yandex Music: the login failed", e);
                yandexError = "Yandex did not let the login through";
            } finally {
                yandexCode = null;
                yandexBusy = false;
            }
        }, "ruhtles yandex login");
        thread.setDaemon(true);
        thread.start();
    }

    public static void cancelYandex() {
        yandexCode = null;
    }

    public static synchronized boolean startSoundCloud() {
        String url = SoundCloud.get().loginUrl();
        if (url == null) return false;
        soundcloudError = null;
        stopServer();
        try {
            URI redirect = URI.create(MusicAccounts.get().soundcloudRedirect);
            int port = redirect.getPort() > 0 ? redirect.getPort() : 80;
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
            String path = redirect.getPath() == null || redirect.getPath().isEmpty() ? "/" : redirect.getPath();
            server.createContext(path, exchange -> {
                String full = MusicAccounts.get().soundcloudRedirect + (exchange.getRequestURI().getRawQuery() == null ? "" : "?" + exchange.getRequestURI().getRawQuery());
                boolean ok = full.contains("code=") && SoundCloud.get().acceptRedirect(full);
                byte[] page = ("<!doctype html><meta charset=utf-8><title>Ruhtles</title><body style=\"background:#0b0b0d;color:#fff;font:16px system-ui;"
                        + "display:grid;place-items:center;height:100vh;margin:0\"><div>" + (ok ? "SoundCloud подключён, вкладку можно закрыть" : "Вход не удался, попробуй ещё раз")
                        + "</div>").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
                exchange.sendResponseHeaders(200, page.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(page);
                }
                if (!ok) soundcloudError = "SoundCloud did not let the login through";
                stopServer();
            });
            server.start();
            soundcloudServer = server;
            Thread timeout = new Thread(() -> {
                try {
                    Thread.sleep(300_000);
                } catch (InterruptedException ignored) {
                }
                if (soundcloudServer == server) stopServer();
            }, "ruhtles soundcloud login");
            timeout.setDaemon(true);
            timeout.start();
        } catch (IOException e) {
            MusicLibrary.LOGGER.warn("SoundCloud: could not listen for the login", e);
            soundcloudError = "The port of the redirect is busy";
            return true;
        }
        com.mojang.blaze3d.Blaze3D.openUri(URI.create(url));
        return true;
    }

    private static synchronized void stopServer() {
        HttpServer server = soundcloudServer;
        soundcloudServer = null;
        if (server != null) new Thread(() -> server.stop(0), "ruhtles soundcloud login").start();
    }
}
