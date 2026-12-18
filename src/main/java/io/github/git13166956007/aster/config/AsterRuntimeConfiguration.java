package io.github.git13166956007.aster.config;

import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import io.github.git13166956007.aster.agent.AgentLoop;
import io.github.git13166956007.aster.agent.AgentContinuationStore;
import io.github.git13166956007.aster.agent.AgentProfileRegistry;
import io.github.git13166956007.aster.agent.AgentProfileStore;
import io.github.git13166956007.aster.agent.ChatModel;
import io.github.git13166956007.aster.context.ContextManager;
import io.github.git13166956007.aster.context.ConversationStore;
import io.github.git13166956007.aster.context.InMemoryConversationStore;
import io.github.git13166956007.aster.context.MariaDbConversationStore;
import io.github.git13166956007.aster.agent.InMemoryAgentProfileStore;
import io.github.git13166956007.aster.agent.InMemoryAgentContinuationStore;
import io.github.git13166956007.aster.agent.MariaDbAgentContinuationStore;
import io.github.git13166956007.aster.agent.MariaDbAgentProfileStore;
import io.github.git13166956007.aster.agent.InMemorySubAgentProfileStore;
import io.github.git13166956007.aster.agent.MariaDbSubAgentProfileStore;
import io.github.git13166956007.aster.agent.SubAgentProfileRegistry;
import io.github.git13166956007.aster.agent.SubAgentProfileStore;
import io.github.git13166956007.aster.agent.SubAgentRunner;
import io.github.git13166956007.aster.agent.SubAgentProviderRegistry;
import io.github.git13166956007.aster.agent.SubAgentSessionStore;
import io.github.git13166956007.aster.agent.InMemorySubAgentSessionStore;
import io.github.git13166956007.aster.agent.MariaDbSubAgentSessionStore;
import io.github.git13166956007.aster.agent.SubAgentSessionManager;
import io.github.git13166956007.aster.agent.AgentRunRecovery;
import io.github.git13166956007.aster.core.AsterRuntime;
import io.github.git13166956007.aster.core.RuntimeServices;
import io.github.git13166956007.aster.mcp.McpServerRegistry;
import io.github.git13166956007.aster.mcp.McpClientManager;
import io.github.git13166956007.aster.mcp.InMemoryMcpServerStore;
import io.github.git13166956007.aster.mcp.MariaDbMcpServerStore;
import io.github.git13166956007.aster.mcp.InMemoryMcpHealthStore;
import io.github.git13166956007.aster.mcp.MariaDbMcpHealthStore;
import io.github.git13166956007.aster.mcp.McpHealthStore;
import io.github.git13166956007.aster.mcp.McpServerStore;
import io.github.git13166956007.aster.mcp.InMemoryMcpResourceSubscriptionStore;
import io.github.git13166956007.aster.mcp.MariaDbMcpResourceSubscriptionStore;
import io.github.git13166956007.aster.mcp.McpResourceSubscriptionStore;
import io.github.git13166956007.aster.memory.InMemoryMemoryStore;
import io.github.git13166956007.aster.memory.MariaDbMemoryStore;
import io.github.git13166956007.aster.memory.MemoryManager;
import io.github.git13166956007.aster.memory.MemoryStore;
import io.github.git13166956007.aster.run.InMemoryRunStore;
import io.github.git13166956007.aster.run.MariaDbRunStore;
import io.github.git13166956007.aster.run.RunManager;
import io.github.git13166956007.aster.run.ChatTurnManager;
import io.github.git13166956007.aster.run.RunSnapshotService;
import io.github.git13166956007.aster.run.InMemoryChatTurnStore;
import io.github.git13166956007.aster.run.MariaDbChatTurnStore;
import io.github.git13166956007.aster.run.RunStore;
import io.github.git13166956007.aster.skill.SkillRegistry;
import io.github.git13166956007.aster.skill.InMemorySkillStateStore;
import io.github.git13166956007.aster.skill.MariaDbSkillStateStore;
import io.github.git13166956007.aster.skill.SkillStateStore;
import io.github.git13166956007.aster.model.InMemoryModelProfileStore;
import io.github.git13166956007.aster.model.MariaDbModelProfileStore;
import io.github.git13166956007.aster.model.MariaDbModelHealthStore;
import io.github.git13166956007.aster.model.InMemoryModelHealthStore;
import io.github.git13166956007.aster.model.MariaDbModelUsageStore;
import io.github.git13166956007.aster.model.InMemoryModelUsageStore;
import io.github.git13166956007.aster.model.ModelHealthStore;
import io.github.git13166956007.aster.model.ModelUsageStore;
import io.github.git13166956007.aster.model.ModelProfileStore;
import io.github.git13166956007.aster.model.ModelRegistry;
import io.github.git13166956007.aster.model.ModelRouter;
import io.github.git13166956007.aster.plan.InMemoryPlanStore;
import io.github.git13166956007.aster.plan.MariaDbPlanStore;
import io.github.git13166956007.aster.plan.PlanExecutor;
import io.github.git13166956007.aster.plan.AdaptivePlanService;
import io.github.git13166956007.aster.plan.PlanRegistry;
import io.github.git13166956007.aster.plan.PlanStore;
import io.github.git13166956007.aster.tool.ToolDefinition;
import io.github.git13166956007.aster.tool.ToolRegistry;
import io.github.git13166956007.aster.tool.InMemoryToolProfileStore;
import io.github.git13166956007.aster.tool.MariaDbToolProfileStore;
import io.github.git13166956007.aster.tool.ToolProfileStore;
import io.github.git13166956007.aster.plugin.AsterServices;
import io.github.git13166956007.aster.core.scope.Scope;
import io.github.git13166956007.aster.event.MariaDbEventJournal;
import io.github.git13166956007.aster.tool.WorkspaceToolProvider;
import io.github.git13166956007.aster.tool.WorkspaceProcessToolProvider;
import io.github.git13166956007.aster.tool.SearchToolProvider;
import io.github.git13166956007.aster.tool.GitToolProvider;
import io.github.git13166956007.aster.tool.HttpFetchToolProvider;
import io.github.git13166956007.aster.tool.PatchToolProvider;
import io.github.git13166956007.aster.tool.WebSearchToolProvider;
import io.github.git13166956007.aster.tool.TodoToolProvider;
import io.github.git13166956007.aster.todo.TodoStore;
import io.github.git13166956007.aster.todo.InMemoryTodoStore;
import io.github.git13166956007.aster.todo.MariaDbTodoStore;
import io.github.git13166956007.aster.tool.ShellToolProvider;
import io.github.git13166956007.aster.tool.LspToolProvider;
import io.github.git13166956007.aster.team.TeamManager;
import io.github.git13166956007.aster.observability.TraceFilter;
import io.github.git13166956007.aster.observability.RunMetrics;
import io.github.git13166956007.aster.event.DeadLetterQueue;
import io.github.git13166956007.aster.model.ModelConnectionPool;
import io.github.git13166956007.aster.model.ExactTokenizer;
import io.github.git13166956007.aster.tool.ToolExecutionListener;
import io.github.git13166956007.aster.tool.DockerWorkspaceSandbox;
import io.github.git13166956007.aster.tool.HostWorkspaceSandbox;
import io.github.git13166956007.aster.tool.WorkspaceSandbox;
import io.github.git13166956007.aster.security.PermissionPolicyEngine;
import io.github.git13166956007.aster.security.AuditLogger;
import io.github.git13166956007.aster.security.AwsSecretsManagerKeyResolver;
import io.github.git13166956007.aster.security.MasterKeyResolver;
import io.github.git13166956007.aster.workspace.InMemoryWorkspaceStore;
import io.github.git13166956007.aster.workspace.MariaDbWorkspaceStore;
import io.github.git13166956007.aster.workspace.WorkspaceRegistry;
import io.github.git13166956007.aster.workspace.WorkspaceStore;
import java.nio.file.Path;
import java.nio.file.Files;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Set;
import org.springframework.core.env.Environment;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@DependsOnDatabaseInitialization
public class AsterRuntimeConfiguration {
    @Bean(destroyMethod = "close")
    public AsterRuntime asterRuntime(ToolRegistry toolRegistry, ModelRegistry modelRegistry,
                                McpServerRegistry mcpServerRegistry, SkillRegistry skillRegistry,
                                AgentProfileRegistry agentProfileRegistry,
                                SubAgentProfileRegistry subAgentProfileRegistry, MemoryManager memoryManager,
                                ContextManager contextManager, RunManager runManager, WorkspaceRegistry workspaces,
                                ConversationStore conversationStore, AgentLoop agentLoop, ChatModel chatModel,
                                AgentContinuationStore continuations, Scope runtimeScope, Environment environment) {
        boolean persistenceEnabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        AsterRuntime runtime = new AsterRuntime(runtimeScope, persistenceEnabled
                ? new MariaDbEventJournal(environment.getProperty("aster.persistence.jdbc-url"),
                        environment.getProperty("aster.persistence.username"),
                        environment.getProperty("aster.persistence.password"), new ObjectMapper())
                : null);
        // Stream deltas are transient; display content is persisted in bounded text blocks.
        runtime.events().excludeFromJournal(io.github.git13166956007.aster.agent.AgentEvents.STREAM_DELTA);
        try {
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.events", AsterServices.EVENTS, runtime.events()));
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.policy", AsterServices.POLICY, permissionPolicyEngine(environment)));
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.conversations", AsterServices.CONVERSATIONS, conversationStore));
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.tools", AsterServices.TOOLS, toolRegistry));
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.models", AsterServices.MODELS, modelRegistry));
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.chat-model", AsterServices.CHAT_MODEL, chatModel, "core.models"));
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.mcp", AsterServices.MCP_SERVERS, mcpServerRegistry, "core.tools"));
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.skills", AsterServices.SKILLS, skillRegistry));
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.agents", AsterServices.AGENTS, agentProfileRegistry));
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.sub-agents", AsterServices.SUB_AGENTS, subAgentProfileRegistry, "core.agents"));
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.memories", AsterServices.MEMORIES, memoryManager));
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.context", AsterServices.CONTEXT, contextManager, "core.conversations"));
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.runs", AsterServices.RUNS, runManager));
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.continuations", AsterServices.CONTINUATIONS, continuations));
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.workspaces", AsterServices.WORKSPACES, workspaces));
            runtime.install(new io.github.git13166956007.aster.plugin.RuntimeServicePlugin<>(
                    "core.agent-loop", AsterServices.AGENT_LOOP, agentLoop,
                    "core.tools", "core.models", "core.context", "core.runs"));
            agentLoop.setServiceLeaser(runtime::leaseService);
            runtime.loadPlugins(Path.of(environment.getProperty("aster.plugins.directory", "plugins")));
        } catch (Exception exception) {
            throw new IllegalStateException("failed to load ASTER plugins", exception);
        }
        runtime.events().setDeadLetterQueue(new DeadLetterQueue());
        runtime.start();
        return runtime;
    }

