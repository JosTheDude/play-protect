package hosting.play.agent.paper;

import hosting.play.agent.command.brigadier.AdventureSources;
import hosting.play.agent.command.brigadier.BrigadierCommands;
import hosting.play.agent.command.message.AdventureMessages;
import hosting.play.agent.command.tunnel.TunnelCommand;
import hosting.play.agent.paper.network.PaperServerChannel;
import hosting.play.agent.paper.voice.PaperVoicechatPlugin;
import hosting.play.agent.platform.FileStorage;
import hosting.play.agent.platform.PlayerLimit;
import hosting.play.agent.tunnel.TunnelRuntime;
import io.netty.channel.ChannelFuture;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.nio.file.Path;
import org.bukkit.plugin.java.JavaPlugin;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Runs the play.hosting tunnel agent on a Paper server
 * @author santio
 */
public final class PlayHostingAgent extends JavaPlugin {
    private @Nullable TunnelRuntime runtime;
    private @Nullable ChannelFuture listed;

    @Override
    public void onEnable() {
        final PlayerLimit limit = new PlayerLimit();
        final FileStorage storage = new FileStorage(Path.of("").toAbsolutePath(), this.getSLF4JLogger());

        final TunnelRuntime runtime = new TunnelRuntime(new PaperPlatform(this, limit, storage));
        this.runtime = runtime;

        this.getServer().getPluginManager().registerEvents(new PlayerLimitListener(limit), this);
        this.hookVoiceChat();

        this.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, commands -> {
            commands.registrar().register(
                BrigadierCommands.create(
                    TunnelCommand.create(runtime.agent()),
                    AdventureSources.<CommandSourceStack>of(
                        CommandSourceStack::getSender,
                        (source, permission) -> source.getSender().hasPermission(permission)
                    )
                ).build(),
                "Shows the status of the play.hosting tunnel"
            );
        });

        this.getServer().getGlobalRegionScheduler().run(this, task -> this.start(runtime));
    }

    @Override
    public void onDisable() {
        if (this.listed != null) this.unlist(this.listed);
        this.listed = null;

        if (this.runtime != null) this.runtime.close();
        this.runtime = null;
    }

    private void hookVoiceChat() {
        if (!this.getServer().getPluginManager().isPluginEnabled("voicechat")) return;

        if (!PaperVoicechatPlugin.register()) {
            this.getSLF4JLogger().warn("Simple Voice Chat is installed but its API is unavailable, voice chat will not work through play.hosting");
        }
    }

    private void start(TunnelRuntime runtime) {
        try {
            this.listed = PaperServerChannel.register(runtime.start(PaperServerChannel.find()));
            TunnelCommand.announceSetup(runtime.agent(), output ->
                this.getServer().getConsoleSender().sendMessage(AdventureMessages.render(output.render()))
            );
        } catch (ReflectiveOperationException | RuntimeException error) {
            this.getSLF4JLogger().error("Failed to hook into the server network, the tunnel is disabled", error);
        }
    }

    private void unlist(ChannelFuture listed) {
        try {
            PaperServerChannel.unregister(listed);
        } catch (ReflectiveOperationException | RuntimeException error) {
            this.getSLF4JLogger().warn("Failed to unhook from the server network", error);
        }
    }
}
