package hosting.play.agent.command.tunnel;

import hosting.play.agent.command.CommandNode;
import hosting.play.agent.command.CommandReply;
import hosting.play.agent.protect.ProtectException;
import hosting.play.agent.tunnel.AgentState;
import hosting.play.agent.tunnel.TunnelAgent;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * The /tunnel command, showing where players can join and managing the agent
 * @author polar
 */
@UtilityClass
public class TunnelCommand {
    public static final String PERMISSION = "play.protect.status";
    public static final String START_PERMISSION = "play.protect.start";
    public static final String STOP_PERMISSION = "play.protect.stop";
    public static final String CONSOLE_PERMISSION = "play.protect.console";
    public static final String RECONNECT_PERMISSION = "play.protect.reconnect";
    public static final String RESET_PERMISSION = "play.protect.reset";
    public static final String RELOAD_PERMISSION = "play.protect.reload";
    public static final String TOKEN_PERMISSION = "play.protect.token";

    private static final long SETTLE_TIMEOUT_SECONDS = 30;
    private static final Pattern TOKEN_FORMAT = Pattern.compile("[!-~]+");

    public static CommandNode create(TunnelAgent agent) {
        return CommandNode.literal("tunnel")
            .permission(PERMISSION)
            .replies(() -> TunnelOutput.status(agent))
            .then(CommandNode.literal("start")
                .permission(START_PERMISSION)
                .executes(reply -> {
                    reply.send(new TunnelOutput.Starting());
                    followUp(agent, agent.enable(), reply);
                }))
            .then(CommandNode.literal("stop")
                .permission(STOP_PERMISSION)
                .executes(reply -> agent.disable().thenRun(() -> reply.send(new TunnelOutput.Disabled()))))
            .then(CommandNode.literal("console")
                .permission(CONSOLE_PERMISSION)
                .executes(reply -> agent.console().whenComplete((link, error) -> {
                    if (error == null) reply.send(new TunnelOutput.Console(link));
                    else reply.send(new TunnelOutput.ConsoleFailed(reason(error)));
                })))
            .then(CommandNode.literal("reconnect")
                .permission(RECONNECT_PERMISSION)
                .executes(reply -> {
                    reply.send(new TunnelOutput.Reconnecting());
                    followUp(agent, agent.restart(), reply);
                }))
            .then(CommandNode.literal("reset")
                .permission(RESET_PERMISSION)
                .replies(TunnelOutput.ResetWarning::new)
                .then(CommandNode.literal("confirm").executes(reply -> {
                    reply.send(new TunnelOutput.Resetting());
                    followUp(agent, agent.reset(), reply);
                })))
            .then(CommandNode.literal("reload")
                .permission(RELOAD_PERMISSION)
                .executes(reply -> {
                    reply.send(new TunnelOutput.Reloading());
                    followUp(agent, agent.reload(), reply);
                }))
            .then(CommandNode.literal("token")
                .permission(TOKEN_PERMISSION)
                .argument("token", (typed, reply) -> {
                    final String token = typed.strip();
                    if (!TOKEN_FORMAT.matcher(token).matches()) {
                        reply.send(new TunnelOutput.TokenRejected("Paste the whole token, without spaces."));
                        return;
                    }

                    reply.send(new TunnelOutput.ChangingToken());
                    agent.useToken(token)
                        .completeOnTimeout(null, SETTLE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                        .whenComplete((state, error) -> {
                            if (error != null) reply.send(new TunnelOutput.TokenRejected(tokenReason(error)));
                            else if (state == AgentState.STOPPED) reply.send(new TunnelOutput.TokenSaved());
                            else reply.send(TunnelOutput.status(agent));
                        });
                }))
            .build();
    }

    public static void announceSetup(TunnelAgent agent, CommandReply console) {
        if (!agent.configured()) console.send(new TunnelOutput.Setup());
    }

    private static void followUp(TunnelAgent agent, CompletableFuture<AgentState> settled, CommandReply reply) {
        settled.completeOnTimeout(null, SETTLE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .thenRun(() -> reply.send(TunnelOutput.status(agent)));
    }

    private static String tokenReason(Throwable error) {
        final boolean unknown = Objects.equals(ProtectException.statusOf(error), ProtectException.UNAUTHORIZED);
        return unknown ? "No tunnel uses that token." : reason(error);
    }

    private static String reason(Throwable error) {
        final Throwable cause = ProtectException.unwrap(error);
        return Objects.requireNonNullElse(cause.getMessage(), cause.getClass().getSimpleName());
    }
}
