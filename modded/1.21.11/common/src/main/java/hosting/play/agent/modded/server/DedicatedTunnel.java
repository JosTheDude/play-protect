package hosting.play.agent.modded.server;

import hosting.play.agent.command.CommandNode;
import hosting.play.agent.command.tunnel.TunnelCommand;
import hosting.play.agent.modded.tunnel.ModdedPlatform;
import hosting.play.agent.modded.tunnel.ModdedStorage;
import hosting.play.agent.tunnel.TunnelRuntime;
import lombok.Getter;
import lombok.experimental.Accessors;
import net.minecraft.server.dedicated.DedicatedServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs the play.hosting tunnel agent on a dedicated server
 * @author santio
 */
@Accessors(fluent = true)
public final class DedicatedTunnel {
    private static final Logger LOGGER = LoggerFactory.getLogger("play.hosting");

    @Getter private static final DedicatedTunnel instance = new DedicatedTunnel();

    private final DedicatedLocalServer local = new DedicatedLocalServer();
    private final TunnelRuntime runtime;
    private boolean started;

    private DedicatedTunnel() {
        final ModdedStorage storage = new ModdedStorage(this.local.directory(), LOGGER);
        this.runtime = new TunnelRuntime(new ModdedPlatform(this.local, LOGGER, storage));
    }

    /**
     * @return the /tunnel command managing this server's tunnel
     */
    public CommandNode command() {
        return TunnelCommand.create(this.runtime.agent());
    }

    /**
     * Hooks into the server's network and starts the agent
     * @param server the server players are tunneled to
     */
    public synchronized void start(DedicatedServer server) {
        if (this.started) return;

        this.started = true;
        this.local.attach(server);

        try {
            this.runtime.start(this.local.channel());
            TunnelCommand.announceSetup(this.runtime.agent(), output ->
                new VanillaCommandSources().send(server.createCommandSourceStack(), output.render())
            );
        } catch (ReflectiveOperationException | RuntimeException error) {
            LOGGER.error("Failed to hook into the server network, the tunnel is disabled", error);
        }
    }

    /**
     * Disconnects the agent and unhooks from the server's network
     */
    public synchronized void stop() {
        this.runtime.close();
    }
}
