package hosting.play.agent.modded.tunnel;

import hosting.play.agent.protect.ClaimLink;
import hosting.play.agent.protect.ProtectException;
import hosting.play.agent.protect.TunnelInfo;
import hosting.play.agent.tunnel.AgentState;
import hosting.play.agent.tunnel.TunnelAgent;
import hosting.play.agent.tunnel.TunnelRuntime;
import hosting.play.agent.tunnel.TunnelTokens;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A tunnel to a server running inside the game, every world reuses the same tunnel through the stored token
 * @author santio
 */
public final class TunnelSession implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger("playhosting");
    private static final Duration READY_TIMEOUT = Duration.ofSeconds(30);
    private static final String TIMEOUT_REASON = "play.hosting did not respond in time";

    private final TunnelRuntime runtime;
    private final TunnelAgent agent;

    /**
     * Hooks into the server's network and starts connecting the tunnel, blocking briefly while binding a local listener
     * @param server the server players are tunneled to
     * @throws IllegalStateException if the server's network could not be hooked into
     */
    public TunnelSession(LocalServer server) {
        final ModdedStorage storage = new ModdedStorage(server.directory(), LOGGER);

        this.runtime = new TunnelRuntime(new ModdedPlatform(server, LOGGER, storage));
        this.agent = this.runtime.agent();

        try {
            this.runtime.start(server.channel());
        } catch (ReflectiveOperationException | RuntimeException error) {
            this.runtime.close();
            throw new IllegalStateException("Failed to hook into the world's network: " + error.getMessage(), error);
        }

        this.agent.enable();
    }

    /**
     * Verifies and stores a token while no world is shared, so the next shared world uses its tunnel
     * @param server the server whose directory the token is stored in
     * @param token the tunnel token
     * @return a future completing once the token is stored, or exceptionally if it belongs to no tunnel
     */
    public static CompletableFuture<TunnelInfo> store(LocalServer server, String token) {
        final ModdedStorage storage = new ModdedStorage(server.directory(), LOGGER);
        return TunnelTokens.store(storage, server.software(), token);
    }

    /**
     * @see TunnelAgent#console()
     */
    public CompletableFuture<ClaimLink> console() {
        return this.agent.console();
    }

    /**
     * @see TunnelAgent#link(String)
     */
    public CompletableFuture<AgentState> link(String token) {
        return this.agent.link(token);
    }

    /**
     * @return a future completing with the hostname once players can join through the tunnel, or exceptionally with
     * the reason it could not be opened
     */
    public CompletableFuture<String> ready() {
        return this.agent.ready()
            .orTimeout(READY_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
            .exceptionallyCompose(error -> CompletableFuture.failedFuture(this.describe(error)));
    }

    /**
     * Registers a listener called off the game threads whenever the state of the tunnel changes
     * @param listener the listener to call with the new state
     */
    public void onStateChange(Consumer<AgentState> listener) {
        this.agent.onStateChange(listener);
    }

    /**
     * @return the current state of the tunnel
     */
    public AgentState state() {
        return this.agent.state();
    }

    /**
     * @return the hostname players currently join with, or null if the tunnel was never ready
     */
    public @Nullable String hostname() {
        return this.agent.hostname();
    }

    /**
     * @return the reason the tunnel stopped, or null if it has not given up
     */
    public @Nullable String failure() {
        return this.agent.failure();
    }

    /**
     * Disconnects the tunnel and releases its resources, blocking for a few seconds at most
     */
    @Override
    public void close() {
        this.runtime.close();
    }

    private Throwable describe(Throwable error) {
        final Throwable cause = ProtectException.unwrap(error);
        if (cause instanceof TimeoutException) return new IllegalStateException(TIMEOUT_REASON, cause);

        return cause;
    }
}
