package hosting.play.agent.modded.client.tunnel;

import hosting.play.agent.command.CommandNode;
import hosting.play.agent.modded.client.host.IntegratedLocalServer;
import hosting.play.agent.modded.tunnel.IntegratedTunnelCommand;
import hosting.play.agent.modded.tunnel.LocalServer;
import hosting.play.agent.modded.tunnel.TunnelController;
import hosting.play.agent.modded.tunnel.TunnelPhase;
import hosting.play.agent.modded.tunnel.TunnelStatus;
import hosting.play.agent.tunnel.AgentState;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import lombok.Getter;
import lombok.experimental.Accessors;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.HttpUtil;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Shares the singleplayer world through a play.hosting tunnel, opening it to LAN first if needed
 * @author santio
 */
@Accessors(fluent = true)
public final class LanTunnel {
    @Getter private static final LanTunnel instance = new LanTunnel();
    private LanTunnel() {}

    private static final String UNKNOWN_REASON = "unknown error";

    private boolean reconnecting;

    /**
     * Opens the singleplayer world to LAN and creates a tunnel to it in the background, must be called on the client
     * thread
     */
    public void start() {
        final Minecraft minecraft = Minecraft.getInstance();
        final @Nullable IntegratedServer server = minecraft.getSingleplayerServer();
        if (server == null) return;
        if (TunnelController.instance().status().active()) return;

        if (!this.publish(server)) {
            this.notify(Component.translatable("playhosting.tunnel.publish_failed").withStyle(ChatFormatting.RED));
            return;
        }

        final @Nullable CompletableFuture<String> pending = TunnelController.instance().start(
            new IntegratedLocalServer(server),
            state -> minecraft.execute(() -> this.onStateChange(state))
        );

        if (pending == null) return;

        this.reconnecting = false;
        this.notify(Component.translatable("playhosting.tunnel.starting").withStyle(ChatFormatting.GRAY));
        pending.whenComplete((hostname, error) -> minecraft.execute(() -> this.onReady(hostname, error)));
    }

    /**
     * Closes the tunnel if one is open or being opened, without blocking the calling thread
     */
    public void stop() {
        TunnelController.instance().stop();
    }

    /**
     * @return the /tunnel command letting the host switch to a tunnel created on the play.hosting website
     */
    public CommandNode command() {
        return IntegratedTunnelCommand.create(this::localServer);
    }

    private @Nullable LocalServer localServer() {
        final @Nullable IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return null;

        return new IntegratedLocalServer(server);
    }

    /**
     * Opens the world to LAN
     */
    private boolean publish(IntegratedServer server) {
        if (server.isPublished()) return true;

        final boolean guestCommands = server.getWorldData().isAllowCommands();

        return server.publishServer(null, guestCommands, HttpUtil.getAvailablePort());
    }

    private void onReady(@Nullable String hostname, @Nullable Throwable error) {
        if (error == null && hostname != null) {
            this.notify(Component.translatable("playhosting.tunnel.ready", this.hostname(hostname)));
            return;
        }

        final @Nullable String failure = this.failure();
        if (failure == null) return;

        this.notify(Component.translatable("playhosting.tunnel.failed", failure).withStyle(ChatFormatting.RED));
    }

    private void onStateChange(AgentState state) {
        if (state.failed()) {
            final @Nullable String failure = this.failure();
            if (failure != null) this.notify(this.stopped(state, failure).withStyle(ChatFormatting.RED));
            return;
        }

        if (!TunnelController.instance().status().active()) return;

        if (state == AgentState.RECONNECTING) {
            CompletableFuture.delayedExecutor(2, TimeUnit.SECONDS, Minecraft.getInstance()).execute(this::announceReconnecting);
            return;
        }

        if (state == AgentState.CONNECTED && this.reconnecting) {
            this.reconnecting = false;
            this.notify(Component.translatable("playhosting.tunnel.reconnected").withStyle(ChatFormatting.GREEN));
        }
    }

    /**
     * Tells the player the tunnel lost its connection, unless it already reconnected, so brief drops such as a rename
     * stay silent
     */
    private void announceReconnecting() {
        if (this.reconnecting) return;
        if (TunnelController.instance().status().phase() != TunnelPhase.RECONNECTING) return;

        this.reconnecting = true;
        this.notify(Component.translatable("playhosting.tunnel.reconnecting").withStyle(ChatFormatting.YELLOW));
    }

    /**
     * @return the reason the last tunnel failed, or null if it was not stopped by a failure
     */
    private @Nullable String failure() {
        final TunnelStatus status = TunnelController.instance().status();
        if (status.phase() != TunnelPhase.FAILED) return null;

        return Objects.requireNonNullElse(status.failure(), UNKNOWN_REASON);
    }

    private MutableComponent stopped(AgentState state, String reason) {
        return switch (state) {
            case REPLACED -> Component.translatable("playhosting.tunnel.replaced");
            case SUSPENDED -> Component.translatable("playhosting.tunnel.suspended");
            default -> Component.translatable("playhosting.tunnel.stopped", reason);
        };
    }

    private MutableComponent hostname(String hostname) {
        return Component.literal(hostname).withStyle(style -> style
            .withColor(ChatFormatting.GREEN)
            .withUnderlined(true)
            .withClickEvent(new ClickEvent.CopyToClipboard(hostname))
            .withHoverEvent(new HoverEvent.ShowText(Component.translatable("playhosting.tunnel.copy")))
        );
    }

    private void notify(Component message) {
        final Minecraft minecraft = Minecraft.getInstance();

        minecraft.gui.getChat().addClientSystemMessage(message);
        minecraft.getNarrator().saySystemQueued(message);
    }
}
