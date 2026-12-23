package hosting.play.agent.tunnel;

import hosting.play.agent.platform.AgentPlatform;
import hosting.play.agent.platform.LocalBackend;
import hosting.play.agent.protect.ClaimLink;
import hosting.play.agent.protect.ProtectClient;
import hosting.play.agent.protect.ProtectSession;
import hosting.play.agent.protect.TunnelInfo;
import hosting.play.agent.tunnel.central.CentralConnection;
import hosting.play.agent.tunnel.protect.ProtectConnection;
import hosting.play.agent.tunnel.session.SessionLinker;
import hosting.play.agent.voice.VoiceChat;
import io.netty.channel.EventLoop;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.util.concurrent.DefaultThreadFactory;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import lombok.Getter;
import lombok.experimental.Accessors;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.slf4j.Logger;

/**
 * The tunnel agent keeps a single connection to play.hosting central open, and links every player central sends to
 * the local server
 * @author santio
 */
@Accessors(fluent = true)
public final class TunnelAgent {
    private static final Duration SHUTDOWN_TIMEOUT = Duration.ofSeconds(2);

    @Getter private volatile AgentState state = AgentState.STOPPED;
    @Getter private volatile @Nullable String hostname;
    @Getter private volatile @Nullable String failure;
    @Getter private volatile @Nullable Duration latency;

    private @Nullable TokenProvisioner provisioner;
    private @Nullable CentralConnection central;
    private @Nullable ProtectConnection socket;
    private @Nullable Integer maxPlayers;

    private final CompletableFuture<String> ready = new CompletableFuture<>();
    private final List<Consumer<AgentState>> listeners = new CopyOnWriteArrayList<>();
    private final List<CompletableFuture<AgentState>> settling = new ArrayList<>();
    private final TunnelEvents events = new Events();

    private final AgentPlatform platform;
    private final LocalBackend backend;
    private final Logger logger;
    private final EventLoopGroup group;
    private final EventLoop loop;
    private ProtectClient protect;
    private String apiUrl;
    private boolean started;
    private boolean running;

    public TunnelAgent(AgentPlatform platform, LocalBackend backend) {
        final int threads = Math.clamp(Runtime.getRuntime().availableProcessors(), 2, 4);

        this.platform = platform;
        this.backend = backend;
        this.logger = platform.logger();
        this.group = new NioEventLoopGroup(threads, new DefaultThreadFactory("playhosting-agent", true));
        this.loop = this.group.next();
        this.apiUrl = platform.storage().apiUrl();
        this.protect = new ProtectClient(this.apiUrl, platform.software());
    }

    /**
     * Readies the agent once the server is listening, connecting right away if the tunnel was left running
     */
    public void start() {
        this.loop.execute(() -> {
            this.started = true;
            if (this.platform.storage().enabled()) this.begin();
        });
    }

    /**
     * Starts the tunnel and remembers to keep it running across restarts, creating a tunnel first if no token is
     * configured
     * @return a future completing with the state the agent settles in, once connected, failed or stopped
     */
    public CompletableFuture<AgentState> enable() {
        return this.settle(() -> {
            this.reloadStorage();
            this.platform.storage().saveEnabled(true);
            if (!this.started || this.running) return false;

            this.refreshClient();
            this.begin();
            return true;
        });
    }

    /**
     * Stops the tunnel and remembers to keep it stopped across restarts, keeping its token so it can be started again
     * with the same address
     * @return a future completing once the tunnel is stopped
     */
    public CompletableFuture<Void> disable() {
        return CompletableFuture.runAsync(() -> {
            this.reloadStorage();
            this.platform.storage().saveEnabled(false);

            this.running = false;
            this.failure = null;
            this.stopTasks();
            this.transition(AgentState.STOPPED);
            this.applyMaxPlayers(null);
        }, this.loop);
    }

    /**
     * Requests a link to the tunnel's page on the play.hosting dashboard, which links the tunnel to whoever opens it if
     * it does not belong to an account yet
     * @return a future completing with the link, or exceptionally if no tunnel was created yet
     */
    public CompletableFuture<ClaimLink> console() {
        return CompletableFuture.supplyAsync(() -> {
            final @Nullable String token = this.platform.storage().token();
            if (token == null) throw new IllegalStateException("the tunnel was never started");

            return new ProtectSession(this.protect, token);
        }, this.loop).thenCompose(ProtectSession::claim);
    }

