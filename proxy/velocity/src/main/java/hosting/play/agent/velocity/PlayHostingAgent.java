package hosting.play.agent.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.event.ResultedEvent;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.proxy.ListenerBoundEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyPingEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.network.ListenerType;
import com.velocitypowered.api.plugin.PluginContainer;
import com.velocitypowered.api.plugin.PluginDescription;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.util.ProxyVersion;
import hosting.play.agent.command.CommandNode;
import hosting.play.agent.command.brigadier.AdventureSources;
import hosting.play.agent.command.brigadier.BrigadierCommands;
import hosting.play.agent.command.message.AdventureMessages;
import hosting.play.agent.proxy.ProxyAgent;
import hosting.play.agent.velocity.network.VelocityServerChannel;
import java.util.Collection;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.slf4j.Logger;

/**
 * Runs the play.hosting tunnel agent on a Velocity proxy
 * @author polar
 */
public final class PlayHostingAgent {
    private final ProxyServer proxy;
    private final ProxyAgent agent;

    @Inject
    public PlayHostingAgent(ProxyServer proxy, Logger logger) {
        this.proxy = proxy;
        this.agent = new ProxyAgent(logger, output ->
            proxy.getConsoleCommandSource().sendMessage(AdventureMessages.render(output.render()))
        );
    }

    @Subscribe
    public void onInitialize(ProxyInitializeEvent event) {
        final CommandNode command = this.agent.enable(this.software(), this::online);
        final BrigadierCommand brigadier = new BrigadierCommand(BrigadierCommands.create(
            command,
            AdventureSources.<CommandSource>of(source -> source, CommandSource::hasPermission)
        ));

        final CommandManager commands = this.proxy.getCommandManager();
        commands.register(commands.metaBuilder(brigadier).plugin(this).build(), brigadier);
    }

    @Subscribe
    public void onListenerBound(ListenerBoundEvent event) {
        if (event.getListenerType() != ListenerType.MINECRAFT) return;

        this.agent.listening(() -> VelocityServerChannel.find(this.proxy, event.getAddress()));
    }

    @Subscribe
    public void onPing(ProxyPingEvent event) {
        final @Nullable Integer limit = this.agent.limit().get();
        if (limit == null) return;

        event.setPing(event.getPing().asBuilder().maximumPlayers(limit).build());
    }

    @Subscribe
    public void onLogin(LoginEvent event) {
        if (!event.getResult().isAllowed()) return;
        if (!this.agent.limit().full(this.proxy.getPlayerCount())) return;

        event.setResult(ResultedEvent.ComponentResult.denied(Component.translatable("multiplayer.disconnect.server_full")));
    }

    @Subscribe
    public void onShutdown(ProxyShutdownEvent event) {
        this.agent.disable();
    }

    private Collection<UUID> online() {
        return this.proxy.getAllPlayers().stream().map(Player::getUniqueId).toList();
    }

    private String software() {
        final ProxyVersion version = this.proxy.getVersion();
        final String agent = this.proxy.getPluginManager().fromInstance(this)
            .map(PluginContainer::getDescription)
            .flatMap(PluginDescription::getVersion)
            .orElse("unknown");

        return version.getName().toLowerCase() + "/" + version.getVersion() + " playhosting-agent/" + agent;
    }
}
