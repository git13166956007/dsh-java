package io.github.git13166956007.aster.security;

/** Holds the authenticated tenant for the current request thread. */
public final class TenantContext {
    private static final ThreadLocal<String> CURRENT = new ThreadLocal<String>();

    private TenantContext() { }

    public static void set(String tenantId) {
        CURRENT.set(tenantId == null || tenantId.isBlank() ? "default" : tenantId);
    }

    public static String get() {
        String value = CURRENT.get();
        return value == null || value.isBlank() ? "default" : value;
    }

    public static void clear() {
        CURRENT.remove();
    }
}