    /**
     * Disconnects from play.hosting and connects again, also recovering from a failure
     * @return a future completing with the state the agent settles in, once connected, failed or stopped
     */
    public CompletableFuture<AgentState> restart() {
        return this.settle(this::restartNow);
    }

    /**
     * Forgets the tunnel token and connects with a newly created tunnel, so players join through a new hostname
     * @return a future completing with the state the agent settles in, once connected, failed or stopped
     */
    public CompletableFuture<AgentState> reset() {
        return this.settle(() -> {
            this.platform.storage().clearToken();
            this.hostname = null;
            return this.restartNow();
        });
    }

    /**
     * Reloads the stored settings and connects again with them
     * @return a future completing with the state the agent settles in, once connected, failed or stopped
     */
    public CompletableFuture<AgentState> reload() {
        return this.settle(() -> this.reloadStorage() && this.restartNow());
    }

    /**
     * Switches to the tunnel the token belongs to, such as one created on the play.hosting website, and keeps it
     * running across restarts
     * @param token the token of the tunnel to switch to
     * @return a future completing with the state the agent settles in, or exceptionally if the token belongs to no
     * tunnel, in which case the current tunnel is kept
     */
    public CompletableFuture<AgentState> link(String token) {
        return CompletableFuture.supplyAsync(() -> this.protect, this.loop)
            .thenCompose(protect -> TunnelTokens.verify(protect, token))
            .thenCompose(tunnel -> this.settle(() -> {
                this.platform.storage().saveToken(token);
                this.platform.storage().saveEnabled(true);
                this.hostname = null;

                return this.restartNow();
            }));
    }