    @Bean
    public Scope runtimeScope() {
        return new Scope("runtime");
    }

    @Bean
    public ToolProfileStore toolProfileStore(Environment environment, ObjectMapper objectMapper) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemoryToolProfileStore();
        return new MariaDbToolProfileStore(environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"), environment.getProperty("aster.persistence.password"), objectMapper);
    }

    @Bean
    public ToolRegistry toolRegistry(ObjectMapper objectMapper, ToolProfileStore profiles,
                                     AuditLogger auditLogger) {
        ToolRegistry registry = new ToolRegistry(profiles, new AuditingToolExecutionListener(auditLogger, objectMapper));
        ObjectNode noArguments = objectMapper.createObjectNode();
        noArguments.put("type", "object");
        registry.register(new ToolDefinition(
                "time_now",
                "Get the current server time in ISO-8601 format.",
                noArguments), arguments -> OffsetDateTime.now().toString());
        return registry;
    }

    @Bean
    public WorkspaceToolProvider workspaceToolProvider(ToolRegistry tools, ObjectMapper objectMapper,
                                                       WorkspaceRegistry workspaces,
                                                       Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.tools.workspace.enabled", "false"));
        WorkspaceToolProvider provider = new WorkspaceToolProvider(workspaces, objectMapper);
        if (enabled) provider.register(tools);
        return provider;
    }

