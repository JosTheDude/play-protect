package hosting.play.agent.modded.client.tunnel;

import hosting.play.agent.command.brigadier.CommandSources;
import hosting.play.agent.command.message.Message;
import hosting.play.agent.command.message.MessageColor;
import hosting.play.agent.modded.server.VanillaCommandSources;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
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

    /**
     * Vanilla only accepts its own permission checks as command requirements, and none of them can tell the host
     * apart, so the host is only checked once the command runs
     */
    @Override
    public Predicate<CommandSourceStack> requirement(String permission) {
        return Commands.hasPermission(PermissionCheck.AlwaysPass.INSTANCE);
    }

    @Override
    public Message denied() {
        return Message.of("Only the host of this world can manage its tunnel", MessageColor.ERROR);
    }
}
