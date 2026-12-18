package io.github.git13166956007.aster.security;

/** Thread-scoped holder for the authenticated principal. */
public final class SecurityContext {
    private static final ThreadLocal<Principal> CURRENT = new ThreadLocal<Principal>();

    private SecurityContext() { }

    public static void set(Principal principal) {
        CURRENT.set(principal);
        if (principal != null) TenantContext.set(principal.tenantId());
    }

    public static Principal get() {
        return CURRENT.get();
    }

    public static String tenantId() {
        Principal principal = CURRENT.get();
        return principal == null ? TenantContext.get() : principal.tenantId();
    }

    public static void clear() {
        CURRENT.remove();
        TenantContext.clear();
    }
}
