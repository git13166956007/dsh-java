package io.github.git13166956007.aster.core;

import io.github.git13166956007.aster.agent.AgentLoop;
import io.github.git13166956007.aster.agent.AgentProfileRegistry;
import io.github.git13166956007.aster.agent.SubAgentProfileRegistry;
import io.github.git13166956007.aster.agent.SubAgentRunner;
import io.github.git13166956007.aster.agent.SubAgentSessionManager;
import io.github.git13166956007.aster.agent.AgentContinuationStore;
import io.github.git13166956007.aster.context.ContextManager;
import io.github.git13166956007.aster.context.ConversationStore;
import io.github.git13166956007.aster.mcp.McpClientManager;
import io.github.git13166956007.aster.mcp.McpServerRegistry;
import io.github.git13166956007.aster.memory.MemoryManager;
import io.github.git13166956007.aster.model.ModelRegistry;
import io.github.git13166956007.aster.plan.AdaptivePlanService;
import io.github.git13166956007.aster.plan.PlanExecutor;
import io.github.git13166956007.aster.plan.PlanRegistry;
import io.github.git13166956007.aster.plugin.AsterServices;
import io.github.git13166956007.aster.run.RunManager;
import io.github.git13166956007.aster.skill.SkillRegistry;
import io.github.git13166956007.aster.tool.ToolRegistry;
import io.github.git13166956007.aster.workspace.WorkspaceRegistry;
import io.github.git13166956007.aster.security.PolicyEngine;
import io.github.git13166956007.aster.service.ServiceKey;
import io.github.git13166956007.aster.core.scope.Scope;

/**
 * A bridge that resolves runtime services from the active Scope at call time.
 * Long-lived Spring beans (Controller, Managers) should use this instead of
 * holding direct constructor references for services that may be replaced at runtime.
 *
 * <p>When a plugin replaces a service through {@link AsterRuntime#replace}, the scope
 * is updated and subsequent calls through RuntimeServices automatically pick up the
 * new implementation without a component restart.</p>
 */
public final class RuntimeServices {
    private final AsterRuntime runtime;

    public RuntimeServices(AsterRuntime runtime) {
        this.runtime = runtime;
    }

    private Scope scope() {
        return runtime.scope();
    }

    public ToolRegistry tools() { return resolve(AsterServices.TOOLS); }
    public ModelRegistry models() { return resolve(AsterServices.MODELS); }
    public McpServerRegistry mcpServers() { return resolve(AsterServices.MCP_SERVERS); }
    public SkillRegistry skills() { return resolve(AsterServices.SKILLS); }
    public AgentProfileRegistry agents() { return resolve(AsterServices.AGENTS); }
    public SubAgentProfileRegistry subAgents() { return resolve(AsterServices.SUB_AGENTS); }
    public MemoryManager memories() { return resolve(AsterServices.MEMORIES); }
    public ContextManager context() { return resolve(AsterServices.CONTEXT); }
    public RunManager runs() { return resolve(AsterServices.RUNS); }
    public WorkspaceRegistry workspaces() { return resolve(AsterServices.WORKSPACES); }
    public ConversationStore conversations() { return resolve(AsterServices.CONVERSATIONS); }
    public AgentLoop agentLoop() { return resolve(AsterServices.AGENT_LOOP); }
    public AgentContinuationStore continuations() { return resolve(AsterServices.CONTINUATIONS); }
    public PolicyEngine policy() { return resolve(AsterServices.POLICY); }

    private <T> T resolve(ServiceKey<T> key) {
        return scope().resolve(key);
    }
}
