package hosting.play.agent.modded.tunnel;

import hosting.play.agent.protect.ClaimLink;
import hosting.play.agent.protect.ProtectException;
import hosting.play.agent.tunnel.AgentState;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import lombok.Getter;
import lombok.experimental.Accessors;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Owns the tunnel sharing the current world, tracking its lifecycle so it can be shown to the player hosting it
 * @author santio
 */
@Accessors(fluent = true)
public final class TunnelController {
    @Getter private static final TunnelController instance = new TunnelController();
    private TunnelController() {}

    private static final String UNKNOWN_REASON = "unknown error";

    private volatile @Nullable String failure;

    private final AtomicReference<@Nullable Attempt> attempt = new AtomicReference<>();

    /**
     * @return the current status of the tunnel, safe to call from any thread
     */
    public TunnelStatus status() {
        final @Nullable Attempt current = this.attempt.get();
        if (current != null) return current.status();

        final @Nullable String reason = this.failure;
        if (reason == null) return TunnelStatus.OFFLINE;

        return new TunnelStatus(TunnelPhase.FAILED, null, null, reason);
    }

    /**
     * Starts tunneling players to the given server in the background
     * @param server the server players are tunneled to
     * @param listener called off the game threads whenever the state of the tunnel changes once players could join
     * through it, after the controller itself handled the change
     * @return a future completing with the hostname once players can join through the tunnel, or exceptionally with
     * the reason it could not be opened, or null if a tunnel is already open or being opened
     */
    public @Nullable CompletableFuture<String> start(LocalServer server, Consumer<AgentState> listener) {
        final Attempt created = new Attempt();
        if (!this.attempt.compareAndSet(null, created)) return null;

        this.failure = null;

        return created.open(server, state -> this.onStateChange(created, state, listener))
            .whenComplete((hostname, error) -> {
                if (error != null) this.fail(created, this.reason(error));
            });
    }

    /**
     * Requests a link to the tunnel's page on the play.hosting dashboard
     * @return a future completing with the link
     */
    public CompletableFuture<ClaimLink> console() {
        final @Nullable Attempt current = this.attempt.get();
        if (current == null) return CompletableFuture.failedFuture(new IllegalStateException("the world is not shared"));

        return current.session.thenCompose(TunnelSession::console);
    }

    /**
     * Switches the shared world to the tunnel the token belongs to
     * @param token the tunnel token
     * @return a future completing with the state the tunnel settles in, or exceptionally if the token belongs to no
     * tunnel or the world is not shared
     */
    public CompletableFuture<AgentState> link(String token) {
        final @Nullable Attempt current = this.attempt.get();
        if (current == null) return CompletableFuture.failedFuture(new IllegalStateException("the world is not shared"));

        return current.session.thenCompose(session -> session.link(token));
    }

    /**
     * Closes the tunnel if one is open or being opened, without blocking the calling thread
     */
    public void stop() {
        this.failure = null;

        final @Nullable Attempt current = this.attempt.getAndSet(null);
        if (current == null) return;

        current.close();
    }

    private void onStateChange(Attempt source, AgentState state, Consumer<AgentState> listener) {
        if (this.attempt.get() != source) return;

        if (state.failed()) {
            final String reason = Objects.requireNonNullElse(source.failure(), UNKNOWN_REASON);
            this.fail(source, reason);
        }

        if (source.ready()) listener.accept(state);
    }

    private void fail(Attempt failed, String reason) {
        if (!this.attempt.compareAndSet(failed, null)) return;

        this.failure = reason;
        failed.close();
    }

    private String reason(Throwable error) {
        final @Nullable String message = ProtectException.unwrap(error).getMessage();
        return Objects.requireNonNullElse(message, UNKNOWN_REASON);
    }

    /**
     * A single attempt at opening a tunnel, never reused once closed
     * @author santio
     */
    private static final class Attempt {
        private volatile @Nullable String hostname;
        private volatile @Nullable Instant connectedAt;

        private final CompletableFuture<TunnelSession> session = new CompletableFuture<>();

        private CompletableFuture<String> open(LocalServer server, Consumer<AgentState> listener) {
            return this.session.completeAsync(() -> new TunnelSession(server))
                .thenCompose(created -> {
                    created.onStateChange(listener);
                    return created.ready();
                })
                .thenApply(this::onReady);
        }

        private String onReady(String hostname) {
            this.connectedAt = Instant.now();
            this.hostname = hostname;

            return hostname;
        }

        private boolean ready() {
            return this.hostname != null;
        }

        private @Nullable String failure() {
            final @Nullable TunnelSession current = this.session.getNow(null);
            if (current == null) return null;

            return current.failure();
        }

        private TunnelStatus status() {
            final @Nullable TunnelSession created = this.session.getNow(null);
            if (this.hostname == null || created == null) return new TunnelStatus(TunnelPhase.CONNECTING, null, null, null);

            final String current = Objects.requireNonNullElse(created.hostname(), this.hostname);

            if (created.state() != AgentState.CONNECTED) {
                return new TunnelStatus(TunnelPhase.RECONNECTING, current, this.connectedAt, null);
            }

            return new TunnelStatus(TunnelPhase.CONNECTED, current, this.connectedAt, null);
        }

        private void close() {
            this.session.thenAcceptAsync(TunnelSession::close);
        }
    }
}
