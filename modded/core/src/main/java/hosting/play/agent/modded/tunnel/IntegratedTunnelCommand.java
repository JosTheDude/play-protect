package hosting.play.agent.modded.tunnel;

import hosting.play.agent.command.CommandNode;
import hosting.play.agent.command.tunnel.TunnelCommand;
import hosting.play.agent.command.tunnel.TunnelOutput;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import lombok.experimental.UtilityClass;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * The /tunnel command of singleplayer worlds, letting the host switch to a tunnel created on the play.hosting website
 * @author santio
 */
@UtilityClass
public class IntegratedTunnelCommand {
    private static final String UNKNOWN_REASON = "unknown error";

    /**
     * @param server the world currently open, or null if there is none
     * @return the command tree
     */
    public static CommandNode create(Supplier<@Nullable LocalServer> server) {
        return CommandNode.literal("tunnel")
            .permission(TunnelCommand.LINK_PERMISSION)
            .then(TunnelCommand.link(token -> link(server, token)))
            .build();
    }

    private static CompletableFuture<TunnelOutput> link(Supplier<@Nullable LocalServer> server, String token) {
        final TunnelController controller = TunnelController.instance();
        if (controller.status().active()) {
            return TunnelCommand.settled(controller.link(token), () -> status(controller.status()));
        }

        final @Nullable LocalServer local = server.get();
        if (local == null) return CompletableFuture.failedFuture(new IllegalStateException("no world is open"));

        return TunnelSession.store(local, token).thenApply(tunnel -> new TunnelOutput.LinkSaved());
    }

    private static TunnelOutput status(TunnelStatus status) {
        final @Nullable String hostname = status.hostname();

        return switch (status.phase()) {
            case CONNECTED -> new TunnelOutput.Online(Objects.requireNonNull(hostname), true);
            case RECONNECTING -> new TunnelOutput.Online(Objects.requireNonNull(hostname), false);
            case CONNECTING -> new TunnelOutput.Connecting();
            case FAILED -> new TunnelOutput.Failed(Objects.requireNonNullElse(status.failure(), UNKNOWN_REASON));
            case OFFLINE -> new TunnelOutput.LinkSaved();
        };
    }
}
