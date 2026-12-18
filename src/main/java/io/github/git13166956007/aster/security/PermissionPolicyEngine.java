package io.github.git13166956007.aster.security;

import java.util.List;
import java.util.Locale;

/**
 * Compatibility policy for profile permission maps with role bindings and an optional default-deny
 * boundary. Specific tool rules outrank wildcard rules; role bindings outrank profile rules.
 */
public final class PermissionPolicyEngine implements PolicyEngine {
    private final boolean defaultDeny;
    private final List<RoleBinding> bindings;

    public PermissionPolicyEngine() {
        this(false, List.of());
    }

    public PermissionPolicyEngine(boolean defaultDeny, List<RoleBinding> bindings) {
        this.defaultDeny = defaultDeny;
        this.bindings = bindings == null ? List.of() : List.copyOf(bindings);
    }

    @Override
    public PolicyDecision evaluate(PolicyRequest request) {
        String decision = resolveRoleDecision(request);
        if (decision == null) decision = request.permissions().get("tool." + request.toolName());
        if (decision == null) decision = request.permissions().get(request.toolName());
        if (decision == null) decision = request.permissions().get("tool.*");
        if (decision == null) decision = request.permissions().get("*");
        if (decision == null && defaultDeny && request.principal() != null) {
            return PolicyDecision.deny("default deny: " + request.toolName());
        }
        if (decision == null || decision.isBlank()
                || "allow".equalsIgnoreCase(decision) || "true".equalsIgnoreCase(decision)
                || "enabled".equalsIgnoreCase(decision)) {
            return PolicyDecision.allow();
        }
        if ("approval".equalsIgnoreCase(decision) || "require_approval".equalsIgnoreCase(decision)
                || "prompt".equalsIgnoreCase(decision)) {
            if (request.approvalGranted()) return PolicyDecision.allow();
            return PolicyDecision.requireApproval("policy requires approval: " + request.toolName());
        }
        if ("deny".equalsIgnoreCase(decision) || "false".equalsIgnoreCase(decision)
                || "disabled".equalsIgnoreCase(decision)) {
            return PolicyDecision.deny("tool permission denied: " + request.toolName());
        }
        return PolicyDecision.allow();
    }

    private String resolveRoleDecision(PolicyRequest request) {
        if (request.principal() == null) return null;
        String specific = null;
        String wildcard = null;
        for (RoleBinding binding : bindings) {
            if (!request.principal().hasRole(binding.role())) continue;
            String value = binding.effect().toLowerCase(Locale.ROOT);
            if (binding.toolName().equals(request.toolName())) {
                if (specific == null) specific = value;
            } else if ("*".equals(binding.toolName())) {
                if (wildcard == null) wildcard = value;
            }
        }
        return specific != null ? specific : wildcard;
    }

    public record RoleBinding(String role, String toolName, String effect) {
        public RoleBinding {
            if (role == null || role.isBlank()) throw new IllegalArgumentException("role is required");
            if (toolName == null || toolName.isBlank()) toolName = "*";
            if (effect == null || effect.isBlank()) throw new IllegalArgumentException("effect is required");
        }
    }
}
