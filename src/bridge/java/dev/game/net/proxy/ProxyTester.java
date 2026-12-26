package dev.game.net.proxy;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public final class ProxyTester {
    private static final int TIMEOUT = 8000;

    private ProxyTester() {
    }

    public record Result(boolean ok, String message) {
    }

    public static void test(ProxyEntry proxy, String target, Consumer<Result> done) {
        CompletableFuture.runAsync(() -> {
            Result r;
            try {
                r = run(proxy, target);
            } catch (Exception e) {
                r = new Result(false, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
            done.accept(r);
        });
    }

    private static Result run(ProxyEntry proxy, String target) throws IOException {
        String host = target.trim();
        int port = 25565;
        int colon = host.lastIndexOf(':');
        if (colon > 0 && host.indexOf(':') == colon) {
            port = Integer.parseInt(host.substring(colon + 1).trim());
            host = host.substring(0, colon).trim();
        }
        InetAddress resolved = null;
        if (proxy.type == ProxyEntry.Type.SOCKS4) {
            try {
                resolved = InetAddress.getByName(host);
            } catch (IOException ignored) {
            }
        }
        long start = System.nanoTime();
        try (Socket s = new Socket()) {
            s.setSoTimeout(TIMEOUT);
            s.connect(new InetSocketAddress(proxy.host, proxy.port), TIMEOUT);
            InputStream in = s.getInputStream();
            OutputStream out = s.getOutputStream();
            ProxyProtocol protocol = new ProxyProtocol(proxy, host, port, resolved);
            out.write(protocol.start());
            out.flush();
            byte[] buf = new byte[4096];
            int len = 0;
            while (!protocol.done()) {
                ProxyProtocol.Step step = protocol.feed(buf, len);
                if (step == null) {
                    if (len == buf.length) buf = java.util.Arrays.copyOf(buf, buf.length * 2);
                    int n = in.read(buf, len, buf.length - len);
                    if (n < 0) throw new IOException("the proxy closed the connection");
                    len += n;
                    continue;
                }
                System.arraycopy(buf, step.consumed(), buf, 0, len - step.consumed());
                len -= step.consumed();
                if (step.send().length > 0) {
                    out.write(step.send());
                    out.flush();
                }
            }
            long tunnel = (System.nanoTime() - start) / 1_000_000;
            ByteArrayOutputStream hs = new ByteArrayOutputStream();
            writeVarInt(hs, 0);
            writeVarInt(hs, net.minecraft.SharedConstants.getCurrentVersion().protocolVersion());
            byte[] name = host.getBytes(StandardCharsets.UTF_8);
            writeVarInt(hs, name.length);
            hs.write(name);
            hs.write((port >> 8) & 0xFF);
            hs.write(port & 0xFF);
            writeVarInt(hs, 1);
            ByteArrayOutputStream pkt = new ByteArrayOutputStream();
            writeVarInt(pkt, hs.size());
            hs.writeTo(pkt);
            writeVarInt(pkt, 1);
            pkt.write(0);
            long sent = System.nanoTime();
            out.write(pkt.toByteArray());
            out.flush();
            DataInputStream din = new DataInputStream(new PrefixedInput(buf, len, in));
            int size = readVarInt(din);
            long ping = (System.nanoTime() - sent) / 1_000_000;
            if (size <= 0) throw new IOException("the server answered nothing");
            return new Result(true, "tunnel " + tunnel + " ms, server " + ping + " ms");
        }
    }

    private static void writeVarInt(ByteArrayOutputStream out, int v) {
        while ((v & ~0x7F) != 0) {
            out.write((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.write(v);
    }

    private static int readVarInt(DataInputStream in) throws IOException {
        int v = 0;
        for (int i = 0; i < 5; i++) {
            int b = in.readUnsignedByte();
            v |= (b & 0x7F) << (7 * i);
            if ((b & 0x80) == 0) return v;
        }
        throw new IOException("bad answer from the server");
    }

    private static final class PrefixedInput extends InputStream {
        private final byte[] head;
        private final int len;
        private int pos;
        private final InputStream rest;

        PrefixedInput(byte[] head, int len, InputStream rest) {
            this.head = head;
            this.len = len;
            this.rest = rest;
        }

        @Override
        public int read() throws IOException {
            return pos < len ? head[pos++] & 0xFF : rest.read();
        }
    }
}
