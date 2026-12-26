package dev.game.net.proxy;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;

import java.io.IOException;
import java.net.InetAddress;
import java.util.ArrayDeque;
import java.util.Queue;

public final class ProxyHandler extends ChannelDuplexHandler {
    public static final String NAME = "ruhtles_proxy";

    private final ProxyProtocol protocol;
    private final Queue<Object[]> pending = new ArrayDeque<>();
    private byte[] buf = new byte[256];
    private int len;
    private boolean failed;

    public ProxyHandler(ProxyEntry proxy, String host, int port, InetAddress resolved) {
        this.protocol = new ProxyProtocol(proxy, host, port, resolved);
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) throws Exception {
        ctx.writeAndFlush(Unpooled.wrappedBuffer(protocol.start()));
        super.channelActive(ctx);
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        if (protocol.done() || !(msg instanceof ByteBuf in)) {
            super.channelRead(ctx, msg);
            return;
        }
        try {
            int n = in.readableBytes();
            if (len + n > buf.length) buf = java.util.Arrays.copyOf(buf, Math.max(buf.length * 2, len + n));
            in.readBytes(buf, len, n);
            len += n;
        } finally {
            in.release();
        }
        try {
            while (!protocol.done()) {
                ProxyProtocol.Step step = protocol.feed(buf, len);
                if (step == null) return;
                System.arraycopy(buf, step.consumed(), buf, 0, len - step.consumed());
                len -= step.consumed();
                if (step.send().length > 0) ctx.writeAndFlush(Unpooled.wrappedBuffer(step.send()));
            }
        } catch (IOException e) {
            fail(ctx, e);
            return;
        }
        while (!pending.isEmpty()) {
            Object[] w = pending.poll();
            ctx.write(w[0], (ChannelPromise) w[1]);
        }
        ctx.flush();
        byte[] rest = len > 0 ? java.util.Arrays.copyOf(buf, len) : null;
        ctx.pipeline().remove(this);
        if (rest != null) ctx.fireChannelRead(Unpooled.wrappedBuffer(rest));
    }

    @Override
    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
        if (protocol.done()) {
            super.write(ctx, msg, promise);
        } else if (failed) {
            io.netty.util.ReferenceCountUtil.release(msg);
            promise.setFailure(new IOException("proxy handshake failed"));
        } else {
            pending.add(new Object[]{msg, promise});
        }
    }

    @Override
    public void flush(ChannelHandlerContext ctx) throws Exception {
        if (protocol.done()) super.flush(ctx);
        else ctx.flush();
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) throws Exception {
        dropPending(new IOException("the proxy closed the connection"));
        super.channelInactive(ctx);
    }

    private void fail(ChannelHandlerContext ctx, IOException e) {
        failed = true;
        dropPending(e);
        ctx.fireExceptionCaught(new IOException("Proxy: " + e.getMessage(), e));
        ctx.close();
    }

    private void dropPending(Throwable cause) {
        while (!pending.isEmpty()) {
            Object[] w = pending.poll();
            io.netty.util.ReferenceCountUtil.release(w[0]);
            ((ChannelPromise) w[1]).tryFailure(cause);
        }
    }
}
