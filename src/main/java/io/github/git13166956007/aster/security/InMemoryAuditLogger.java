package io.github.git13166956007.aster.security;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

/** In-memory audit trail for non-persistent mode and testing. */
public final class InMemoryAuditLogger implements AuditLogger {
    private final ConcurrentLinkedQueue<AuditEvent> events = new ConcurrentLinkedQueue<AuditEvent>();
    private final int maxInMemory;

    public InMemoryAuditLogger(int maxInMemory) {
        this.maxInMemory = maxInMemory;
    }

    @Override
    public void log(Principal principal, String action, String resourceType, String resourceId,
                    String outcome, String detail) {
        String tenantId = principal == null ? TenantContext.get() : principal.tenantId();
        String userId = principal == null ? "system" : principal.userId();
        AuditEvent event = new AuditEvent(UUID.randomUUID().toString(), OffsetDateTime.now(),
                tenantId, userId, action, resourceType, resourceId, outcome, detail);
        events.add(event);
        while (events.size() > maxInMemory) events.poll();
    }

    @Override
    public void logAllowed(Principal principal, String action, String resourceType, String resourceId, String detail) {
        log(principal, action, resourceType, resourceId, "ALLOWED", detail);
    }

    @Override
    public void logDenied(Principal principal, String action, String resourceType, String resourceId, String detail) {
        log(principal, action, resourceType, resourceId, "DENIED", detail);
    }

    @Override
    public List<AuditEvent> recentForTenant(String tenantId) {
        List<AuditEvent> result = new ArrayList<AuditEvent>();
        for (AuditEvent event : events) {
            if (tenantId.equals(event.tenantId())) result.add(event);
        }
        return List.copyOf(result);
    }
}
