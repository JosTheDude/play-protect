package hosting.play.agent.proxy;

import hosting.play.agent.command.CommandNode;
import hosting.play.agent.command.CommandReply;
import hosting.play.agent.command.tunnel.TunnelCommand;
import hosting.play.agent.platform.FileStorage;
import hosting.play.agent.platform.PlayerLimit;
import hosting.play.agent.tunnel.TunnelRuntime;
import io.netty.channel.Channel;
import java.nio.file.Path;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import lombok.Getter;
import lombok.experimental.Accessors;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.slf4j.Logger;

/**
 * Runs the play.hosting tunnel agent on a proxy
 * @author polar
 */
@Accessors(fluent = true)
public final class ProxyAgent {
    private static final long SETUP_HINT_DELAY_SECONDS = 1;

    @Getter private final PlayerLimit limit = new PlayerLimit();

    private final Logger logger;
    private final CommandReply console;

    private @Nullable TunnelRuntime runtime;
    private boolean started;

    public ProxyAgent(Logger logger, CommandReply console) {
        this.logger = logger;
        this.console = console;
    }

    /**
     * Creates the agent, without connecting, and reads its settings
     * @param software free text describing the proxy and agent
     * @param online the unique ids of the players online
     * @return the /tunnel command
     */
    public synchronized CommandNode enable(String software, Supplier<Collection<UUID>> online) {
        final FileStorage storage = new FileStorage(Path.of("").toAbsolutePath(), this.logger);
        final ProxyPlatform platform = new ProxyPlatform(software, this.logger, storage, this.limit, online);
        final TunnelRuntime runtime = new TunnelRuntime(platform);
        this.runtime = runtime;

        return TunnelCommand.create(runtime.agent());
    }

    /**
     * Hooks into the proxy network and starts the agent, once the proxy is listening
     * @param lookup finds the channel the proxy accepts Java players on
     * @return whether the agent no longer waits for the proxy to listen
     */
    public synchronized boolean listening(ChannelLookup lookup) {
        if (this.runtime == null || this.started) return true;

        try {
            final @Nullable Channel channel = lookup.find();
            if (channel == null) return false;

            this.started = true;
            this.runtime.start(channel);
            this.announceSetup(this.runtime);
        } catch (ReflectiveOperationException | RuntimeException error) {
            this.started = true;
            this.logger.error("Failed to hook into the proxy network, the tunnel is disabled", error);
        }

        return true;
    }

    private void announceSetup(TunnelRuntime runtime) {
        CompletableFuture.delayedExecutor(SETUP_HINT_DELAY_SECONDS, TimeUnit.SECONDS)
            .execute(() -> TunnelCommand.announceSetup(runtime.agent(), this.console));
    }

    /**
     * Disconnects the agent and unhooks from the proxy network
     */
    public synchronized void disable() {
        if (this.runtime != null) this.runtime.close();
        this.runtime = null;
    }
}
