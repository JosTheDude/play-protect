package hosting.play.agent.command.brigadier;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import hosting.play.agent.command.CommandNode;
import hosting.play.agent.command.CommandHandler;
import lombok.experimental.UtilityClass;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Converts command trees into Brigadier literals
 * @author polar
 */
@UtilityClass
public class BrigadierCommands {

    public static <S> LiteralArgumentBuilder<S> create(CommandNode node, CommandSources<S> sources) {
        final LiteralArgumentBuilder<S> literal = LiteralArgumentBuilder.literal(node.name());

        final @Nullable String permission = node.permission();
        if (permission != null) literal.requires(sources.requirement(permission));

        final @Nullable CommandHandler handler = node.handler();
        if (handler != null) literal.executes(context -> {
            final S source = context.getSource();
            handler.handle(output -> sources.send(source, output.render()));
            return Command.SINGLE_SUCCESS;
        });

        final CommandNode.@Nullable Argument argument = node.argument();
        if (argument != null) literal.then(argument(argument, sources));

        for (final CommandNode child : node.children()) literal.then(create(child, sources));

        return literal;
    }

    private static <S> RequiredArgumentBuilder<S, String> argument(CommandNode.Argument argument, CommandSources<S> sources) {
        return RequiredArgumentBuilder.<S, String>argument(argument.name(), StringArgumentType.greedyString())
            .executes(context -> {
                final S source = context.getSource();
                final String value = StringArgumentType.getString(context, argument.name());
                argument.handler().handle(value, output -> sources.send(source, output.render()));
                return Command.SINGLE_SUCCESS;
            });
    }
}
