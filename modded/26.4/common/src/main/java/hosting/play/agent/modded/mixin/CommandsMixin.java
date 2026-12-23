package hosting.play.agent.modded.mixin;

import com.mojang.brigadier.CommandDispatcher;
import hosting.play.agent.command.brigadier.BrigadierCommands;
import hosting.play.agent.modded.client.tunnel.IntegratedCommandSources;
import hosting.play.agent.modded.client.tunnel.LanTunnel;
import hosting.play.agent.modded.server.DedicatedTunnel;
import hosting.play.agent.modded.server.VanillaCommandSources;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Registers the /tunnel command on dedicated servers, and its link command on singleplayer worlds
 * @author santio
 */
@Mixin(Commands.class)
public abstract class CommandsMixin {

    @Inject(method = "registerVanillaCommands", at = @At("TAIL"))
    private static void playhosting$registerTunnel(
        CommandDispatcher<CommandSourceStack> dispatcher,
        Commands.CommandSelection selection,
        CommandBuildContext context,
        CallbackInfo ci
    ) {
        if (selection == Commands.CommandSelection.DEDICATED) {
            dispatcher.register(BrigadierCommands.create(DedicatedTunnel.instance().command(), new VanillaCommandSources()));
        }

        if (selection == Commands.CommandSelection.INTEGRATED) {
            dispatcher.register(BrigadierCommands.create(LanTunnel.instance().command(), new IntegratedCommandSources()));
        }
    }
}
