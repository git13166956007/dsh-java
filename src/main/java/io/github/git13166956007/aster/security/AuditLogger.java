package io.github.git13166956007.aster.security;

import java.util.List;

/** Contract for recording and querying security-relevant actions. */
public interface AuditLogger {
    void log(Principal principal, String action, String resourceType, String resourceId,
             String outcome, String detail);

    void logAllowed(Principal principal, String action, String resourceType, String resourceId, String detail);

    void logDenied(Principal principal, String action, String resourceType, String resourceId, String detail);

    List<AuditEvent> recentForTenant(String tenantId);
}
