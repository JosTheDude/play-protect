package hosting.play.agent.command;

/**
 * Runs a command node with the argument the sender typed after it
 * @author JosTheDude
 */
@FunctionalInterface
public interface ArgumentHandler {

    /**
     * @param value the rest of the command after the node's literal
     * @param reply sends output to the sender, now or later
     */
    void handle(String value, CommandReply reply);
}