    @Bean(destroyMethod = "close")
    public WorkspaceProcessToolProvider workspaceProcessToolProvider(ToolRegistry tools, ObjectMapper objectMapper,
                                                                      WorkspaceRegistry workspaces,
                                                                      Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.tools.process.enabled", "false"));
        boolean sandboxEnabled = Boolean.parseBoolean(environment.getProperty("aster.tools.process.sandbox.enabled", "false"));
        WorkspaceSandbox sandbox = sandboxEnabled ? new DockerWorkspaceSandbox(
                environment.getProperty("aster.tools.process.sandbox.image", "debian:stable-slim"),
                environment.getProperty("aster.tools.process.sandbox.memory", "256m"),
                Double.parseDouble(environment.getProperty("aster.tools.process.sandbox.cpus", "0.5")),
                Boolean.parseBoolean(
                        environment.getProperty("aster.tools.process.sandbox.read-only-workspace", "false")))
                : new HostWorkspaceSandbox();
        WorkspaceProcessToolProvider provider = new WorkspaceProcessToolProvider(workspaces, objectMapper, sandbox);
        if (enabled) provider.register(tools);
        return provider;
    }

    @Bean
    public SearchToolProvider searchToolProvider(ToolRegistry tools, ObjectMapper objectMapper,
                                                  WorkspaceRegistry workspaces, Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.tools.search.enabled", "false"));
        SearchToolProvider provider = new SearchToolProvider(workspaces, objectMapper);
        if (enabled) provider.register(tools);
        return provider;
    }

