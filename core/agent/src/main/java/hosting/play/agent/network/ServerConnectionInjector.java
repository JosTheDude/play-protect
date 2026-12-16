package hosting.play.agent.network;

import hosting.play.agent.platform.LocalBackend;
import io.netty.bootstrap.Bootstrap;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.AbstractChannel;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.ServerChannel;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.util.concurrent.DefaultThreadFactory;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Hooks into the server's network stack with a loopback-only listener that initializes connections with the
 * server's own channel initializer
 * @author santio
 */
public final class ServerConnectionInjector implements LocalBackend, AutoCloseable {
    private static final String ACCEPTOR_CLASS = "io.netty.bootstrap.ServerBootstrap$ServerBootstrapAcceptor";
    private static final String PROXY_DECODER_CLASS = "io.netty.handler.codec.haproxy.HAProxyMessageDecoder";
    private static final InetSocketAddress LOOPBACK = new InetSocketAddress(InetAddress.getLoopbackAddress(), 0);

    private volatile @Nullable Channel server;

    private final Map<Integer, InetSocketAddress> clients = new ConcurrentHashMap<>();
    private final EventLoopGroup group = new NioEventLoopGroup(
        Runtime.getRuntime().availableProcessors(),
        new DefaultThreadFactory("playhosting-local", true)
    );

    /**
     * Binds a loopback listener that initializes connections with the server's channel initializer, must be called
     * after the server started listening
     * @param server the channel the server accepts Java players on
     * @return the loopback listener tunnelled players are accepted on
     * @throws ReflectiveOperationException if the server's channel initializer could not be found
     */
    public Channel inject(Channel server) throws ReflectiveOperationException {
        final ChannelHandler acceptor = this.acceptor(server);
        final ChannelHandler childHandler = field(acceptor, "childHandler");
        final EventLoopGroup childGroup = field(acceptor, "childGroup");

        final Field remoteAddress = AbstractChannel.class.getDeclaredField("remoteAddress");
        remoteAddress.setAccessible(true);

        final Channel listener = this.bootstrap(server, childGroup)
            .childOption(ChannelOption.TCP_NODELAY, true)
            .childHandler(new ChannelInitializer<Channel>() {
                @Override
                protected void initChannel(Channel channel) throws IllegalAccessException {
                    ServerConnectionInjector.this.initialize(channel, childHandler, remoteAddress);
                }
            })
            .bind(LOOPBACK)
            .syncUninterruptibly()
            .channel();

        this.server = listener;
        return listener;
    }

    @Override
    public ChannelFuture connect(InetSocketAddress client, ChannelHandler handler) {
        final @Nullable Channel listener = this.server;
        if (listener == null) throw new IllegalStateException("the server network has not been injected yet");

        final Channel channel = new Bootstrap()
            .group(this.group)
            .channel(NioSocketChannel.class)
            .option(ChannelOption.TCP_NODELAY, true)
            .handler(handler)
            .register()
            .channel();

        final ChannelPromise promise = channel.newPromise();

        channel.bind(LOOPBACK).addListener((ChannelFuture bound) -> {
            if (!bound.isSuccess()) {
                promise.tryFailure(bound.cause());
                channel.close();
                return;
            }

            final int port = ((InetSocketAddress) channel.localAddress()).getPort();
            this.clients.put(port, client);
            channel.closeFuture().addListener(closed -> this.clients.remove(port, client));

            channel.connect(listener.localAddress()).addListener((ChannelFuture connected) -> {
                if (connected.isSuccess()) {
                    promise.trySuccess();
                    return;
                }

                promise.tryFailure(connected.cause());
                channel.close();
            });
        });

        return promise;
    }

    /**
     * @param address the remote address of a connection to the server
     * @return whether the connection is a player linked through this listener
     */
    public boolean tunnelled(SocketAddress address) {
        return this.clients.containsValue(address);
    }

    @Override
    public void close() {
        final @Nullable Channel channel = this.server;
        if (channel != null) channel.close().awaitUninterruptibly(1, TimeUnit.SECONDS);

        this.group.shutdownGracefully(0, 1, TimeUnit.SECONDS);
    }

    private ServerBootstrap bootstrap(Channel server, EventLoopGroup childGroup) {
        if (!this.reusable(server)) {
            return new ServerBootstrap()
                .group(this.group)
                .channel(NioServerSocketChannel.class);
        }

        final Class<? extends ServerChannel> type = server.getClass().asSubclass(ServerChannel.class);

        return new ServerBootstrap()
            .group(server.eventLoop().parent(), childGroup)
            .channel(type);
    }

    private boolean reusable(Channel server) {
        if (!(server instanceof ServerChannel)) return false;
        if (!(server.localAddress() instanceof InetSocketAddress)) return false;

        try {
            server.getClass().getConstructor();
            return true;
        } catch (NoSuchMethodException error) {
            return false;
        }
    }

    private void initialize(Channel channel, ChannelHandler childHandler, Field remoteAddress)
        throws IllegalAccessException {
        final @Nullable InetSocketAddress client = this.client(channel.remoteAddress());
        if (client != null && channel instanceof AbstractChannel) remoteAddress.set(channel, client);

        final ChannelPipeline pipeline = channel.pipeline();
        pipeline.addLast(childHandler);

        pipeline.forEach(entry -> {
            if (entry.getValue().getClass().getName().equals(PROXY_DECODER_CLASS)) pipeline.remove(entry.getValue());
        });
    }

    private @Nullable InetSocketAddress client(@Nullable SocketAddress loopback) {
        if (!(loopback instanceof InetSocketAddress address)) return null;
        return this.clients.get(address.getPort());
    }

    private ChannelHandler acceptor(Channel server) throws ReflectiveOperationException {
        for (final Map.Entry<String, ChannelHandler> entry : server.pipeline()) {
            final ChannelHandler handler = entry.getValue();
            if (handler.getClass().getName().equals(ACCEPTOR_CLASS)) return handler;
        }

        throw new ReflectiveOperationException("failed to find the acceptor of the server channel");
    }

    @SuppressWarnings("unchecked")
    private static <T> T field(Object owner, String name) throws ReflectiveOperationException {
        final Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);

        return (T) field.get(owner);
    }
}
