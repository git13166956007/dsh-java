package io.github.git13166956007.aster.agent;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public interface SubAgentProvider {
    String id();
    String displayName();
    List<String> capabilities();

    CompletableFuture<AgentRunResult> execute(String prompt, String apiKey,
                                               AgentExecutionOptions options,
                                               AgentRunContext context) throws Exception;

    default CompletableFuture<AgentRunResult> executeStreaming(
            String prompt, String apiKey,
            AgentExecutionOptions options,
            AgentRunContext context,
            AgentStreamListener listener) throws Exception {
        return execute(prompt, apiKey, options, context);
    }

    default boolean cancel(String runId) { return false; }
    default boolean isAvailable() { return true; }
}