    @Bean
    public GitToolProvider gitToolProvider(ToolRegistry tools, ObjectMapper objectMapper,
                                            WorkspaceRegistry workspaces, Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.tools.git.enabled", "false"));
        GitToolProvider provider = new GitToolProvider(workspaces, objectMapper);
        if (enabled) provider.register(tools);
        return provider;
    }

    @Bean
    public HttpFetchToolProvider httpFetchToolProvider(ToolRegistry tools, ObjectMapper objectMapper,
                                                       Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.tools.fetch.enabled", "false"));
        boolean allowPrivate = Boolean.parseBoolean(environment.getProperty("aster.tools.fetch.allow-private-endpoints", "false"));
        HttpFetchToolProvider provider = new HttpFetchToolProvider(objectMapper, allowPrivate);
        if (enabled) provider.register(tools);
        return provider;
    }

    @Bean
    public PatchToolProvider patchToolProvider(ToolRegistry tools, ObjectMapper objectMapper,
                                                WorkspaceRegistry workspaces, Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.tools.patch.enabled", "false"));
        PatchToolProvider provider = new PatchToolProvider(workspaces, objectMapper);
        if (enabled) provider.register(tools);
        return provider;
    }

    @Bean
    public WebSearchToolProvider webSearchToolProvider(ToolRegistry tools, ObjectMapper mapper,
                                                        Environment environment) {
        String apiUrl = environment.getProperty("aster.tools.search.api-url", "");
        String apiKey = environment.getProperty("aster.tools.search.api-key", "");
        WebSearchToolProvider provider = new WebSearchToolProvider(mapper, apiUrl, apiKey);
        provider.register(tools);
        return provider;
    }

    @Bean
    public TodoStore todoStore(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemoryTodoStore();
        return new MariaDbTodoStore(
                environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"),
                environment.getProperty("aster.persistence.password"));
    }

    @Bean
    public TodoToolProvider todoToolProvider(ToolRegistry tools, ObjectMapper mapper, TodoStore todoStore) {
        TodoToolProvider provider = new TodoToolProvider(mapper, todoStore);
        provider.register(tools);
        return provider;
    }

    @Bean(destroyMethod = "close")
    public ShellToolProvider shellToolProvider(ToolRegistry tools, ObjectMapper mapper,
                                                WorkspaceRegistry workspaces, Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.tools.shell.enabled", "true"));
        ShellToolProvider provider = new ShellToolProvider(workspaces, mapper);
        if (enabled) provider.register(tools);
        return provider;
    }

    @Bean
    public LspToolProvider lspToolProvider(ToolRegistry tools, ObjectMapper mapper,
                                            WorkspaceRegistry workspaces, Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.tools.lsp.enabled", "false"));
        LspToolProvider provider = new LspToolProvider(workspaces, mapper);
        if (enabled) provider.register(tools);
        return provider;
    }