    /**
     * Disconnects from play.hosting and releases all resources, the agent cannot be started again afterwards
     */
    public void shutdown() {
        this.ready.cancel(false);

        this.loop.submit(() -> {
            this.running = false;
            this.listeners.clear();
            this.transition(AgentState.STOPPED);
            this.stopTasks();
            this.applyMaxPlayers(null);
        }).awaitUninterruptibly(SHUTDOWN_TIMEOUT.toMillis());

        this.group.shutdownGracefully(0, SHUTDOWN_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
            .awaitUninterruptibly(SHUTDOWN_TIMEOUT.toMillis() * 2);

        this.protect.close();
    }

    /**
     * Completes with the hostname once central accepts the agent, or exceptionally on the first error before that,
     * the agent itself keeps retrying until it is shut down
     * @return a future completing with the hostname players can join through
     */
    public CompletableFuture<String> ready() {
        return this.ready.copy();
    }

    /**
     * Registers a listener called on the agent's event loop whenever its state changes, must not block
     * @param listener the listener to call with the new state
     */
    public void onStateChange(Consumer<AgentState> listener) {
        this.listeners.add(listener);
    }

    public boolean configured() {
        return this.platform.storage().enabled() || this.platform.storage().token() != null;
    }

    private void begin() {
        if (this.running) return;

        this.running = true;
        this.failure = null;
        this.transition(AgentState.CONNECTING);

        final TokenProvisioner provisioner = new TokenProvisioner(this.platform, this.protect, this.loop, this.events);
        this.provisioner = provisioner;
        provisioner.provision().thenAcceptAsync(token -> {
            if (this.provisioner == provisioner) this.connect(token);
        }, this.loop);
    }

    private CompletableFuture<AgentState> settle(BooleanSupplier restart) {
        final CompletableFuture<AgentState> settled = new CompletableFuture<>();

        this.loop.execute(() -> {
            if (restart.getAsBoolean()) this.settling.add(settled);
            else settled.complete(this.state);
        });

        return settled;
    }

    private boolean restartNow() {
        if (!this.started) return false;
        if (!this.platform.storage().enabled()) return false;

        this.running = false;
        this.stopTasks();
        this.refreshClient();

        this.begin();
        return true;
    }

    private boolean reloadStorage() {
        try {
            this.platform.storage().reload();
            return true;
        } catch (RuntimeException error) {
            this.logger.error("Failed to reload the settings", error);
            return false;
        }
    }

    private void refreshClient() {
        final String apiUrl = this.platform.storage().apiUrl();
        if (apiUrl.equals(this.apiUrl)) return;

        final ProtectClient previous = this.protect;
        CompletableFuture.runAsync(previous::close);

        this.apiUrl = apiUrl;
        this.protect = new ProtectClient(apiUrl, this.platform.software());
    }

    private void connect(String token) {
        if (!this.running) return;

        final ProtectSession session = new ProtectSession(this.protect, token);
        final TunnelContext context = new TunnelContext(this.logger, this.loop, session, this.events, this.platform::players);
        final SessionLinker sessions = new SessionLinker(this.logger, this.group, this.backend, VoiceChat.instance()::server);

        final CentralConnection central = new CentralConnection(context, sessions);
        final ProtectConnection socket = new ProtectConnection(context);

        this.central = central;
        this.socket = socket;

        socket.start();
        central.start();
    }

    private void connected(String hostname) {
        if (!this.running) return;

        if (!hostname.equals(this.hostname)) this.logger.info("Players can join at {}", hostname);
        this.hostname = hostname;

        this.ready.complete(hostname);
        this.transition(AgentState.CONNECTED);
    }

    private void tunnel(TunnelInfo tunnel) {
        if (!this.running) return;

        if (this.hostname != null && !tunnel.hostname().equals(this.hostname)) {
            this.logger.info("The tunnel was renamed to {}", tunnel.hostname());
        }

        this.applyMaxPlayers(tunnel.maxPlayers());
    }

    private void applyMaxPlayers(@Nullable Integer limit) {
        if (Objects.equals(limit, this.maxPlayers)) return;

        this.maxPlayers = limit;

        try {
            this.platform.maxPlayers(limit);
        } catch (RuntimeException error) {
            this.logger.warn("Failed to apply the player limit", error);
        }
    }

    private void disconnected() {
        if (this.running) this.transition(AgentState.RECONNECTING);
    }

    private void retrying(String reason) {
        this.logger.warn(reason);
        this.ready.completeExceptionally(new IllegalStateException(reason));
    }

    private void fail(Failure failure) {
        if (!this.running) return;

        this.running = false;
        this.failure = failure.message();
        this.logger.error(failure.message());
        this.transition(failure.state());
        this.ready.completeExceptionally(new IllegalStateException(failure.message()));

        this.stopTasks();
        this.applyMaxPlayers(null);
    }

    private void transition(AgentState state) {
        if (this.state == state) return;

        this.state = state;
        if (state != AgentState.CONNECTED) this.latency = null;

        for (final Consumer<AgentState> listener : this.listeners) {
            try {
                listener.accept(state);
            } catch (RuntimeException error) {
                this.logger.warn("A tunnel state listener failed", error);
            }
        }

        if (state != AgentState.CONNECTED && state != AgentState.STOPPED && !state.failed()) return;

        for (final CompletableFuture<AgentState> settled : this.settling) settled.complete(state);
        this.settling.clear();
    }

    private void stopTasks() {
        if (this.provisioner != null) this.provisioner.stop();
        if (this.central != null) this.central.close();
        if (this.socket != null) this.socket.close();

        this.provisioner = null;
        this.central = null;
        this.socket = null;
    }

    /**
     * Applies what the connections report to the agent's state
     * @author polar
     */
    private final class Events implements TunnelEvents {

        @Override
        public void connected(String hostname) {
            TunnelAgent.this.connected(hostname);
        }

        @Override
        public void disconnected() {
            TunnelAgent.this.disconnected();
        }

        @Override
        public void tunnel(TunnelInfo tunnel) {
            TunnelAgent.this.tunnel(tunnel);
        }

        @Override
        public void measured(Duration latency) {
            TunnelAgent.this.latency = latency;
        }

        @Override
        public void retrying(String reason) {
            TunnelAgent.this.retrying(reason);
        }

        @Override
        public void failed(Failure failure) {
            TunnelAgent.this.loop.execute(() -> TunnelAgent.this.fail(failure));
        }
    }
}
