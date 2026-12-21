package hosting.play.agent.bungeecord.command;

import hosting.play.agent.command.CommandNode;
import hosting.play.agent.command.CommandHandler;
import hosting.play.agent.command.CommandReply;
import hosting.play.agent.command.message.Message;
import hosting.play.agent.command.message.MessageColor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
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
        final Resolved resolved = this.resolve(sender, args, args.length);
        final CommandNode node = resolved.node();
        final CommandReply reply = output -> sender.sendMessage(BungeeMessages.render(output.render()));

        final CommandNode.@Nullable Argument argument = node.argument();
        if (resolved.depth() < args.length && argument != null) {
            argument.handler().handle(String.join(" ", Arrays.copyOfRange(args, resolved.depth(), args.length)), reply);
            return;
        }

        final boolean complete = resolved.depth() == args.length;
        final @Nullable CommandHandler handler = complete ? node.handler() : null;
        if (handler == null) {
            final Resolved shown = complete ? resolved : new Resolved(this.root, 0, this.root.name());
            sender.sendMessage(BungeeMessages.render(this.usage(sender, shown)));
            return;
        }

        handler.handle(reply);
    }

    @Override
    public Iterable<String> onTabComplete(CommandSender sender, String[] args) {
        if (args.length == 0) return List.of();

        final Resolved resolved = this.resolve(sender, args, args.length - 1);
        if (resolved.depth() < args.length - 1) return List.of();

        final String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return this.children(sender, resolved.node()).stream()
            .map(CommandNode::name)
            .filter(name -> name.startsWith(typed))
            .toList();
    }

    /**
     * Follows the literals the sender typed for as long as they match a node the sender may run
     * @param depth how many of the typed arguments to follow at most
     */
    private Resolved resolve(CommandSender sender, String[] args, int depth) {
        CommandNode node = this.root;
        String path = this.root.name();

        for (int index = 0; index < depth; index++) {
            final @Nullable CommandNode child = node.child(args[index]);
            if (child == null || !permitted(sender, child)) return new Resolved(node, index, path);

            node = child;
            path += " " + child.name();
        }

        return new Resolved(node, depth, path);
    }

    private Message usage(CommandSender sender, Resolved resolved) {
        final List<String> children = this.children(sender, resolved.node()).stream().map(CommandNode::name).toList();
        final CommandNode.@Nullable Argument argument = resolved.node().argument();

        final List<String> options = new ArrayList<>();
        if (!children.isEmpty()) options.add("[" + String.join("|", children) + "]");
        if (argument != null) options.add("<" + argument.name() + ">");

        return Message.builder()
            .text("Usage: ", MessageColor.MUTED)
            .text("/" + resolved.path() + " " + String.join(" ", options), MessageColor.TEXT)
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
     * How far the typed arguments matched the command tree
     * @param node the deepest node matched
     * @param depth how many typed arguments matched a literal
     * @param path the root and the literals matched, separated by spaces
     */
    private record Resolved(CommandNode node, int depth, String path) {}
}