    @Bean
    public WorkspaceStore workspaceStore(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemoryWorkspaceStore();
        return new MariaDbWorkspaceStore(environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"), environment.getProperty("aster.persistence.password"));
    }

    @Bean
    public WorkspaceRegistry workspaceRegistry(WorkspaceStore store, Environment environment) {
        Set<String> commands = Arrays.stream(environment.getProperty("aster.tools.process.allowed-commands", "").split(","))
                .map(String::trim).filter(value -> !value.isEmpty()).collect(java.util.stream.Collectors.toSet());
        return new WorkspaceRegistry(store, environment.getProperty("aster.tools.workspace.directory", "."),
                Long.parseLong(environment.getProperty("aster.tools.workspace.max-read-bytes", "1000000")),
                Long.parseLong(environment.getProperty("aster.tools.workspace.max-write-bytes", "1000000")),
                Boolean.parseBoolean(environment.getProperty("aster.tools.workspace.write-enabled", "false")),
                Integer.parseInt(environment.getProperty("aster.tools.process.max-timeout-seconds", "120")),
                Long.parseLong(environment.getProperty("aster.tools.process.max-output-bytes", "1000000")), commands);
    }

    @Bean
    public ModelProfileStore modelProfileStore(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemoryModelProfileStore();
        return new MariaDbModelProfileStore(
                environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"),
                environment.getProperty("aster.persistence.password"),
                secretKey(environment), previousSecretKey(environment));
    }

    @Bean
    public ModelHealthStore modelHealthStore(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemoryModelHealthStore();
        return new MariaDbModelHealthStore(
                environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"),
                environment.getProperty("aster.persistence.password"));
    }

    @Bean
    public ModelUsageStore modelUsageStore(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemoryModelUsageStore();
        return new MariaDbModelUsageStore(
                environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"),
                environment.getProperty("aster.persistence.password"));
    }

    @Bean
    public ModelRegistry modelRegistry(ModelProfileStore store, ModelHealthStore healthStore,
                                       ModelUsageStore usageStore, Environment environment) {
        return new ModelRegistry(store, healthStore, usageStore,
                environment.getProperty("aster.model.base-url", "https://api.deepseek.com"),
                environment.getProperty("aster.model.provider", "deepseek"),
                environment.getProperty("aster.model.name", "deepseek-v4-flash"),
                environment.getProperty("aster.model.api-key", environment.getProperty("DEEPSEEK_API_KEY", "")),
                environment.getProperty("aster.model.proxy-host", environment.getProperty("DEEPSEEK_PROXY_HOST", "")),
                Integer.parseInt(environment.getProperty("aster.model.proxy-port", environment.getProperty("DEEPSEEK_PROXY_PORT", "0"))));
    }

    @Bean
    public AgentProfileStore agentProfileStore(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemoryAgentProfileStore();
        return new MariaDbAgentProfileStore(
                environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"),
                environment.getProperty("aster.persistence.password"));
    }

    @Bean
    public AgentProfileRegistry agentProfileRegistry(AgentProfileStore store, Environment environment) {
        return new AgentProfileRegistry(store, Integer.parseInt(
                environment.getProperty("aster.agent.max-turns", "8")));
    }

    @Bean
    public AgentContinuationStore agentContinuationStore(Environment environment, RunStore runStore) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemoryAgentContinuationStore();
        return new MariaDbAgentContinuationStore(
                environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"),
                environment.getProperty("aster.persistence.password"));
    }

    @Bean
    public SubAgentProfileStore subAgentProfileStore(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemorySubAgentProfileStore();
        return new MariaDbSubAgentProfileStore(
                environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"),
                environment.getProperty("aster.persistence.password"));
    }

    @Bean
    public SubAgentProfileRegistry subAgentProfileRegistry(SubAgentProfileStore store, Environment environment) {
        return new SubAgentProfileRegistry(store, Integer.parseInt(
                environment.getProperty("aster.agent.max-turns", "8")));
    }

