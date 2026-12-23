package hosting.play.agent.modded.client.tunnel;

import hosting.play.agent.command.brigadier.CommandSources;
import hosting.play.agent.command.message.Message;
import hosting.play.agent.command.message.MessageColor;
import hosting.play.agent.modded.server.VanillaCommandSources;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Sends command output on singleplayer worlds, only letting the host of the world manage its tunnel
 * @author santio
 */
public final class IntegratedCommandSources implements CommandSources<CommandSourceStack> {
    private final VanillaCommandSources vanilla = new VanillaCommandSources();

    @Override
    public void send(CommandSourceStack source, Message message) {
        this.vanilla.send(source, message);
    }

    @Override
    public boolean hasPermission(CommandSourceStack source, String permission) {
        final @Nullable ServerPlayer player = source.getPlayer();
        if (player == null) return false;

        return source.getServer().isSingleplayerOwner(player.nameAndId());
    }

    @Override
    public Message denied() {
        return Message.of("Only the host of this world can manage its tunnel", MessageColor.ERROR);
    }
}
