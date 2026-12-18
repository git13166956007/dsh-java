package io.github.git13166956007.aster.agent;

import io.github.git13166956007.aster.sdk.AsterClient;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * SubAgentProvider backed by an ACP (Agent Communication Protocol) endpoint.
 * Delegates execution to any ACP-compatible Agent runtime.
 */
public final class AcpSubAgentProvider implements SubAgentProvider {
    private final String providerId;
    private final String displayName;
    private final String acpEndpoint;
    private volatile AsterClient client;

    public AcpSubAgentProvider(String providerId, String displayName, String acpEndpoint) {
        this(providerId, displayName, acpEndpoint, null);
    }

    public AcpSubAgentProvider(String providerId, String displayName, String acpEndpoint, String apiKey) {
        this.providerId = providerId;
        this.displayName = displayName;
        this.acpEndpoint = acpEndpoint;
        this.client = apiKey != null ? AsterClient.create(acpEndpoint, apiKey) : AsterClient.create(acpEndpoint);
    }

    @Override public String id() { return providerId; }
    @Override public String displayName() { return displayName; }
    @Override public List<String> capabilities() { return List.of("execution", "streaming", "cancellation"); }

    @Override
    public CompletableFuture<AgentRunResult> execute(String prompt, String apiKey,
                                                      AgentExecutionOptions options,
                                                      AgentRunContext context) throws Exception {
        return CompletableFuture.supplyAsync(() -> {
            try {
                var result = client.chat(new io.github.git13166956007.aster.sdk.ChatRequest(
                        prompt, apiKey, null,
                        options.modelId(), null,
                        options.mode() != null ? options.mode().name().toLowerCase() : "execution",
                        "FULL_ACCESS"));
                return new AgentRunResult(result.answer(), List.of(), 1, result.runId(), null, List.of());
            } catch (Exception e) {
                throw new RuntimeException("ACP sub-agent execution failed: " + e.getMessage(), e);
            }
        });
    }

    @Override
    public boolean cancel(String runId) {
        try { client.cancelRun(runId); return true; } catch (Exception e) { return false; }
    }

    @Override
    public boolean isAvailable() {
        try { client.health(); return true; } catch (Exception e) { return false; }
    }
}
