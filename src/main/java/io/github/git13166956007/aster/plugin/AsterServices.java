package io.github.git13166956007.aster.plugin;

import io.github.git13166956007.aster.agent.AgentProfileRegistry;
import io.github.git13166956007.aster.agent.SubAgentProfileRegistry;
import io.github.git13166956007.aster.context.ContextManager;
import io.github.git13166956007.aster.context.ConversationStore;
import io.github.git13166956007.aster.memory.MemoryManager;
import io.github.git13166956007.aster.mcp.McpServerRegistry;
import io.github.git13166956007.aster.model.ModelRegistry;
import io.github.git13166956007.aster.run.RunManager;
import io.github.git13166956007.aster.skill.SkillRegistry;
import io.github.git13166956007.aster.tool.ToolRegistry;
import io.github.git13166956007.aster.agent.AgentLoop;
import io.github.git13166956007.aster.agent.AgentContinuationStore;
import io.github.git13166956007.aster.agent.ChatModel;
import io.github.git13166956007.aster.event.EventBus;
import io.github.git13166956007.aster.workspace.WorkspaceRegistry;
import io.github.git13166956007.aster.service.ServiceKey;
import io.github.git13166956007.aster.security.PolicyEngine;

public final class AsterServices {
    public static final ServiceKey<ToolRegistry> TOOLS = new ServiceKey<ToolRegistry>("tools", ToolRegistry.class);
    public static final ServiceKey<ModelRegistry> MODELS = new ServiceKey<ModelRegistry>("models", ModelRegistry.class);
    public static final ServiceKey<McpServerRegistry> MCP_SERVERS = new ServiceKey<McpServerRegistry>("mcp.servers", McpServerRegistry.class);
    public static final ServiceKey<SkillRegistry> SKILLS = new ServiceKey<SkillRegistry>("skills", SkillRegistry.class);
    public static final ServiceKey<AgentProfileRegistry> AGENTS = new ServiceKey<AgentProfileRegistry>("agents", AgentProfileRegistry.class);
    public static final ServiceKey<SubAgentProfileRegistry> SUB_AGENTS = new ServiceKey<SubAgentProfileRegistry>("sub-agents", SubAgentProfileRegistry.class);
    public static final ServiceKey<MemoryManager> MEMORIES = new ServiceKey<MemoryManager>("memories", MemoryManager.class);
    public static final ServiceKey<ContextManager> CONTEXT = new ServiceKey<ContextManager>("context", ContextManager.class);
    public static final ServiceKey<RunManager> RUNS = new ServiceKey<RunManager>("runs", RunManager.class);
    public static final ServiceKey<WorkspaceRegistry> WORKSPACES = new ServiceKey<WorkspaceRegistry>("workspaces", WorkspaceRegistry.class);
    public static final ServiceKey<ConversationStore> CONVERSATIONS = new ServiceKey<ConversationStore>("conversations", ConversationStore.class);
    public static final ServiceKey<AgentLoop> AGENT_LOOP = new ServiceKey<AgentLoop>("agent.loop", AgentLoop.class);
    public static final ServiceKey<AgentContinuationStore> CONTINUATIONS = new ServiceKey<AgentContinuationStore>("continuations", AgentContinuationStore.class);
    public static final ServiceKey<ChatModel> CHAT_MODEL = new ServiceKey<ChatModel>("chat.model", ChatModel.class);
    public static final ServiceKey<EventBus> EVENTS = new ServiceKey<EventBus>("events", EventBus.class);
    public static final ServiceKey<PolicyEngine> POLICY = new ServiceKey<PolicyEngine>("policy", PolicyEngine.class);

    private AsterServices() {
    }
}
