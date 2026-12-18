package io.github.git13166956007.aster.agent;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class InProcessSubAgentProvider implements SubAgentProvider {
    private final SubAgentRunner runner;

    public InProcessSubAgentProvider(SubAgentRunner runner) {
        this.runner = runner;
    }

    @Override public String id() { return "in-process"; }
    @Override public String displayName() { return "In-Process"; }
    @Override public List<String> capabilities() { return List.of("execution", "streaming", "cancellation"); }

    @Override
    public CompletableFuture<AgentRunResult> execute(String prompt, String apiKey,
                                                      AgentExecutionOptions options,
                                                      AgentRunContext context) throws Exception {
        AgentRunResult result = runner.runForExecution(prompt, apiKey,
                context.agentId() != null ? context.agentId() : "default",
                context.parentRunId(), context.planId(), context.stepId());
        return CompletableFuture.completedFuture(result);
    }

    @Override
    public boolean cancel(String runId) { return runner.cancel(runId); }
}