    @Bean
    public SubAgentSessionStore subAgentSessionStore(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemorySubAgentSessionStore();
        return new MariaDbSubAgentSessionStore(environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"), environment.getProperty("aster.persistence.password"));
    }

    @Bean
    public SubAgentSessionManager subAgentSessionManager(SubAgentSessionStore store, ContextManager contextManager,
                                                         SubAgentRunner subAgentRunner,
                                                         SubAgentProfileRegistry profiles, ModelRegistry models,
                                                         RunManager runs) {
        return new SubAgentSessionManager(store, contextManager, subAgentRunner, profiles, models, runs);
    }

    @Bean(initMethod = "recover")
    public AgentRunRecovery agentRunRecovery(AgentContinuationStore continuations, RunManager runs,
                                             AgentLoop agentLoop,
                                             SubAgentProfileRegistry profiles, SubAgentSessionManager sessions,
                                             SubAgentRunner subAgents) {
        return new AgentRunRecovery(continuations, runs, agentLoop, profiles, sessions, subAgents);
    }

    @Bean
    public MemoryStore memoryStore(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemoryMemoryStore();
        return new MariaDbMemoryStore(
                environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"),
                environment.getProperty("aster.persistence.password"));
    }

    @Bean
    public MemoryManager memoryManager(MemoryStore store, ObjectMapper objectMapper) {
        return new MemoryManager(store, objectMapper);
    }

    @Bean
    public RunStore runStore(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemoryRunStore();
        return new MariaDbRunStore(
                environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"),
                environment.getProperty("aster.persistence.password"));
    }

    @Bean
    public RunManager runManager(RunStore store) {
        RunManager manager = new RunManager(store);
        try {
            manager.interruptOrphanedChats();
        } catch (Exception exception) {
            throw new IllegalStateException("failed to mark interrupted chat runs", exception);
        }
        return manager;
    }

    @Bean
    public RunSnapshotService runSnapshotService(RunManager runManager) {
        return new RunSnapshotService(runManager);
    }

    @Bean
    public ChatTurnManager chatTurnManager(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new ChatTurnManager(new InMemoryChatTurnStore());
        return new ChatTurnManager(new MariaDbChatTurnStore(
                environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"),
                environment.getProperty("aster.persistence.password")));
    }

    @Bean
    public ChatModel chatModel(ObjectMapper objectMapper, ModelRegistry modelRegistry, Environment environment,
                               io.github.git13166956007.aster.attachment.AttachmentService attachments) {
        ModelRouter router = new ModelRouter(modelRegistry, objectMapper);
        router.setAttachmentService(attachments);
        ModelConnectionPool pool = new ModelConnectionPool(
                Integer.parseInt(environment.getProperty("aster.model.pool.max-concurrent", "10")),
                Integer.parseInt(environment.getProperty("aster.model.pool.max-per-minute", "60")));
        router.setConnectionPool(pool);
        modelRegistry.setDefaultTokenizer(new ExactTokenizer());
        return router;
    }

    @Bean
    public io.github.git13166956007.aster.attachment.AttachmentService attachmentService(
            Environment environment, ObjectMapper objectMapper) {
        return new io.github.git13166956007.aster.attachment.AttachmentService(
                Path.of(environment.getProperty("aster.uploads.directory", "uploads")), objectMapper);
    }

    @Bean
    public io.github.git13166956007.aster.attachment.ArtifactToolProvider artifactToolProvider(
            ToolRegistry tools, WorkspaceRegistry workspaces,
            io.github.git13166956007.aster.attachment.AttachmentService attachments, ObjectMapper objectMapper) {
        var provider = new io.github.git13166956007.aster.attachment.ArtifactToolProvider(workspaces, attachments, objectMapper);
        provider.register(tools);
        return provider;
    }

    @Bean
    public SkillStateStore skillStateStore(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemorySkillStateStore();
        return new MariaDbSkillStateStore(environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"), environment.getProperty("aster.persistence.password"));
    }

    @Bean
    public SkillRegistry skillRegistry(Environment environment, SkillStateStore stateStore) {
        return new SkillRegistry(environment.getProperty("aster.skills.directory",
                environment.getProperty("ASTER_SKILLS_DIR", "skills")), stateStore);
    }

    @Bean(destroyMethod = "close")
    public AgentLoop agentLoop(Scope runtimeScope, Environment environment, RunMetrics metrics) {
        AgentLoop loop = new AgentLoop(runtimeScope, Integer.parseInt(environment.getProperty("aster.agent.max-turns", "8")));
        loop.setMetrics(metrics);
        return loop;
    }

    @Bean
    public SubAgentRunner subAgentRunner(AgentLoop agentLoop, SubAgentProfileRegistry profiles, RunManager runs) {
        SubAgentRunner runner = new SubAgentRunner(agentLoop, profiles, runs);
        agentLoop.setSubAgentRunner(runner);
        return runner;
    }

    @Bean
    public SubAgentProviderRegistry subAgentProviderRegistry(SubAgentRunner runner) {
        return new SubAgentProviderRegistry(runner);
    }

    @Bean
    public PlanStore planStore(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemoryPlanStore();
        return new MariaDbPlanStore(
                environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"),
                environment.getProperty("aster.persistence.password"));
    }

    @Bean
    public PlanRegistry planRegistry(PlanStore store) {
        return new PlanRegistry(store);
    }

    @Bean
    public AdaptivePlanService adaptivePlanService(AgentLoop agentLoop, PlanRegistry planRegistry,
                                                   SubAgentProfileRegistry subAgentProfileRegistry,
                                                   ObjectMapper objectMapper, ToolRegistry toolRegistry,
                                                   SkillRegistry skillRegistry, RunManager runManager,
                                                   ModelRegistry modelRegistry) {
        return new AdaptivePlanService(agentLoop, planRegistry, subAgentProfileRegistry, objectMapper,
                toolRegistry, skillRegistry, runManager, modelRegistry);
    }

    @Bean(initMethod = "recover", destroyMethod = "close")
    public PlanExecutor planExecutor(PlanRegistry planRegistry, AgentLoop agentLoop, SubAgentRunner subAgents,
                                     RunManager runManager) {
        return new PlanExecutor(planRegistry, agentLoop, subAgents, runManager);
    }

    @Bean
    public ConversationStore conversationStore(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemoryConversationStore();
        return new MariaDbConversationStore(
                environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"),
                environment.getProperty("aster.persistence.password"));
    }

    @Bean
    public ContextManager contextManager(ConversationStore conversationStore, Environment environment) {
        return new ContextManager(conversationStore, Integer.parseInt(
                environment.getProperty("aster.persistence.max-history-messages", "24")), Integer.parseInt(
                environment.getProperty("aster.persistence.max-context-tokens", "12000")), Integer.parseInt(
                environment.getProperty("aster.context.max-provider-tokens", "4000")));
    }

    @Bean
    public McpServerStore mcpServerStore(Environment environment, ObjectMapper objectMapper) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemoryMcpServerStore();
        return new MariaDbMcpServerStore(environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"), environment.getProperty("aster.persistence.password"),
                objectMapper, secretKey(environment), previousSecretKey(environment));
    }

    @Bean
    public McpServerRegistry mcpServerRegistry(McpServerStore store) {
        return new McpServerRegistry(store);
    }

    private static String secretKey(Environment environment) {
        if (Boolean.parseBoolean(environment.getProperty("aster.security.kms.enabled", "false"))) {
            return masterKeyResolver(environment).currentKey().orElse("");
        }
        String configured = environment.getProperty("aster.security.secret-key");
        if (configured != null && !configured.isBlank()) return configured.trim();

        configured = environment.getProperty("ASTER_SECRET_KEY");
        if (configured != null && !configured.isBlank()) return configured.trim();

        String fileName = environment.getProperty("aster.security.secret-key-file", ".aster-secret-key");
        try {
            Path file = Path.of(fileName);
            if (Files.isRegularFile(file)) return Files.readString(file).trim();
        } catch (IOException | RuntimeException ignored) {
            // Keep the existing empty-key behavior so SecretCipher reports the actionable configuration error.
        }
        return "";
    }

    private static String previousSecretKey(Environment environment) {
        if (Boolean.parseBoolean(environment.getProperty("aster.security.kms.enabled", "false"))) {
            return masterKeyResolver(environment).previousKey().orElse("");
        }
        String configured = environment.getProperty("aster.security.previous-secret-key");
        if (configured != null && !configured.isBlank()) return configured.trim();
        configured = environment.getProperty("ASTER_PREVIOUS_SECRET_KEY");
        if (configured != null && !configured.isBlank()) return configured.trim();
        String fileName = environment.getProperty("aster.security.previous-secret-key-file", ".aster-previous-secret-key");
        try {
            Path file = Path.of(fileName);
            if (Files.isRegularFile(file)) return Files.readString(file).trim();
        } catch (IOException | RuntimeException ignored) {
            // Rotation is optional; without the old key, legacy v1 records cannot be decrypted.
        }
        return "";
    }

    private static MasterKeyResolver masterKeyResolver(Environment environment) {
        String provider = environment.getProperty("aster.security.kms.provider", "aws-secrets-manager");
        if (!"aws-secrets-manager".equals(provider)) {
            throw new IllegalArgumentException("unsupported KMS provider: " + provider);
        }
        return new AwsSecretsManagerKeyResolver(
                environment.getProperty("aster.security.kms.current-secret-id"),
                environment.getProperty("aster.security.kms.current-secret-field", "secret"),
                environment.getProperty("aster.security.kms.previous-secret-id"),
                environment.getProperty("aster.security.kms.previous-secret-field", "secret"),
                environment.getProperty("aster.security.kms.region"),
                environment.getProperty("aster.security.kms.endpoint"));
    }

    private static PermissionPolicyEngine permissionPolicyEngine(Environment environment) {
        List<PermissionPolicyEngine.RoleBinding> bindings = new ArrayList<PermissionPolicyEngine.RoleBinding>();
        String configured = environment.getProperty("aster.security.authorization.role-tool-bindings", "");
        for (String entry : configured.split(";")) {
            if (entry.isBlank()) continue;
            String[] parts = entry.split(":");
            if (parts.length != 3) {
                throw new IllegalArgumentException(
                        "role-tool-bindings must use role:tool-name:effect; invalid entry: " + entry);
            }
            bindings.add(new PermissionPolicyEngine.RoleBinding(parts[0].trim(), parts[1].trim(),
                    parts[2].trim()));
        }
        boolean defaultDeny = Boolean.parseBoolean(
                environment.getProperty("aster.security.authorization.tools-default-deny", "false"));
        return new PermissionPolicyEngine(defaultDeny, bindings);
    }

    @Bean
    public McpHealthStore mcpHealthStore(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemoryMcpHealthStore();
        return new MariaDbMcpHealthStore(environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"), environment.getProperty("aster.persistence.password"));
    }

    @Bean
    public McpResourceSubscriptionStore mcpResourceSubscriptionStore(Environment environment) {
        boolean enabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (!enabled) return new InMemoryMcpResourceSubscriptionStore();
        return new MariaDbMcpResourceSubscriptionStore(environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"), environment.getProperty("aster.persistence.password"));
    }

    @Bean(destroyMethod = "close")
    public McpClientManager mcpClientManager(McpServerRegistry mcpServerRegistry, ToolRegistry toolRegistry,
                                             ObjectMapper objectMapper, McpHealthStore mcpHealthStore,
                                             McpResourceSubscriptionStore mcpResourceSubscriptionStore,
                                             Environment environment) {
        McpClientManager manager = new McpClientManager(mcpServerRegistry, toolRegistry, objectMapper, mcpHealthStore,
                mcpResourceSubscriptionStore,
                Long.parseLong(environment.getProperty("aster.mcp.reconnect.initial-delay-ms", "1000")),
                Long.parseLong(environment.getProperty("aster.mcp.reconnect.max-delay-ms", "60000")),
                Integer.parseInt(environment.getProperty("aster.mcp.reconnect.max-attempts", "8")),
                Boolean.parseBoolean(environment.getProperty("aster.mcp.security.allow-private-endpoints", "false")));
        manager.restoreEnabled();
        return manager;
    }
    @Bean
    public RunMetrics runMetrics(Environment environment) {
        return new RunMetrics();
    }

    @Bean
    public TeamManager teamManager() {
        return new TeamManager();
    }

    @Bean
    public RuntimeServices runtimeServices(AsterRuntime runtime) {
        return new RuntimeServices(runtime);
    }
}
