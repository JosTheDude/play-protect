package hosting.play.agent.command.tunnel;

import hosting.play.agent.command.CommandNode;
import hosting.play.agent.command.CommandReply;
import hosting.play.agent.protect.ProtectException;
import hosting.play.agent.tunnel.TunnelAgent;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;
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
    public static final String LINK_PERMISSION = "play.protect.link";

    private static final long SETTLE_TIMEOUT_SECONDS = 30;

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
            .then(link(token -> settled(agent.link(token), () -> TunnelOutput.status(agent))))
            .build();
    }

    public static void announceSetup(TunnelAgent agent, CommandReply console) {
        if (!agent.configured()) console.send(new TunnelOutput.Setup());
    }

    /**
     * The "/tunnel link" command
     * @param linker the function to actually set the token
     * @return a builder for the link literal
     */
    public static CommandNode.Builder link(Function<String, CompletableFuture<? extends TunnelOutput>> linker) {
        return CommandNode.literal("link")
            .permission(LINK_PERMISSION)
            .then(CommandNode.argument("token").executes((reply, arguments) -> {
                final String token = arguments.get("token").trim();
                reply.send(new TunnelOutput.Linking());

                linker.apply(token).whenComplete((output, error) -> {
                    if (error == null) reply.send(output);
                    else reply.send(new TunnelOutput.LinkFailed(reason(error)));
                });
            }));
    }

    /**
     * @param settled a future completing once the tunnel settles
     * @param status the status to report once the tunnel settled, or once it took too long to
     * @return a future completing with the status
     */
    public static CompletableFuture<TunnelOutput> settled(CompletableFuture<?> settled, Supplier<TunnelOutput> status) {
        return settled.completeOnTimeout(null, SETTLE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .thenApply(ignored -> status.get());
    }

    private static void followUp(TunnelAgent agent, CompletableFuture<?> settled, CommandReply reply) {
        settled(settled, () -> TunnelOutput.status(agent)).thenAccept(reply::send);
    }

    private static String reason(Throwable error) {
        final Throwable cause = ProtectException.unwrap(error);
        return Objects.requireNonNullElse(cause.getMessage(), cause.getClass().getSimpleName());
    }
}
