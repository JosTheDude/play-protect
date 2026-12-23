package hosting.play.agent.command;

import java.util.Map;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * The values the sender typed for the arguments of a command
 * @param values the typed values
 * @author santio
 */
public record CommandArguments(Map<String, String> values) {
    public static final CommandArguments EMPTY = new CommandArguments(Map.of());

    public CommandArguments {
        values = Map.copyOf(values);
    }

    /**
     * @param name the name of the argument
     * @return the value the sender typed
     * @throws IllegalArgumentException if the command has no such argument
     */
    public String get(String name) {
        final @Nullable String value = this.values.get(name);
        if (value == null) throw new IllegalArgumentException("Missing argument " + name);

        return value;
    }
}
