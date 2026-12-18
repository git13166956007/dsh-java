package io.github.git13166956007.aster.observability;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lightweight in-process metrics for runs, models, and tool calls.
 * Suitable for exposing via /health or a dedicated /metrics endpoint.
 */
public final class RunMetrics {
    private final AtomicLong totalRuns = new AtomicLong();
    private final AtomicLong completedRuns = new AtomicLong();
    private final AtomicLong failedRuns = new AtomicLong();
    private final AtomicLong cancelledRuns = new AtomicLong();
    private final AtomicLong totalToolCalls = new AtomicLong();
    private final AtomicLong totalModelCalls = new AtomicLong();
    private final AtomicLong totalPromptTokens = new AtomicLong();
    private final AtomicLong totalCompletionTokens = new AtomicLong();
    private final Map<String, AtomicLong> modelCalls = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> toolCalls = new ConcurrentHashMap<>();

    public void recordRunStarted() { totalRuns.incrementAndGet(); }
    public void recordRunCompleted() { completedRuns.incrementAndGet(); }
    public void recordRunFailed() { failedRuns.incrementAndGet(); }
    public void recordRunCancelled() { cancelledRuns.incrementAndGet(); }

    public void recordModelCall(String modelId, long promptTokens, long completionTokens) {
        totalModelCalls.incrementAndGet();
        totalPromptTokens.addAndGet(promptTokens);
        totalCompletionTokens.addAndGet(completionTokens);
        modelCalls.computeIfAbsent(modelId, k -> new AtomicLong()).incrementAndGet();
    }

    public void recordToolCall(String toolName) {
        totalToolCalls.incrementAndGet();
        toolCalls.computeIfAbsent(toolName, k -> new AtomicLong()).incrementAndGet();
    }

    public long activeRuns() {
        long total = totalRuns.get();
        long done = completedRuns.get() + failedRuns.get() + cancelledRuns.get();
        return Math.max(0, total - done);
    }

    public Map<String, Object> snapshot() {
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("totalRuns", totalRuns.get());
        result.put("activeRuns", activeRuns());
        result.put("completedRuns", completedRuns.get());
        result.put("failedRuns", failedRuns.get());
        result.put("cancelledRuns", cancelledRuns.get());
        result.put("totalModelCalls", totalModelCalls.get());
        result.put("totalToolCalls", totalToolCalls.get());
        result.put("totalPromptTokens", totalPromptTokens.get());
        result.put("totalCompletionTokens", totalCompletionTokens.get());

        Map<String, Object> byModel = new java.util.LinkedHashMap<>();
        modelCalls.forEach((k, v) -> byModel.put(k, v.get()));
        result.put("modelCallsByModel", byModel);

        Map<String, Object> byTool = new java.util.LinkedHashMap<>();
        toolCalls.forEach((k, v) -> byTool.put(k, v.get()));
        result.put("toolCallsByTool", byTool);

        return result;
    }
}
