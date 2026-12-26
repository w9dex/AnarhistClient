package dev.game.net.proxy;

import java.util.Locale;

public final class ProxyEntry {
    public enum Type { SOCKS5, SOCKS4, HTTP }

    public String name = "";
    public Type type = Type.SOCKS5;
    public String host = "";
    public int port = 1080;
    public String username = "";
    public String password = "";

    public ProxyEntry() {
    }

    public ProxyEntry(String name, Type type, String host, int port, String username, String password) {
        this.name = name == null ? "" : name;
        this.type = type == null ? Type.SOCKS5 : type;
        this.host = host == null ? "" : host;
        this.port = port;
        this.username = username == null ? "" : username;
        this.password = password == null ? "" : password;
    }

    public boolean valid() {
        return host != null && !host.isBlank() && port > 0 && port < 65536;
    }

    public boolean hasAuth() {
        return username != null && !username.isEmpty();
    }

    public String label() {
        return name == null || name.isBlank() ? host + ":" + port : name;
    }

    public static Type parseType(String s) {
        if (s == null) return Type.SOCKS5;
        String u = s.trim().toUpperCase(Locale.ROOT);
        if (u.startsWith("HTTP")) return Type.HTTP;
        if (u.contains("4")) return Type.SOCKS4;
        return Type.SOCKS5;
    }
}
