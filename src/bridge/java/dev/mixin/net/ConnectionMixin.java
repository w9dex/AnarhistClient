package dev.mixin.net;

import dev.boot.Ruhtles;
import dev.core.event.packet.PacketEvent;
import dev.game.net.PacketBypass;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelInitializer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
public abstract class ConnectionMixin {
    @Shadow @Final private PacketFlow receiving;

    @Inject(method = "genericsFtw", at = @At("HEAD"), cancellable = true)
    private static void onReceive(Packet<?> packet, PacketListener listener, CallbackInfo ci) {
        if (listener.flow() == PacketFlow.CLIENTBOUND && !PacketBypass.active() && !dev.features.bots.BotModules.backgroundReceive(listener, packet) && Ruhtles.EVENT_BUS.isListening(PacketEvent.Receive.class) && Ruhtles.EVENT_BUS.post(new PacketEvent.Receive(packet)).isCancelled()) {
            ci.cancel();
        }
    }

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V", at = @At("HEAD"), cancellable = true)
    private void onSend(Packet<?> packet, @Nullable ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        if (receiving == PacketFlow.CLIENTBOUND && !PacketBypass.active() && !(dev.features.bots.BotManager.get().isBackground((Connection) (Object) this) && !dev.features.bots.BotContext.muted()) && Ruhtles.EVENT_BUS.isListening(PacketEvent.Send.class) && Ruhtles.EVENT_BUS.post(new PacketEvent.Send(packet)).isCancelled()) {
            ci.cancel();
        }
    }

    @WrapOperation(method = "connect(Ljava/net/InetSocketAddress;Lnet/minecraft/server/network/EventLoopGroupHolder;Lnet/minecraft/network/Connection;)Lio/netty/channel/ChannelFuture;",
        at = @At(value = "INVOKE", target = "Lio/netty/bootstrap/Bootstrap;connect(Ljava/net/InetAddress;I)Lio/netty/channel/ChannelFuture;", remap = false))
    private static ChannelFuture ruhtles$proxy(Bootstrap bootstrap, InetAddress inetHost, int inetPort, Operation<ChannelFuture> original, @Local(argsOnly = true) InetSocketAddress address) {
        dev.game.net.proxy.ProxyEntry proxy = dev.features.bots.net.BotProxy.resolve();
        if (proxy == null || (dev.game.net.proxy.Proxies.PINGING.get() && !dev.game.net.proxy.Proxies.usePings())) {
            return original.call(bootstrap, inetHost, inetPort);
        }
        ChannelHandler vanilla = bootstrap.config().handler();
        String host = address.getHostString();
        bootstrap.handler(new ChannelInitializer<Channel>() {
            @Override
            protected void initChannel(Channel channel) {
                channel.pipeline().addLast(vanilla);
                channel.pipeline().addFirst(dev.game.net.proxy.ProxyHandler.NAME, new dev.game.net.proxy.ProxyHandler(proxy, host, address.getPort(), inetHost));
            }
        });
        return bootstrap.connect(new InetSocketAddress(proxy.host, proxy.port));
    }
}