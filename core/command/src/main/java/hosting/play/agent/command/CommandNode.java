package hosting.play.agent.command;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * A literal or argument in a command tree
 * @author polar
 */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class CommandNode {
    private final String name;
    private final boolean argument;
    private final @Nullable String permission;
    private final @Nullable CommandHandler handler;
    private final List<CommandNode> children;

    /**
     * @param name the literal the sender types
     * @return a builder for the node
     */
    public static Builder literal(String name) {
        return new Builder(name, false);
    }

    /**
     * @param name the name the typed value
     * @return a builder for the node
     */
    public static Builder argument(String name) {
        return new Builder(name, true);
    }

    /**
     * @param input the value the sender typed
     * @return the literal child node, or null if there isn't one.
     */
    public @Nullable CommandNode child(String input) {
        @Nullable CommandNode argument = null;

        for (final CommandNode child : this.children) {
            if (child.argument) argument = child;
            else if (child.name.equalsIgnoreCase(input)) return child;
        }

        return argument;
    }

    /**
     * @return how the node is shown in usage messages
     */
    public String usage() {
        return this.argument ? "<" + this.name + ">" : this.name;
    }

    /**
     * Builds a {@link CommandNode}
     * @author polar
     */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Builder {
        private final String name;
        private final boolean argument;
        private final List<CommandNode> children = new ArrayList<>();

        private @Nullable String permission;
        private @Nullable CommandHandler handler;

        /**
         * @param permission the permission required to run the node and its children
         */
        public Builder permission(String permission) {
            this.permission = permission;
            return this;
        }

        /**
         * @param handler runs the node with the typed arguments
         */
        public Builder executes(CommandHandler handler) {
            this.handler = handler;
            return this;
        }

        /**
         * @param handler runs the node
         */
        public Builder executes(Consumer<CommandReply> handler) {
            return this.executes((reply, arguments) -> handler.accept(reply));
        }

        /**
         * @param output runs the node, returning what to tell the sender
         */
        public Builder replies(Supplier<? extends CommandOutput> output) {
            return this.executes(reply -> reply.send(output.get()));
        }

        public Builder then(Builder child) {
            this.children.add(child.build());
            return this;
        }

        public CommandNode build() {
            return new CommandNode(this.name, this.argument, this.permission, this.handler, List.copyOf(this.children));
        }
    }
}
