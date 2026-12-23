package hosting.play.agent.command.tunnel;

import hosting.play.agent.command.CommandOutput;
import hosting.play.agent.command.message.Message;
import hosting.play.agent.command.message.MessageColor;
import hosting.play.agent.protect.ClaimLink;
import hosting.play.agent.tunnel.AgentState;
import hosting.play.agent.tunnel.TunnelAgent;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * What the /tunnel command reports
 * @author polar
 */
public sealed interface TunnelOutput extends CommandOutput {

    /**
     * @param hostname the hostname players join with
     * @param connected whether the agent is connected, or reconnecting
     */
    record Online(String hostname, boolean connected) implements TunnelOutput {}

    record Connecting() implements TunnelOutput {}

    record Stopped() implements TunnelOutput {}

    /**
     * @param reason why the agent gave up
     */
    record Failed(String reason) implements TunnelOutput {}

    record Reconnecting() implements TunnelOutput {}

    record ResetWarning() implements TunnelOutput {}

    record Resetting() implements TunnelOutput {}

    record Reloading() implements TunnelOutput {}

    record Starting() implements TunnelOutput {}

    record Disabled() implements TunnelOutput {}

    record Setup() implements TunnelOutput {}

    /**
     * @param link the link to the tunnel's dashboard page
     */
    record Console(ClaimLink link) implements TunnelOutput {}

    /**
     * @param reason why no link could be created
     */
    record ConsoleFailed(String reason) implements TunnelOutput {}

    record Linking() implements TunnelOutput {}

    /**
     * The token was stored but is only used the next time the tunnel starts
     */
    record LinkSaved() implements TunnelOutput {}

    /**
     * @param reason why the tunnel could not be switched to, the current tunnel is kept
     */
    record LinkFailed(String reason) implements TunnelOutput {}

    /**
     * @return the current status of the agent
     */
    static TunnelOutput status(TunnelAgent agent) {
        final AgentState state = agent.state();

        final @Nullable String failure = agent.failure();
        if (failure != null) return new Failed(failure);
        if (state == AgentState.STOPPED) return new Stopped();

        final @Nullable String hostname = agent.hostname();
        if (hostname == null) return new Connecting();

        return new Online(hostname, state == AgentState.CONNECTED);
    }

    @Override
    default Message render() {
        return switch (this) {
            case Online(String hostname, boolean connected) -> Message.builder()
                .text(connected ? "■ Online" : "■ Reconnecting...", connected ? MessageColor.SUCCESS : MessageColor.WARNING)
                .newline()
                .text("Join at ", MessageColor.MUTED)
                .copyable(hostname, MessageColor.GOLD)
                .build();
            case Connecting() -> Message.builder()
                .text("■ Connecting to play.hosting...", MessageColor.WARNING)
                .build();
            case Stopped() -> Message.builder()
                .text("■ Offline", MessageColor.ERROR)
                .newline()
                .text("The tunnel is not running. ", MessageColor.MUTED)
                .command("Start it", MessageColor.SUCCESS, "/tunnel start")
                .build();
            case Failed(String reason) -> Message.builder()
                .text("■ Stopped", MessageColor.ERROR)
                .newline()
                .text(reason, MessageColor.MUTED)
                .build();
            case Reconnecting() -> Message.of("■ Reconnecting to play.hosting...", MessageColor.WARNING);
            case ResetWarning() -> Message.builder()
                .text("■ Reset the tunnel?", MessageColor.WARNING)
                .newline()
                .text("Players will have to join through a new address. ", MessageColor.MUTED)
                .command("Confirm", MessageColor.ERROR, "/tunnel reset confirm")
                .build();
            case Resetting() -> Message.of("■ Creating a new tunnel...", MessageColor.WARNING);
            case Reloading() -> Message.of("■ Reloaded .play/data.json, reconnecting...", MessageColor.WARNING);
            case Starting() -> Message.of("■ Starting the tunnel...", MessageColor.WARNING);
            case Disabled() -> Message.builder()
                .text("■ Tunnel stopped", MessageColor.ERROR)
                .newline()
                .text("It stays stopped across restarts and keeps its address. ", MessageColor.MUTED)
                .command("Start it again", MessageColor.SUCCESS, "/tunnel start")
                .build();
            case Setup() -> Message.builder()
                .text("■ No tunnel set up", MessageColor.GOLD)
                .newline()
                .text("You don't have a Play Protect Tunnel setup! ", MessageColor.WARNING)
                .text("No one can access your server yet.", MessageColor.MUTED)
                .newline()
                .text("Run ", MessageColor.MUTED)
                .command("/tunnel start", MessageColor.SUCCESS, "/tunnel start")
                .text(" to create one, then ", MessageColor.MUTED)
                .command("/tunnel console", MessageColor.TEXT, "/tunnel console")
                .text(" to link it to your account.", MessageColor.MUTED)
                .build();
            case Console(ClaimLink link) when link.claimed() -> Message.builder()
                .text("■ Tunnel console", MessageColor.GOLD)
                .newline()
                .link("Open the play.hosting dashboard", MessageColor.TEXT, link.url().toASCIIString())
                .build();
            case Console(ClaimLink link) -> Message.builder()
                .text("■ Link this tunnel to your account", MessageColor.GOLD)
                .newline()
                .text("Anyone who opens this link can claim the tunnel, it works once within 10 minutes.", MessageColor.MUTED)
                .newline()
                .link(link.url().toASCIIString(), MessageColor.TEXT, link.url().toASCIIString())
                .build();
            case ConsoleFailed(String reason) -> Message.builder()
                .text("■ Could not open the console", MessageColor.ERROR)
                .newline()
                .text(reason, MessageColor.MUTED)
                .build();
            case Linking() -> Message.of("■ Switching to your play.hosting tunnel...", MessageColor.WARNING);
            case LinkSaved() -> Message.builder()
                .text("■ Tunnel linked", MessageColor.SUCCESS)
                .newline()
                .text("Your tunnel has successfully been linked.", MessageColor.MUTED)
                .build();
            case LinkFailed(String reason) -> Message.builder()
                .text("■ Could not link the tunnel", MessageColor.ERROR)
                .newline()
                .text(reason, MessageColor.MUTED)
                .build();
        };
    }
}
