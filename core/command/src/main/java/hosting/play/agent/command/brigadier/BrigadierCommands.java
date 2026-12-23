package hosting.play.agent.command.brigadier;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import hosting.play.agent.command.CommandArguments;
import hosting.play.agent.command.CommandHandler;
import hosting.play.agent.command.CommandNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.experimental.UtilityClass;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Converts command trees into Brigadier literals
 * @author polar
 */
@UtilityClass
public class BrigadierCommands {
    private static final int DENIED = 0;

    public static <S> LiteralArgumentBuilder<S> create(CommandNode node, CommandSources<S> sources) {
        return configure(LiteralArgumentBuilder.literal(node.name()), node, sources, Path.ROOT);
    }

    private static <S> ArgumentBuilder<S, ?> child(CommandNode node, CommandSources<S> sources, Path path) {
        if (!node.argument()) return configure(LiteralArgumentBuilder.literal(node.name()), node, sources, path);

        final RequiredArgumentBuilder<S, String> argument = RequiredArgumentBuilder.argument(node.name(), StringArgumentType.greedyString());
        return configure(argument, node, sources, path.withArgument(node.name()));
    }

    private static <S, T extends ArgumentBuilder<S, T>> T configure(T builder, CommandNode node, CommandSources<S> sources, Path parent) {
        final @Nullable String permission = node.permission();
        final Path path = permission == null ? parent : parent.withPermission(permission);

        if (permission != null) builder.requires(sources.requirement(permission));

        final @Nullable CommandHandler handler = node.handler();
        if (handler != null) builder.executes(context -> execute(context, handler, sources, path));

        for (final CommandNode child : node.children()) builder.then(child(child, sources, path));

        return builder;
    }

    private static <S> int execute(CommandContext<S> context, CommandHandler handler, CommandSources<S> sources, Path path) {
        final S source = context.getSource();

        for (final String permission : path.permissions()) {
            if (sources.hasPermission(source, permission)) continue;

            sources.send(source, sources.denied());
            return DENIED;
        }

        handler.handle(output -> sources.send(source, output.render()), arguments(context, path.arguments()));
        return Command.SINGLE_SUCCESS;
    }

    private static <S> CommandArguments arguments(CommandContext<S> context, List<String> names) {
        final Map<String, String> values = new HashMap<>();
        for (final String name : names) values.put(name, context.getArgument(name, String.class));

        return new CommandArguments(values);
    }

    /**
     * @param arguments the names of the arguments on the way
     * @param permissions the permissions required on the way, checked again when the command runs
     * @author santio
     */
    private record Path(List<String> arguments, List<String> permissions) {
        private static final Path ROOT = new Path(List.of(), List.of());

        private Path withArgument(String name) {
            return new Path(append(this.arguments, name), this.permissions);
        }

        private Path withPermission(String permission) {
            return new Path(this.arguments, append(this.permissions, permission));
        }

        private static List<String> append(List<String> values, String value) {
            final List<String> appended = new ArrayList<>(values);
            appended.add(value);

            return List.copyOf(appended);
        }
    }
}
