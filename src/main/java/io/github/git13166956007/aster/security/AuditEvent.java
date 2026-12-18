package io.github.git13166956007.aster.security;

import java.time.OffsetDateTime;

/** Immutable audit record for security-relevant actions. */
public record AuditEvent(
        String id,
        OffsetDateTime timestamp,
        String tenantId,
        String userId,
        String action,
        String resourceType,
        String resourceId,
        String outcome,
        String detail) {
    public AuditEvent {
        if (action == null || action.isBlank()) throw new IllegalArgumentException("action must not be blank");
        if (tenantId == null || tenantId.isBlank()) tenantId = "default";
    }
}
