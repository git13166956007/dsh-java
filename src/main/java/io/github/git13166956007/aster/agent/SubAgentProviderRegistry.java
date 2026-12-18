package io.github.git13166956007.aster.agent;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public final class SubAgentProviderRegistry {
    private final Map<String, SubAgentProvider> providers = new ConcurrentHashMap<>();
    private final SubAgentRunner defaultRunner;

    public SubAgentProviderRegistry(SubAgentRunner defaultRunner) {
        this.defaultRunner = defaultRunner;
        register(new InProcessSubAgentProvider(defaultRunner));
    }

    public void register(SubAgentProvider provider) {
        providers.put(provider.id(), provider);
    }

    public void unregister(String id) {
        providers.remove(id);
    }

    public Optional<SubAgentProvider> find(String id) {
        return Optional.ofNullable(providers.get(id));
    }

    public SubAgentProvider resolve(String profileId) {
        return providers.values().stream()
                .filter(p -> p.isAvailable() && p.capabilities().contains("execution"))
                .findFirst()
                .orElseGet(() -> providers.get("in-process"));
    }

    public CompletableFuture<AgentRunResult> dispatch(String prompt, String apiKey,
                                                       String profileId,
                                                       AgentExecutionOptions options,
                                                       AgentRunContext context) throws Exception {
        SubAgentProvider provider = resolve(profileId);
        return provider.execute(prompt, apiKey, options, context);
    }

    public List<SubAgentProvider> list() { return List.copyOf(providers.values()); }
    public List<SubAgentProvider> available() {
        return providers.values().stream().filter(SubAgentProvider::isAvailable).toList();
    }

    public boolean cancel(String runId) {
        for (SubAgentProvider p : providers.values()) {
            if (p.cancel(runId)) return true;
        }
        return defaultRunner.cancel(runId);
    }
}
