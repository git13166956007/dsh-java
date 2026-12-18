package io.github.git13166956007.aster.run;

import java.time.Instant;
import java.util.List;

public record RunSnapshot(
        String runId,
        String conversationId,
        String status,
        long version,
        String text,
        String reasoning,
        List<Step> steps,
        Instant updatedAt) {

    public record Step(String type, String name, String content, String toolCallId, Instant createdAt) {
        public Step {
            if (type == null || type.isBlank()) throw new IllegalArgumentException("step type is required");
        }
    }
}
