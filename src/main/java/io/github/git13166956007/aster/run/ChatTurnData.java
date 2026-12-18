package io.github.git13166956007.aster.run;

import java.time.Instant;

public record ChatTurnData(
        String id,
        String tenantId,
        String conversationId,
        String requestId,
        String requestHash,
        String status,
        String rootRunId,
        Instant createdAt,
        Instant updatedAt) {
    ChatTurnData withRootRunId(String runId, String nextStatus) {
        return new ChatTurnData(id, tenantId, conversationId, requestId, requestHash,
                nextStatus, runId, createdAt, Instant.now());
    }
}
