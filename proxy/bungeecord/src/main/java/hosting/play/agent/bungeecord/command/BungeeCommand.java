package hosting.play.agent.bungeecord.command;

import hosting.play.agent.command.CommandArguments;
import hosting.play.agent.command.CommandHandler;
import hosting.play.agent.command.CommandNode;
import hosting.play.agent.command.message.Message;
import hosting.play.agent.command.message.MessageColor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.plugin.Command;
import net.md_5.bungee.api.plugin.TabExecutor;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Runs a command tree on BungeeCord
 * @author polar
 */
public final class BungeeCommand extends Command implements TabExecutor {
    private final CommandNode root;

    public BungeeCommand(CommandNode root) {
        super(root.name(), root.permission());
        this.root = root;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        final @Nullable Resolved resolved = this.resolve(sender, args, args.length);
        if (resolved == null) {
            sender.sendMessage(BungeeMessages.render(this.usage(sender, new Resolved(this.root, List.of(), CommandArguments.EMPTY))));
            return;
        }

        final @Nullable CommandHandler handler = resolved.node().handler();
        if (handler == null) {
            sender.sendMessage(BungeeMessages.render(this.usage(sender, resolved)));
            return;
        }

        handler.handle(output -> sender.sendMessage(BungeeMessages.render(output.render())), resolved.arguments());
    }

    @Override
    public Iterable<String> onTabComplete(CommandSender sender, String[] args) {
        if (args.length == 0) return List.of();

        final @Nullable Resolved resolved = this.resolve(sender, args, args.length - 1);
        if (resolved == null || resolved.node().argument()) return List.of();

        final String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return this.children(sender, resolved.node()).stream()
            .filter(child -> !child.argument())
            .map(CommandNode::name)
            .filter(name -> name.startsWith(typed))
            .toList();
    }

    private @Nullable Resolved resolve(CommandSender sender, String[] args, int depth) {
        final List<String> path = new ArrayList<>();
        final Map<String, String> arguments = new HashMap<>();
        CommandNode node = this.root;

        for (int index = 0; index < depth; index++) {
            final @Nullable CommandNode child = node.child(args[index]);
            if (child == null || !permitted(sender, child)) return null;

            node = child;
            path.add(child.usage());

            if (child.argument()) {
                arguments.put(child.name(), String.join(" ", Arrays.copyOfRange(args, index, depth)));
                break;
            }
        }

        return new Resolved(node, List.copyOf(path), new CommandArguments(arguments));
    }

    private Message usage(CommandSender sender, Resolved resolved) {
        final String children = this.children(sender, resolved.node()).stream()
            .map(CommandNode::usage)
            .collect(Collectors.joining("|"));

        final String command = String.join(" ", resolved.path());
        final String prefix = command.isEmpty() ? "/" + this.root.name() : "/" + this.root.name() + " " + command;

        return Message.builder()
            .text("Usage: ", MessageColor.MUTED)
            .text(prefix + " [" + children + "]", MessageColor.TEXT)
            .build();
    }

    private List<CommandNode> children(CommandSender sender, CommandNode node) {
        return node.children().stream().filter(child -> permitted(sender, child)).toList();
    }

    private static boolean permitted(CommandSender sender, CommandNode node) {
        final @Nullable String permission = node.permission();
        return permission == null || sender.hasPermission(permission);
    }

    /**
     * The node a sender's input leads to
     * @param node the deepest node the input matched
     * @param path how each matched node is shown in usage messages, excluding the root
     * @param arguments the values typed for the matched arguments
     * @author santio
     */
    private record Resolved(CommandNode node, List<String> path, CommandArguments arguments) {}
}
