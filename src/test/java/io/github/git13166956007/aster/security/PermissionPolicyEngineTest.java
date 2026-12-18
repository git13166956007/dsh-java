package io.github.git13166956007.aster.security;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.JsonNodeFactory;

import java.util.Map;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PermissionPolicyEngineTest {
    private final PermissionPolicyEngine engine = new PermissionPolicyEngine();

    @Test
    void resolvesSpecificRulesBeforeWildcards() {
        PolicyRequest request = new PolicyRequest("run-1", "agent-1", "workspace_read",
                JsonNodeFactory.instance.objectNode(), Map.of("*", "deny", "tool.*", "approval",
                        "tool.workspace_read", "allow"));
        assertEquals(PolicyDecision.Effect.ALLOW, engine.evaluate(request).effect());
    }

    @Test
    void supportsApprovalAsAFirstClassDecision() {
        PolicyRequest request = new PolicyRequest("run-1", "agent-1", "workspace_write", null,
                Map.of("tool.workspace_write", "require_approval"));
        assertEquals(PolicyDecision.Effect.REQUIRE_APPROVAL, engine.evaluate(request).effect());
        assertEquals(PolicyDecision.Effect.ALLOW, engine.evaluate(new PolicyRequest("run-1", "agent-1",
                "workspace_write", null, Map.of("tool.workspace_write", "require_approval"), true)).effect());
    }

    @Test
    void roleBindingsOutrankProfileRulesAndWildcards() {
        PermissionPolicyEngine engine = new PermissionPolicyEngine(false, List.of(
                new PermissionPolicyEngine.RoleBinding("operator", "workspace_exec", "deny"),
                new PermissionPolicyEngine.RoleBinding("operator", "*", "allow")));
        Principal principal = new Principal("user", "default", Set.of("operator"));

        PolicyDecision denied = engine.evaluate(new PolicyRequest("run-1", "agent-1", "workspace_exec",
                JsonNodeFactory.instance.objectNode(), Map.of("tool.workspace_exec", "allow"), true, principal));
        PolicyDecision allowed = engine.evaluate(new PolicyRequest("run-1", "agent-1", "workspace_read",
                JsonNodeFactory.instance.objectNode(), Map.of("*", "deny"), true, principal));

        assertEquals(PolicyDecision.Effect.DENY, denied.effect());
        assertEquals(PolicyDecision.Effect.ALLOW, allowed.effect());
    }

    @Test
    void defaultDenyAppliesOnlyWhenNoRuleMatches() {
        PermissionPolicyEngine engine = new PermissionPolicyEngine(true, List.of(
                new PermissionPolicyEngine.RoleBinding("operator", "workspace_read", "allow")));
        Principal operator = new Principal("user", "default", Set.of("operator"));
        Principal guest = new Principal("guest", "default", Set.of("guest"));

        assertEquals(PolicyDecision.Effect.ALLOW, engine.evaluate(new PolicyRequest("run-1", "agent-1",
                "workspace_read", null, Map.of(), true, operator)).effect());
        assertEquals(PolicyDecision.Effect.DENY, engine.evaluate(new PolicyRequest("run-1", "agent-1",
                "workspace_read", null, Map.of(), true, guest)).effect());
        assertEquals(PolicyDecision.Effect.ALLOW, engine.evaluate(new PolicyRequest("run-1", "agent-1",
                "workspace_read", null, Map.of(), true)).effect());
    }
}
