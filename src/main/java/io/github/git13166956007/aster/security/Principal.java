package io.github.git13166956007.aster.security;

import java.util.Set;

/** Authenticated caller identity carried through the request lifecycle. */
public record Principal(String userId, String tenantId, Set<String> roles) {
    public Principal {
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("userId must not be blank");
        if (tenantId == null || tenantId.isBlank()) tenantId = "default";
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }
}
