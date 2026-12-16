package io.github.git13166956007.dsh.core;

import io.github.git13166956007.dsh.agent.AgentLoop;
import io.github.git13166956007.dsh.agent.AgentProfileRegistry;
import io.github.git13166956007.dsh.agent.SubAgentProfileRegistry;
import io.github.git13166956007.dsh.agent.SubAgentRunner;
import io.github.git13166956007.dsh.agent.SubAgentSessionManager;
import io.github.git13166956007.dsh.agent.AgentContinuationStore;
import io.github.git13166956007.dsh.context.ContextManager;
import io.github.git13166956007.dsh.context.ConversationStore;
import io.github.git13166956007.dsh.mcp.McpClientManager;
import io.github.git13166956007.dsh.mcp.McpServerRegistry;
import io.github.git13166956007.dsh.memory.MemoryManager;
import io.github.git13166956007.dsh.model.ModelRegistry;
import io.github.git13166956007.dsh.plan.AdaptivePlanService;
import io.github.git13166956007.dsh.plan.PlanExecutor;
import io.github.git13166956007.dsh.plan.PlanRegistry;
import io.github.git13166956007.dsh.plugin.DshServices;
import io.github.git13166956007.dsh.run.RunManager;
import io.github.git13166956007.dsh.skill.SkillRegistry;
import io.github.git13166956007.dsh.tool.ToolRegistry;
import io.github.git13166956007.dsh.workspace.WorkspaceRegistry;
import io.github.git13166956007.dsh.security.PolicyEngine;
import io.github.git13166956007.dsh.service.ServiceKey;
import io.github.git13166956007.dsh.core.scope.Scope;

/**
 * A bridge that resolves runtime services from the active Scope at call time.
 * Long-lived Spring beans (Controller, Managers) should use this instead of
 * holding direct constructor references for services that may be replaced at runtime.
 *
 * <p>When a plugin replaces a service through {@link DshRuntime#replace}, the scope
 * is updated and subsequent calls through RuntimeServices automatically pick up the
 * new implementation without a component restart.</p>
 */
public final class RuntimeServices {
    private final DshRuntime runtime;

    public RuntimeServices(DshRuntime runtime) {
        this.runtime = runtime;
    }

    private Scope scope() {
        return runtime.scope();
    }

    public ToolRegistry tools() { return resolve(DshServices.TOOLS); }
    public ModelRegistry models() { return resolve(DshServices.MODELS); }
    public McpServerRegistry mcpServers() { return resolve(DshServices.MCP_SERVERS); }
    public SkillRegistry skills() { return resolve(DshServices.SKILLS); }
    public AgentProfileRegistry agents() { return resolve(DshServices.AGENTS); }
    public SubAgentProfileRegistry subAgents() { return resolve(DshServices.SUB_AGENTS); }
    public MemoryManager memories() { return resolve(DshServices.MEMORIES); }
    public ContextManager context() { return resolve(DshServices.CONTEXT); }
    public RunManager runs() { return resolve(DshServices.RUNS); }
    public WorkspaceRegistry workspaces() { return resolve(DshServices.WORKSPACES); }
    public ConversationStore conversations() { return resolve(DshServices.CONVERSATIONS); }
    public AgentLoop agentLoop() { return resolve(DshServices.AGENT_LOOP); }
    public AgentContinuationStore continuations() { return resolve(DshServices.CONTINUATIONS); }
    public PolicyEngine policy() { return resolve(DshServices.POLICY); }

    private <T> T resolve(ServiceKey<T> key) {
        return scope().resolve(key);
    }
}
