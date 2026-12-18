package io.github.git13166956007.aster.agent;

import io.github.git13166956007.aster.sdk.AsterClient;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public final class RemoteAsterSubAgentProvider implements SubAgentProvider {
    private final String providerId;
    private final String displayName;
    private final String baseUrl;
    private volatile AsterClient client;

    public RemoteAsterSubAgentProvider(String providerId, String displayName, String baseUrl) {
        this.providerId = providerId;
        this.displayName = displayName;
        this.baseUrl = baseUrl;
        this.client = AsterClient.create(baseUrl);
    }

    public RemoteAsterSubAgentProvider(String providerId, String displayName, String baseUrl, String apiKey) {
        this.providerId = providerId;
        this.displayName = displayName;
        this.baseUrl = baseUrl;
        this.client = AsterClient.create(baseUrl, apiKey);
    }

    @Override public String id() { return providerId; }
    @Override public String displayName() { return displayName; }
    @Override public List<String> capabilities() { return List.of("execution", "cancellation"); }

    @Override
    public CompletableFuture<AgentRunResult> execute(String prompt, String apiKey,
                                                      AgentExecutionOptions options,
                                                      AgentRunContext context) throws Exception {
        return CompletableFuture.supplyAsync(() -> {
            try {
                var result = client.chat(new io.github.git13166956007.aster.sdk.ChatRequest(
                        prompt, apiKey, null,
                        options.modelId(), null,
                        options.mode() != null ? options.mode().name().toLowerCase() : null,
                        "REQUEST_APPROVAL"));
                return new AgentRunResult(result.answer(), List.of(), 1, result.runId(), null, List.of());
            } catch (Exception e) {
                throw new RuntimeException("remote sub-agent execution failed: " + e.getMessage(), e);
            }
        });
    }

    @Override
    public boolean cancel(String runId) {
        try {
            client.cancelRun(runId);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public boolean isAvailable() {
        try {
            client.health();
            return true;
        } catch (Exception e) {
            return false;
        }
    };
}
