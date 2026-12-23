package hosting.play.agent.command;

/**
 * Runs a command node
 * @author polar
 */
@FunctionalInterface
public interface CommandHandler {

    /**
     * @param reply sends output to the sender, now or later
     * @param arguments the values the sender typed for the command's arguments
     */
    void handle(CommandReply reply, CommandArguments arguments);
}
