package hosting.play.agent.bungeecord;

import hosting.play.agent.bungeecord.command.BungeeCommand;
import hosting.play.agent.bungeecord.command.BungeeMessages;
import hosting.play.agent.bungeecord.network.BungeeServerChannel;
import hosting.play.agent.command.CommandNode;
import hosting.play.agent.proxy.ProxyAgent;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.api.scheduler.ScheduledTask;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.slf4j.LoggerFactory;

/**
 * Runs the play.hosting tunnel agent on a BungeeCord proxy
 * @author polar
 */
public final class PlayHostingAgent extends Plugin {
    private @Nullable ProxyAgent agent;
    private @Nullable ScheduledTask poll;

    @Override
    public void onEnable() {
        final ProxyAgent agent = new ProxyAgent(
            LoggerFactory.getLogger(this.getDescription().getName()),
            output -> this.getProxy().getConsole().sendMessage(BungeeMessages.render(output.render()))
        );
        this.agent = agent;

        final CommandNode command = agent.enable(this.software(), this::online);
        this.getProxy().getPluginManager().registerCommand(this, new BungeeCommand(command));
        this.getProxy().getPluginManager().registerListener(this, new PlayerLimitListener(this.getProxy(), agent.limit()));
        this.poll = this.getProxy().getScheduler().schedule(this, () -> this.poll(agent), 1, 1, TimeUnit.SECONDS);
    }

    @Override
    public void onDisable() {
        if (this.poll != null) this.poll.cancel();
        this.poll = null;

        if (this.agent != null) this.agent.disable();
        this.agent = null;
    }

    private void poll(ProxyAgent agent) {
        if (agent.listening(BungeeServerChannel::find) && this.poll != null) this.poll.cancel();
    }

    private Collection<UUID> online() {
        return this.getProxy().getPlayers().stream().map(ProxiedPlayer::getUniqueId).toList();
    }

    private String software() {
        final String proxy = this.getProxy().getName().toLowerCase() + "/" + this.getProxy().getVersion();
        return proxy + " playhosting-agent/" + this.getDescription().getVersion();
    }
}
