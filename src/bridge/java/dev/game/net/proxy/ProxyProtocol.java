package dev.game.net.proxy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

public final class ProxyProtocol {
    public record Step(boolean done, byte[] send, int consumed) {
    }

    private enum State { GREETING, AUTH, CONNECT, SOCKS4, HTTP, DONE }

    private final ProxyEntry proxy;
    private final String host;
    private final int port;
    private final InetAddress resolved;
    private State state;

    public ProxyProtocol(ProxyEntry proxy, String host, int port, InetAddress resolved) {
        this.proxy = proxy;
        this.host = host;
        this.port = port;
        this.resolved = resolved;
    }

    public byte[] start() {
        switch (proxy.type) {
            case SOCKS5 -> {
                state = State.GREETING;
                return proxy.hasAuth() ? new byte[]{5, 2, 0, 2} : new byte[]{5, 1, 0};
            }
            case SOCKS4 -> {
                state = State.SOCKS4;
                return socks4Request();
            }
            default -> {
                state = State.HTTP;
                String target = (host.contains(":") ? "[" + host + "]" : host) + ":" + port;
                StringBuilder sb = new StringBuilder("CONNECT ").append(target).append(" HTTP/1.1\r\nHost: ").append(target).append("\r\n");
                if (proxy.hasAuth()) {
                    String token = Base64.getEncoder().encodeToString((proxy.username + ":" + proxy.password).getBytes(StandardCharsets.UTF_8));
                    sb.append("Proxy-Authorization: Basic ").append(token).append("\r\n");
                }
                sb.append("Proxy-Connection: keep-alive\r\n\r\n");
                return sb.toString().getBytes(StandardCharsets.ISO_8859_1);
            }
        }
    }

    public boolean done() {
        return state == State.DONE;
    }

    public Step feed(byte[] buf, int len) throws IOException {
        switch (state) {
            case GREETING -> {
                if (len < 2) return null;
                if (buf[0] != 5) throw new IOException("not a SOCKS5 proxy");
                int method = buf[1] & 0xFF;
                if (method == 2) {
                    if (!proxy.hasAuth()) throw new IOException("the proxy wants a login and password");
                    state = State.AUTH;
                    byte[] u = proxy.username.getBytes(StandardCharsets.UTF_8);
                    byte[] p = (proxy.password == null ? "" : proxy.password).getBytes(StandardCharsets.UTF_8);
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    out.write(1);
                    out.write(Math.min(255, u.length));
                    out.write(u, 0, Math.min(255, u.length));
                    out.write(Math.min(255, p.length));
                    out.write(p, 0, Math.min(255, p.length));
                    return new Step(false, out.toByteArray(), 2);
                }
                if (method != 0) throw new IOException("the proxy accepts no auth method we offer");
                state = State.CONNECT;
                return new Step(false, socks5Connect(), 2);
            }
            case AUTH -> {
                if (len < 2) return null;
                if (buf[1] != 0) throw new IOException("wrong proxy login or password");
                state = State.CONNECT;
                return new Step(false, socks5Connect(), 2);
            }
            case CONNECT -> {
                if (len < 5) return null;
                if (buf[0] != 5) throw new IOException("bad SOCKS5 reply");
                int rep = buf[1] & 0xFF;
                if (rep != 0) throw new IOException("SOCKS5: " + socks5Error(rep));
                int atyp = buf[3] & 0xFF;
                int total = switch (atyp) {
                    case 1 -> 4 + 4 + 2;
                    case 4 -> 4 + 16 + 2;
                    case 3 -> 4 + 1 + (buf[4] & 0xFF) + 2;
                    default -> throw new IOException("bad SOCKS5 address type " + atyp);
                };
                if (len < total) return null;
                state = State.DONE;
                return new Step(true, new byte[0], total);
            }
            case SOCKS4 -> {
                if (len < 8) return null;
                int code = buf[1] & 0xFF;
                if (code != 90) throw new IOException("SOCKS4: request rejected (" + code + ")");
                state = State.DONE;
                return new Step(true, new byte[0], 8);
            }
            case HTTP -> {
                int end = -1;
                for (int i = 3; i < len; i++) {
                    if (buf[i - 3] == '\r' && buf[i - 2] == '\n' && buf[i - 1] == '\r' && buf[i] == '\n') {
                        end = i + 1;
                        break;
                    }
                }
                if (end < 0) {
                    if (len > 16384) throw new IOException("HTTP proxy answer is too long");
                    return null;
                }
                String head = new String(buf, 0, end, StandardCharsets.ISO_8859_1);
                String status = head.lines().findFirst().orElse("");
                String[] parts = status.split(" ", 3);
                if (parts.length < 2 || !parts[1].startsWith("2")) {
                    throw new IOException("HTTP proxy: " + status.trim());
                }
                state = State.DONE;
                return new Step(true, new byte[0], end);
            }
            default -> {
                return new Step(true, new byte[0], 0);
            }
        }
    }

    private byte[] socks5Connect() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(5);
        out.write(1);
        out.write(0);
        byte[] name = host.getBytes(StandardCharsets.UTF_8);
        if (isIpLiteral(host) && resolved != null) {
            byte[] ip = resolved.getAddress();
            out.write(ip.length == 4 ? 1 : 4);
            out.write(ip, 0, ip.length);
        } else {
            out.write(3);
            out.write(Math.min(255, name.length));
            out.write(name, 0, Math.min(255, name.length));
        }
        out.write((port >> 8) & 0xFF);
        out.write(port & 0xFF);
        return out.toByteArray();
    }

    private byte[] socks4Request() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(4);
        out.write(1);
        out.write((port >> 8) & 0xFF);
        out.write(port & 0xFF);
        boolean v4 = resolved instanceof Inet4Address;
        byte[] user = proxy.hasAuth() ? proxy.username.getBytes(StandardCharsets.UTF_8) : new byte[0];
        if (v4) {
            out.write(resolved.getAddress(), 0, 4);
            out.write(user, 0, user.length);
            out.write(0);
        } else {
            out.write(new byte[]{0, 0, 0, 1}, 0, 4);
            out.write(user, 0, user.length);
            out.write(0);
            byte[] name = host.getBytes(StandardCharsets.UTF_8);
            out.write(name, 0, name.length);
            out.write(0);
        }
        return out.toByteArray();
    }

    private static boolean isIpLiteral(String host) {
        return host.matches("\\d{1,3}(\\.\\d{1,3}){3}") || host.contains(":");
    }

    private static String socks5Error(int code) {
        return switch (code) {
            case 1 -> "general failure";
            case 2 -> "connection not allowed by ruleset";
            case 3 -> "network unreachable";
            case 4 -> "host unreachable";
            case 5 -> "connection refused";
            case 6 -> "TTL expired";
            case 7 -> "command not supported";
            case 8 -> "address type not supported";
            default -> "error " + code;
        };
    }
}
