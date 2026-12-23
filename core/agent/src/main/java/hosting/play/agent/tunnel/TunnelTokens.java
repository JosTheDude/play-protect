package hosting.play.agent.tunnel;

import hosting.play.agent.platform.AgentStorage;
import hosting.play.agent.protect.ProtectClient;
import hosting.play.agent.protect.ProtectException;
import hosting.play.agent.protect.TunnelInfo;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import lombok.experimental.UtilityClass;

/**
 * Checks tokens of existing tunnels, such as ones created on the play.hosting website
 * @author santio
 */
@UtilityClass
public class TunnelTokens {
    private static final String INVALID_TOKEN = "That token does not belong to a play.hosting tunnel";

    /**
     * @param protect the client to check the token with
     * @param token the tunnel token
     * @return a future completing with the tunnel the token belongs to
     */
    public static CompletableFuture<TunnelInfo> verify(ProtectClient protect, String token) {
        if (token.isBlank()) return CompletableFuture.failedFuture(new IllegalArgumentException(INVALID_TOKEN));

        return protect.tunnel(token).exceptionallyCompose(error -> CompletableFuture.failedFuture(describe(error)));
    }

    public static CompletableFuture<TunnelInfo> store(AgentStorage storage, String software, String token) {
        final ProtectClient protect = new ProtectClient(storage.apiUrl(), software);

        return verify(protect, token)
            .thenApply(tunnel -> {
                storage.saveToken(token);
                return tunnel;
            })
            .whenCompleteAsync((tunnel, error) -> protect.close());
    }

    private static Throwable describe(Throwable error) {
        final boolean invalid = Objects.equals(ProtectException.statusOf(error), ProtectException.UNAUTHORIZED);
        if (!invalid) return error;

        return new IllegalArgumentException(INVALID_TOKEN, ProtectException.unwrap(error));
    }
}
