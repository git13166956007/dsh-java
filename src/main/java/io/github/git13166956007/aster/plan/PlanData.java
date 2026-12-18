package io.github.git13166956007.aster.plan;

import java.time.Instant;

record PlanData(
        String id,
        String tenantId,
        String title,
        String goal,
        String agentId,
        String modelId,
        boolean approvalRequired,
        int maxConcurrency,
        PlanStatus status,
        Instant createdAt,
        Instant updatedAt) {
}
