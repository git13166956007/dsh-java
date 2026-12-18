package io.github.git13166956007.aster.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

class SecurityContextTest {
    @Test
    void principalAndTenantContextAreSetTogether() {
        try {
            SecurityContext.set(new Principal("user-1", "tenant-a", Set.of("user")));
            assertEquals("user-1", SecurityContext.get().userId());
            assertEquals("tenant-a", SecurityContext.tenantId());
            assertEquals("tenant-a", TenantContext.get());
        } finally {
            SecurityContext.clear();
        }
        assertEquals("default", TenantContext.get());
    }

    @Test
    void roleChecks() {
        Principal admin = new Principal("admin-1", "default", Set.of("admin"));
        Principal user = new Principal("user-1", "default", Set.of("user"));
        assertTrue(admin.hasRole("admin"));
        assertFalse(user.hasRole("admin"));
    }

    @Test
    void apiKeyStoreHashesKeysAndAuthenticates() {
        ApiKeyStore store = new InMemoryApiKeyStore();
        assertTrue(store.isEmpty());
        store.register("secret-key", new Principal("user-1", "tenant-a", Set.of()));
        assertFalse(store.isEmpty());
        assertTrue(store.authenticate("secret-key").isPresent());
        assertEquals("user-1", store.authenticate("secret-key").orElseThrow().userId());
        assertTrue(store.authenticate("wrong-key").isEmpty());
        assertTrue(store.authenticate(null).isEmpty());
        assertTrue(store.authenticate("").isEmpty());
    }

    @Test
    void auditLoggerRecordsAndFiltersByTenant() {
        AuditLogger logger = new InMemoryAuditLogger(100);
        logger.logAllowed(new Principal("user-1", "tenant-a", Set.of()), "TEST_ACTION", "test", "id-1", null);
        logger.logDenied(new Principal("user-2", "tenant-b", Set.of()), "TEST_ACTION", "test", "id-2", "denied reason");
        assertEquals(2, logger.recentForTenant("tenant-a").size() + logger.recentForTenant("tenant-b").size());
        assertEquals(1, logger.recentForTenant("tenant-a").size());
        assertEquals("ALLOWED", logger.recentForTenant("tenant-a").get(0).outcome());
        assertEquals("DENIED", logger.recentForTenant("tenant-b").get(0).outcome());
    }
}
