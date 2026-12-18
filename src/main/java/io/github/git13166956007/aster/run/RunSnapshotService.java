package io.github.git13166956007.aster.run;

import java.util.ArrayList;
import java.util.List;

public final class RunSnapshotService {
    private final RunManager runManager;
    private final tools.jackson.databind.ObjectMapper mapper = new tools.jackson.databind.ObjectMapper();

    public RunSnapshotService(RunManager runManager) {
        this.runManager = runManager;
    }

    public RunSnapshot snapshot(String runId) throws Exception {
        Run run = runManager.find(runId);
        if (run == null) throw new IllegalArgumentException("unknown run: " + runId);
        List<RunEvent> events = runManager.events(runId);
        long version = events.stream().mapToLong(RunEvent::id).max().orElse(0L);
        StringBuilder text = new StringBuilder();
        StringBuilder reasoning = new StringBuilder();
        List<RunSnapshot.Step> steps = new ArrayList<RunSnapshot.Step>();
        for (RunEvent event : events) {
            String payload = event.payload() == null ? "" : event.payload();
            switch (event.type()) {
                case "model_delta" -> text.append(payload);
                case "reasoning_delta" -> reasoning.append(payload);
                // Delta text remains visible until a later semantic step consumes it.
                case "model_response" -> { }
                case "tool_call", "tool_result", "tool_approval_required", "plan_step_started",
                        "plan_step_completed", "sub_agent_started", "sub_agent_completed",
                        "sub_agent_failed" -> steps.add(step(event, payload));
                default -> {
                    // lifecycle and diagnostic events are represented by status/version.
                }
            }
        }
        if (run.output() != null && !run.output().isBlank()) {
            if (run.status().terminal()) text.setLength(0);
            text.append(run.output());
        }
        return new RunSnapshot(run.id(), run.conversationId(), run.status().value(), version,
                text.toString(), reasoning.toString(), List.copyOf(steps),
                run.completedAt() != null ? run.completedAt() : run.startedAt());
    }

    private RunSnapshot.Step step(RunEvent event, String payload) {
        try {
            var value = mapper.readTree(payload);
            if (value != null && value.path("version").asInt(0) == 1 && value.has("name")) {
                String content = value.has("result") ? value.path("result").asString("")
                        : value.path("arguments").toString();
                return new RunSnapshot.Step(event.type(), value.path("name").asString(null), content,
                        value.path("toolCallId").asString(null), event.createdAt());
            }
        } catch (Exception ignored) { }
        return new RunSnapshot.Step(event.type(), null, payload, null, event.createdAt());
    }
}
