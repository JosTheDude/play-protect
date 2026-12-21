package hosting.play.agent.command;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * A literal in a command tree, optionally followed by an argument taking the rest of the command
 * @author polar
 */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class CommandNode {
    private final String name;
    private final @Nullable String permission;
    private final @Nullable CommandHandler handler;
    private final @Nullable Argument argument;
    private final List<CommandNode> children;

    /**
     * @param name the literal the sender types
     * @return a builder for the node
     */
    public static Builder literal(String name) {
        return new Builder(name);
    }

    /**
     * @param name the literal the sender typed, ignoring case
     * @return the child with that literal, or null if there is none
     */
    public @Nullable CommandNode child(String name) {
        for (final CommandNode child : this.children) {
            if (child.name.equalsIgnoreCase(name)) return child;
        }

        return null;
    }

    /**
     * The text a sender types after a node's literal
     * @param name the name of the argument, shown in usage
     * @param handler runs the node with the typed text
     */
    public record Argument(String name, ArgumentHandler handler) {}

    /**
     * Builds a {@link CommandNode}
     * @author polar
     */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Builder {
        private final String name;
        private final List<CommandNode> children = new ArrayList<>();

        private @Nullable String permission;
        private @Nullable CommandHandler handler;
        private @Nullable Argument argument;

        /**
         * @param permission the permission required to run the node and its children
         */
        public Builder permission(String permission) {
            this.permission = permission;
            return this;
        }

        /**
         * @param handler runs the node, replying to the sender
         */
        public Builder executes(CommandHandler handler) {
            this.handler = handler;
            return this;
        }

        /**
         * @param output runs the node, returning what to tell the sender
         */
        public Builder replies(Supplier<? extends CommandOutput> output) {
            return this.executes(reply -> reply.send(output.get()));
        }

        /**
         * @param name the name of the argument, shown in usage
         * @param handler runs the node with the rest of the command, which may contain spaces
         */
        public Builder argument(String name, ArgumentHandler handler) {
            this.argument = new Argument(name, handler);
            return this;
        }

        public Builder then(Builder child) {
            this.children.add(child.build());
            return this;
        }

        public CommandNode build() {
            return new CommandNode(this.name, this.permission, this.handler, this.argument, List.copyOf(this.children));
        }
    }
}
