package io.github.git13166956007.aster.web;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.nio.file.Path;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import io.github.git13166956007.aster.agent.AgentLoop;
import io.github.git13166956007.aster.agent.AgentRunHandle;
import io.github.git13166956007.aster.agent.AgentMode;
import io.github.git13166956007.aster.agent.AgentProfile;
import io.github.git13166956007.aster.agent.AgentProfileRegistry;
import io.github.git13166956007.aster.agent.SubAgentProfile;
import io.github.git13166956007.aster.agent.SubAgentProfileRegistry;
import io.github.git13166956007.aster.agent.SubAgentRunner;
import io.github.git13166956007.aster.agent.SubAgentSession;
import io.github.git13166956007.aster.agent.SubAgentSessionManager;
import io.github.git13166956007.aster.agent.AgentStreamListener;
import io.github.git13166956007.aster.agent.AgentRunResult;
import io.github.git13166956007.aster.agent.ChatMessage;
import io.github.git13166956007.aster.agent.ChatModel;
import io.github.git13166956007.aster.agent.ToolCall;
import io.github.git13166956007.aster.security.ApprovalMode;
import io.github.git13166956007.aster.security.AuditLogger;
import io.github.git13166956007.aster.security.SecurityContext;
import io.github.git13166956007.aster.context.ContextManager;
import io.github.git13166956007.aster.context.ContextRequest;
import io.github.git13166956007.aster.context.ContextSnapshot;
import io.github.git13166956007.aster.context.ContextWindow;
import io.github.git13166956007.aster.context.ConversationInfo;
import io.github.git13166956007.aster.context.ConversationSearchResult;
import io.github.git13166956007.aster.session.event.SessionEventIds;
import io.github.git13166956007.aster.mcp.McpServerInfo;
import io.github.git13166956007.aster.mcp.McpServerRegistry;
import io.github.git13166956007.aster.mcp.McpClientManager;
import io.github.git13166956007.aster.mcp.McpPromptInfo;
import io.github.git13166956007.aster.mcp.McpPromptResult;
import io.github.git13166956007.aster.mcp.McpResourceContent;
import io.github.git13166956007.aster.mcp.McpResourceInfo;
import io.github.git13166956007.aster.mcp.McpResourceSubscription;
import io.github.git13166956007.aster.mcp.McpResourceUpdate;
import io.github.git13166956007.aster.mcp.McpHealth;
import io.github.git13166956007.aster.memory.MemoryManager;
import io.github.git13166956007.aster.memory.MemoryRecord;
import io.github.git13166956007.aster.run.Run;
import io.github.git13166956007.aster.run.RunEvent;
import io.github.git13166956007.aster.run.RunManager;
import io.github.git13166956007.aster.run.ChatTurnManager;
import io.github.git13166956007.aster.run.RunSnapshot;
import io.github.git13166956007.aster.run.RunSnapshotService;
import io.github.git13166956007.aster.skill.SkillInfo;
import io.github.git13166956007.aster.skill.SkillRegistry;
import io.github.git13166956007.aster.model.ModelProfile;
import io.github.git13166956007.aster.model.ModelHealth;
import io.github.git13166956007.aster.model.ModelUsage;
import io.github.git13166956007.aster.model.ModelRegistry;
import io.github.git13166956007.aster.model.ModelCatalogEntry;
import io.github.git13166956007.aster.plan.Plan;
import io.github.git13166956007.aster.plan.AdaptivePlanService;
import io.github.git13166956007.aster.plan.PlanExecutor;
import io.github.git13166956007.aster.team.TeamManager;
import io.github.git13166956007.aster.team.TeamDefinition;
import io.github.git13166956007.aster.team.TeamTask;
import io.github.git13166956007.aster.team.TeamTaskBoard;
import io.github.git13166956007.aster.team.TeamMailbox;
import io.github.git13166956007.aster.observability.RunMetrics;
import io.github.git13166956007.aster.observability.TraceContext;
import io.github.git13166956007.aster.plan.PlanRegistry;
import io.github.git13166956007.aster.tool.ToolInfo;
import io.github.git13166956007.aster.tool.ToolRegistry;
import io.github.git13166956007.aster.workspace.WorkspaceProfile;
import io.github.git13166956007.aster.workspace.WorkspaceRegistry;
import io.github.git13166956007.aster.core.AsterRuntime;
import io.github.git13166956007.aster.provider.deepseek.ModelConfigurationException;
import io.github.git13166956007.aster.provider.deepseek.ModelQuotaException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
public final class AsterController {
    private static final java.util.concurrent.ScheduledExecutorService RUN_HEARTBEATS =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(task -> {
                Thread thread = new Thread(task, "aster-run-heartbeat");
                thread.setDaemon(true);
                return thread;
            });
    private final AsterRuntime runtime;
    private final AgentLoop agentLoop;
    private final ContextManager contextManager;
    private final ToolRegistry toolRegistry;
    private final McpServerRegistry mcpServerRegistry;
    private final McpClientManager mcpClientManager;
    private final SkillRegistry skillRegistry;
    private final ModelRegistry modelRegistry;
    private final WorkspaceRegistry workspaceRegistry;
    private final AgentProfileRegistry agentProfileRegistry;
    private final PlanRegistry planRegistry;
    private final PlanExecutor planExecutor;
    private final SubAgentProfileRegistry subAgentProfileRegistry;
    private final SubAgentRunner subAgentRunner;
    private final SubAgentSessionManager subAgentSessionManager;
    private final AdaptivePlanService adaptivePlanService;
    private final MemoryManager memoryManager;
    private final RunManager runManager;
    private final ChatModel chatModel;
    private final ObjectMapper objectMapper;
    private final AuditLogger auditLogger;
    private final Path pluginDirectory;
    private final boolean persistenceEnabled;
    private final boolean memoryAutoExtractEnabled;
    private final int memoryAutoExtractMaxRecords;
    private final TeamManager teamManager;
    private final RunMetrics runMetrics;
    private final ChatTurnManager chatTurnManager;
    private final RunSnapshotService runSnapshotService;
    private final io.github.git13166956007.aster.attachment.AttachmentService attachmentService;

    public AsterController(AsterRuntime runtime, AgentLoop agentLoop, ContextManager contextManager,
                         ToolRegistry toolRegistry, McpServerRegistry mcpServerRegistry,
                         McpClientManager mcpClientManager, SkillRegistry skillRegistry,
                         ModelRegistry modelRegistry, AgentProfileRegistry agentProfileRegistry,
                         WorkspaceRegistry workspaceRegistry,
                         PlanRegistry planRegistry, PlanExecutor planExecutor,
                         SubAgentProfileRegistry subAgentProfileRegistry, SubAgentRunner subAgentRunner,
                         SubAgentSessionManager subAgentSessionManager, AdaptivePlanService adaptivePlanService,
                         MemoryManager memoryManager, RunManager runManager, RunMetrics runMetrics,
                         TeamManager teamManager, ChatTurnManager chatTurnManager,
                         RunSnapshotService runSnapshotService, ChatModel chatModel,
                         ObjectMapper objectMapper, AuditLogger auditLogger,
                         io.github.git13166956007.aster.attachment.AttachmentService attachmentService,
                         org.springframework.core.env.Environment environment) {
        this.runtime = runtime;
        this.agentLoop = agentLoop;
        this.contextManager = contextManager;
        this.toolRegistry = toolRegistry;
        this.mcpServerRegistry = mcpServerRegistry;
        this.mcpClientManager = mcpClientManager;
        this.skillRegistry = skillRegistry;
        this.modelRegistry = modelRegistry;
        this.workspaceRegistry = workspaceRegistry;
        this.agentProfileRegistry = agentProfileRegistry;
        this.planRegistry = planRegistry;
        this.planExecutor = planExecutor;
        this.subAgentProfileRegistry = subAgentProfileRegistry;
        this.subAgentRunner = subAgentRunner;
        this.subAgentSessionManager = subAgentSessionManager;
        this.adaptivePlanService = adaptivePlanService;
        this.memoryManager = memoryManager;
        this.runManager = runManager;
        this.chatModel = chatModel;
        this.objectMapper = objectMapper;
        this.auditLogger = auditLogger;
        this.pluginDirectory = Path.of(environment.getProperty("aster.plugins.directory", "plugins"));
        this.persistenceEnabled = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "true"));
        this.memoryAutoExtractEnabled = Boolean.parseBoolean(environment.getProperty("aster.memory.auto-extract.enabled", "false"));
        this.memoryAutoExtractMaxRecords = Integer.parseInt(environment.getProperty("aster.memory.auto-extract.max-records", "3"));
        this.runMetrics = runMetrics;
        this.teamManager = teamManager;
        this.chatTurnManager = chatTurnManager;
        this.runSnapshotService = runSnapshotService;
        this.attachmentService = attachmentService;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("name", "aster-studio");
        result.put("runtimeStarted", runtime.isStarted());
        result.put("persistenceEnabled", persistenceEnabled);
        result.put("pluginCount", runtime.pluginCount());
        result.put("plugins", runtime.pluginIds());
        return result;
    }

    @GetMapping("/metrics")
    public Map<String, Object> metrics() {
        return runMetrics.snapshot();
    }

    @GetMapping("/audit")
    public java.util.List<io.github.git13166956007.aster.security.AuditEvent> audit() {
        io.github.git13166956007.aster.security.Principal principal =
                io.github.git13166956007.aster.security.SecurityContext.get();
        if (principal != null && !principal.hasRole("admin")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "admin role required");
        }
        if (principal == null) {
            return auditLogger.recentForTenant("default");
        }
        return auditLogger.recentForTenant(principal.tenantId());
    }

    @GetMapping("/plugins")
    public java.util.List<String> plugins() {
        return runtime.pluginIds();
    }

    @GetMapping("/plugins/details")
    public java.util.List<AsterRuntime.PluginInfo> pluginDetails() {
        return runtime.pluginInfo();
    }

    @PostMapping("/plugins/load")
    public java.util.List<String> loadPlugins() {
        try {
            runtime.loadPlugins(pluginDirectory);
            auditLogger.logAllowed(SecurityContext.get(), "PLUGIN_LOAD", "plugin", null, pluginDirectory.toString());
            return runtime.pluginIds();
        } catch (Exception exception) {
            auditLogger.logDenied(SecurityContext.get(), "PLUGIN_LOAD", "plugin", null, exception.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, exception.getMessage(), exception);
        }
    }

    @PostMapping("/plugins/reload")
    public java.util.List<String> reloadPlugins() {
        try {
            runtime.reloadPlugins(pluginDirectory);
            auditLogger.logAllowed(SecurityContext.get(), "PLUGIN_RELOAD", "plugin", null, pluginDirectory.toString());
            return runtime.pluginIds();
        } catch (Exception exception) {
            auditLogger.logDenied(SecurityContext.get(), "PLUGIN_RELOAD", "plugin", null, exception.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, exception.getMessage(), exception);
        }
    }

    @PostMapping("/plugins/unload")
    public java.util.List<String> unloadPlugins() {
        try {
            var result = runtime.unloadPlugins();
            auditLogger.logAllowed(SecurityContext.get(), "PLUGIN_UNLOAD", "plugin", null, "all dynamic plugins");
            return result;
        } catch (Exception exception) {
            auditLogger.logDenied(SecurityContext.get(), "PLUGIN_UNLOAD", "plugin", null, exception.getMessage());
            throw exception;
        }
    }

    @GetMapping("/tools")
    public java.util.List<ToolInfo> tools() {
        return toolRegistry.list();
    }

    @PostMapping("/tools")
    public ToolInfo createTool(@RequestBody ToolCreateRequest request) {
        if (request == null || request.name() == null || request.description() == null
                || request.parameters() == null || request.result() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "name, description, parameters and result are required");
        }
        try {
            if (!request.parameters().isObject()) {
                throw new IllegalArgumentException("parameters must be a JSON object");
            }
            toolRegistry.registerCustom(new io.github.git13166956007.aster.tool.ToolDefinition(
                    request.name().trim(), request.description().trim(),
                    (ObjectNode) request.parameters()), request.result(), Boolean.TRUE.equals(request.approvalRequired()));
            return toolRegistry.list().stream()
                    .filter(tool -> tool.name().equals(request.name().trim()))
                    .findFirst().orElseThrow();
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @PatchMapping("/tools/{name}")
    public ToolInfo updateTool(@PathVariable String name, @RequestBody ToolUpdateRequest request) {
        if (request == null || (request.description() == null && request.parameters() == null && request.result() == null
                && request.enabled() == null && request.approvalRequired() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "tool patch must not be empty");
        }
        try {
            boolean metadataUpdate = request.description() != null || request.parameters() != null || request.result() != null;
            boolean found = metadataUpdate
                    ? toolRegistry.updateCustom(name, request.description(),
                            request.parameters() == null ? null
                                    : request.parameters().isObject() ? (ObjectNode) request.parameters() : null,
                            request.result(), request.enabled(), request.approvalRequired())
                    : true;
            if (!found) {
                var existing = toolRegistry.list().stream().filter(tool -> tool.name().equals(name)).findFirst();
                if (existing.isEmpty()) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown tool: " + name);
                }
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "only custom tools can be edited");
            }
            if (!metadataUpdate) {
                found = request.enabled() == null || toolRegistry.setEnabled(name, request.enabled());
                found = found && (request.approvalRequired() == null
                        || toolRegistry.setApprovalRequired(name, request.approvalRequired()));
            }
            if (!found) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown tool: " + name);
            return toolRegistry.list().stream().filter(tool -> tool.name().equals(name)).findFirst().orElseThrow();
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @DeleteMapping("/tools/{name}")
    public void deleteTool(@PathVariable String name) {
        if (!toolRegistry.remove(name)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "tool does not exist or is not removable: " + name);
        }
    }

    @GetMapping("/mcp/servers")
    public java.util.List<McpServerInfo> mcpServers() {
        return mcpServerRegistry.list();
    }

    @PostMapping("/mcp/servers")
    public McpServerInfo createMcpServer(@RequestBody McpServerRequest request) {
        try {
            McpServerInfo created = mcpServerRegistry.create(request.name(), request.transport(), request.endpoint(),
                    request.command(), request.arguments(), request.credentialRef(), request.headers(), request.environment(),
                    request.approvalRequired());
            auditLogger.logAllowed(SecurityContext.get(), "MCP_SERVER_CREATE", "mcp_server", created.id(), request.name());
            return created;
        } catch (IllegalArgumentException exception) {
            auditLogger.logDenied(SecurityContext.get(), "MCP_SERVER_CREATE", "mcp_server", null, exception.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @PatchMapping("/mcp/servers/{id}")
    public McpServerInfo updateMcpServer(@PathVariable String id, @RequestBody McpServerRequest request) {
        try {
            McpServerInfo current = mcpServerRegistry.find(id);
            if (current == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown MCP server: " + id);
            boolean wasConnected = "CONNECTED".equals(current.status());
            if (wasConnected) mcpClientManager.disconnect(id);
            McpServerInfo updated = mcpServerRegistry.update(id, request.name(), request.transport(), request.endpoint(),
                    request.command(), request.arguments(), request.enabled(), request.credentialRef(),
                    request.headers(), request.environment(), request.approvalRequired());
            return updated.enabled() && wasConnected ? mcpClientManager.connect(id) : updated;
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @DeleteMapping("/mcp/servers/{id}")
    public void deleteMcpServer(@PathVariable String id) {
        if (mcpServerRegistry.find(id) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown MCP server: " + id);
        }
        mcpClientManager.remove(id);
        auditLogger.logAllowed(SecurityContext.get(), "MCP_SERVER_DELETE", "mcp_server", id, null);
    }

    @GetMapping("/mcp/servers/{id}/resources")
    public java.util.List<McpResourceInfo> mcpResources(@PathVariable String id) {
        return mcpClientManager.resources(id);
    }

    @GetMapping("/mcp/servers/{id}/resources/read")
    public java.util.List<McpResourceContent> readMcpResource(@PathVariable String id, @RequestParam String uri) {
        return mcpClientManager.readResource(id, uri);
    }

    @PostMapping("/mcp/servers/{id}/resources/subscribe")
    public McpResourceSubscription subscribeMcpResource(@PathVariable String id,
                                                        @RequestBody ResourceSubscriptionRequest request) {
        if (request == null || request.uri() == null || request.uri().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "uri must not be blank");
        }
        return mcpClientManager.subscribeResource(id, request.uri());
    }

    @DeleteMapping("/mcp/servers/{id}/resources/subscribe")
    public McpResourceSubscription unsubscribeMcpResource(@PathVariable String id, @RequestParam String uri) {
        return mcpClientManager.unsubscribeResource(id, uri);
    }

    @GetMapping("/mcp/servers/{id}/resources/subscriptions")
    public java.util.List<String> mcpResourceSubscriptions(@PathVariable String id) {
        return mcpClientManager.subscriptions(id);
    }

    @GetMapping("/mcp/servers/{id}/resources/updates")
    public java.util.List<McpResourceUpdate> mcpResourceUpdates(@PathVariable String id) {
        return mcpClientManager.resourceUpdates(id);
    }

    @GetMapping("/mcp/servers/{id}/prompts")
    public java.util.List<McpPromptInfo> mcpPrompts(@PathVariable String id) {
        return mcpClientManager.prompts(id);
    }

    @PostMapping("/mcp/servers/{id}/prompts/{name}")
    public McpPromptResult getMcpPrompt(@PathVariable String id, @PathVariable String name,
                                        @RequestBody(required = false) java.util.Map<String, Object> arguments) {
        return mcpClientManager.getPrompt(id, name, arguments);
    }

    @PostMapping("/mcp/servers/{id}/connect")
    public McpServerInfo connectMcpServer(@PathVariable String id) {
        try {
            return mcpClientManager.connect(id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, exception.getMessage(), exception);
        }
    }

    @PostMapping("/mcp/servers/{id}/refresh")
    public McpServerInfo refreshMcpServer(@PathVariable String id) {
        try {
            return mcpClientManager.refresh(id);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, exception.getMessage(), exception);
        }
    }

    @PostMapping("/mcp/servers/{id}/disconnect")
    public McpServerInfo disconnectMcpServer(@PathVariable String id) {
        try {
            return mcpClientManager.disconnect(id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        }
    }

    @GetMapping("/mcp/servers/{id}/health")
    public McpHealth mcpHealth(@PathVariable String id) {
        try {
            return mcpClientManager.health(id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        }
    }

    @GetMapping("/skills")
    public java.util.List<SkillInfo> skills() {
        return skillRegistry.list();
    }

    @GetMapping("/skills/{id}")
    public SkillInfo skill(@PathVariable String id) {
        SkillInfo skill = skillRegistry.find(id);
        if (skill == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown skill: " + id);
        return skill;
    }

    @PostMapping("/skills/refresh")
    public java.util.List<SkillInfo> refreshSkills() {
        skillRegistry.refresh();
        return skillRegistry.list();
    }

    @PostMapping("/skills")
    public SkillInfo installSkill(@RequestBody SkillCreateRequest request) {
        if (request == null || request.id() == null || request.content() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "id and content are required");
        }
        try {
            return skillRegistry.install(request.id(), request.name(), request.version(), request.description(),
                    request.content(), request.enabled());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        } catch (java.io.IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "failed to write skill package", exception);
        }
    }

    @DeleteMapping("/skills/{id}")
    public void removeSkill(@PathVariable String id) {
        try {
            if (!skillRegistry.remove(id)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown skill: " + id);
            }
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        } catch (java.io.IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "failed to remove skill package", exception);
        }
    }

    @PatchMapping("/skills/{id}")
    public SkillInfo updateSkill(@PathVariable String id, @RequestBody SkillUpdateRequest request) {
        if (request == null || request.enabled() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "enabled must be provided");
        }
        try {
            return skillRegistry.setEnabled(id, request.enabled());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        }
    }

    @GetMapping("/models")
    public java.util.List<ModelProfile> models() {
        return modelRegistry.list();
    }

    @GetMapping("/workspaces")
    public java.util.List<WorkspaceProfile> workspaces() {
        return workspaceRegistry.list();
    }

    @PostMapping("/workspaces")
    public WorkspaceProfile createWorkspace(@RequestBody WorkspaceRequest request) {
        if (request == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "workspace profile must not be null");
        try {
            return workspaceRegistry.create(request.name(), request.directory(), request.enabled(), request.active(),
                    request.writeEnabled(), request.maxReadBytes(), request.maxWriteBytes(),
                    request.maxProcessTimeoutSeconds(), request.maxProcessOutputBytes(), request.allowedCommands());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @PatchMapping("/workspaces/{id}")
    public WorkspaceProfile updateWorkspace(@PathVariable String id, @RequestBody JsonNode request) {
        try {
            return workspaceRegistry.update(id, request);
        } catch (IllegalArgumentException exception) {
            HttpStatus status = exception.getMessage() != null && exception.getMessage().startsWith("unknown workspace:")
                    ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST;
            throw new ResponseStatusException(status, exception.getMessage(), exception);
        }
    }

    @PostMapping("/workspaces/{id}/activate")
    public WorkspaceProfile activateWorkspace(@PathVariable String id) {
        try {
            return workspaceRegistry.activate(id);
        } catch (IllegalArgumentException exception) {
            HttpStatus status = exception.getMessage() != null && exception.getMessage().startsWith("unknown workspace:")
                    ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST;
            throw new ResponseStatusException(status, exception.getMessage(), exception);
        }
    }

    @DeleteMapping("/workspaces/{id}")
    public void deleteWorkspace(@PathVariable String id) {
        try {
            if (!workspaceRegistry.delete(id)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown workspace: " + id);
            }
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, exception.getMessage(), exception);
        }
    }

    @GetMapping("/models/{id}")
    public ModelProfile model(@PathVariable String id) {
        ModelProfile profile = modelRegistry.find(id);
        if (profile == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown model: " + id);
        return profile;
    }

    @GetMapping("/models/providers")
    public java.util.List<String> modelProviders() {
        return modelRegistry.providerIds();
    }

    @PostMapping("/models/catalog")
    public java.util.List<ModelCatalogEntry> modelCatalog(@RequestBody ModelCatalogRequest request) {
        if (request == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "catalog request must not be null");
        try {
            return modelRegistry.catalog(request.provider(), request.baseUrl(), request.apiKey(), request.proxyHost(),
                    request.proxyPort(), request.timeoutSeconds(), objectMapper);
        } catch (UnsupportedOperationException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, exception.getMessage(), exception);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, exception.getMessage(), exception);
        }
    }

    @PostMapping("/models/{id}/catalog")
    public java.util.List<ModelCatalogEntry> savedModelCatalog(@PathVariable String id,
                                                               @RequestBody(required = false) ModelCatalogKeyRequest request) {
        try {
            return modelRegistry.catalog(id, request == null ? null : request.apiKey(), objectMapper);
        } catch (UnsupportedOperationException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, exception.getMessage(), exception);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    exception.getMessage() != null && exception.getMessage().startsWith("unknown model:")
                            ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST,
                    exception.getMessage(), exception);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, exception.getMessage(), exception);
        }
    }

    @PostMapping("/models")
    public ModelProfile createModel(@RequestBody ModelRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "model profile must not be null");
        }
        try {
            return modelRegistry.create(request.name(), request.provider(), request.baseUrl(), request.model(),
                    request.apiKey(), request.proxyHost(), request.proxyPort(), request.enabled(), request.active(),
                    request.supportsTools(), request.supportsStreaming(), request.supportsVision(), request.contextWindow(),
                    request.temperature(), request.topP(), request.maxTokens(), request.frequencyPenalty(),
                    request.presencePenalty(), request.timeoutSeconds(), request.requestOptionsJson(), request.fallbackModelId(),
                    request.failoverPolicy(), request.inputPricePerMillionTokens(), request.outputPricePerMillionTokens());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @PatchMapping("/models/{id}")
    public ModelProfile updateModel(@PathVariable String id, @RequestBody JsonNode request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "model patch must not be null");
        }
        try {
            return modelRegistry.update(id, request);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    exception.getMessage() != null && exception.getMessage().startsWith("unknown model:")
                            ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST,
                    exception.getMessage(), exception);
        }
    }

    @PostMapping("/models/{id}/activate")
    public ModelProfile activateModel(@PathVariable String id) {
        try {
            return modelRegistry.activate(id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        }
    }

    @DeleteMapping("/models/{id}")
    public void deleteModel(@PathVariable String id) {
        try {
            if (!modelRegistry.delete(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown model: " + id);
            auditLogger.logAllowed(SecurityContext.get(), "MODEL_DELETE", "model", id, null);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, exception.getMessage(), exception);
        }
    }

    @PostMapping("/models/{id}/test")
    public ModelTestResponse testModel(@PathVariable String id, @RequestBody(required = false) ModelTestRequest request) {
        try {
            ModelProfile profile = modelRegistry.find(id);
            if (profile == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown model: " + id);
            String prompt = request == null || request.prompt() == null || request.prompt().isBlank()
                    ? "Reply with OK." : request.prompt().trim();
            io.github.git13166956007.aster.agent.ModelResponse response = chatModel.complete(
                    java.util.List.of(ChatMessage.system("You are a connectivity test."), ChatMessage.user(prompt)),
                    java.util.List.of(), request == null ? null : request.apiKey(), id);
            return new ModelTestResponse(id, true, "Model responded successfully", response.content());
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            return new ModelTestResponse(id, false, exception.getMessage(), null);
        }
    }

    @GetMapping("/models/{id}/health")
    public ModelHealth modelHealth(@PathVariable String id) {
        try {
            return modelRegistry.health(id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        }
    }

    @GetMapping("/models/{id}/usage")
    public ModelUsage modelUsage(@PathVariable String id) {
        try {
            return modelRegistry.usage(id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        }
    }

    @GetMapping("/agents")
    public java.util.List<AgentProfile> agents() {
        return agentProfileRegistry.list();
    }

    @PostMapping("/agents")
    public AgentProfile createAgent(@RequestBody AgentProfileRequest request) {
        try {
            return agentProfileRegistry.create(request.name(), AgentMode.parse(request.mode()), request.modelId(),
                    request.systemPrompt(), request.maxTurns(), request.enabled(), request.active(),
                    request.maxToolCalls(), request.timeoutSeconds(), request.maxDepth(), request.allowedToolNames(),
                    request.skillIds(), request.permissions());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @PatchMapping("/agents/{id}")
    public AgentProfile updateAgent(@PathVariable String id, @RequestBody AgentProfileRequest request) {
        try {
            return agentProfileRegistry.update(id, request.name(), request.mode() == null ? null : AgentMode.parse(request.mode()),
                    request.modelId(), request.systemPrompt(), request.maxTurns(), request.enabled(), request.active(),
                    request.maxToolCalls(), request.timeoutSeconds(), request.maxDepth(), request.allowedToolNames(),
                    request.skillIds(), request.permissions());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @PostMapping("/agents/{id}/activate")
    public AgentProfile activateAgent(@PathVariable String id) {
        try {
            return agentProfileRegistry.activate(id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        }
    }

    @DeleteMapping("/agents/{id}")
    public void deleteAgent(@PathVariable String id) {
        if (!agentProfileRegistry.delete(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown agent profile: " + id);
        }
    }

    @GetMapping("/sub-agents")
    public java.util.List<SubAgentProfile> subAgents() {
        return subAgentProfileRegistry.list();
    }

    @GetMapping("/sub-agents/candidates")
    public java.util.List<AdaptivePlanService.SubAgentCandidate> subAgentCandidates(
            @RequestParam String task) {
        try {
            return adaptivePlanService.rankSubAgents(task);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @PostMapping("/sub-agents")
    public SubAgentProfile createSubAgent(@RequestBody SubAgentProfileRequest request) {
        try {
            return subAgentProfileRegistry.create(request.name(), AgentMode.parse(request.mode()), request.modelId(),
                    request.systemPrompt(), request.maxTurns(), request.allowedToolNames(), request.skillIds(), request.enabled(),
                    request.maxToolCalls(), request.timeoutSeconds(), request.maxDepth(), request.priority(),
                    request.costWeight(), request.maxConcurrentRuns(), request.capabilityTags(), request.permissions());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @PatchMapping("/sub-agents/{id}")
    public SubAgentProfile updateSubAgent(@PathVariable String id, @RequestBody SubAgentProfileRequest request) {
        try {
            return subAgentProfileRegistry.update(id, request.name(), request.mode() == null ? null : AgentMode.parse(request.mode()),
                    request.modelId(), request.systemPrompt(), request.maxTurns(), request.allowedToolNames(),
                    request.skillIds(), request.enabled(), request.maxToolCalls(), request.timeoutSeconds(), request.maxDepth(),
                    request.priority(), request.costWeight(), request.maxConcurrentRuns(), request.capabilityTags(),
                    request.permissions());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @DeleteMapping("/sub-agents/{id}")
    public void deleteSubAgent(@PathVariable String id) {
        if (!subAgentProfileRegistry.delete(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown sub-agent profile: " + id);
        }
    }

    @PostMapping("/sub-agents/{id}/runs")
    public Run startSubAgentRun(@PathVariable String id, @RequestBody SubAgentRunRequest request) {
        if (request == null || request.prompt() == null || request.prompt().trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "prompt must not be blank");
        }
        try {
            AgentRunHandle handle = subAgentRunner.startForExecution(request.prompt(), request.apiKey(), id);
            Run run = runManager.find(handle.runId());
            if (run == null) throw new IllegalStateException("sub-agent run was not persisted");
            return run;
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, exception.getMessage(), exception);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, exception.getMessage(), exception);
        }
    }

    @GetMapping("/sub-agents/sessions")
    public java.util.List<SubAgentSession> subAgentSessions() throws Exception {
        return subAgentSessionManager.list();
    }

    @GetMapping("/sub-agents/sessions/{id}")
    public SubAgentSession subAgentSession(@PathVariable String id) throws Exception {
        SubAgentSession session = subAgentSessionManager.find(id);
        if (session == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown sub-agent session: " + id);
        return session;
    }

    @PostMapping("/sub-agents/{id}/sessions")
    public SubAgentSession createSubAgentSession(@PathVariable String id) {
        try {
            return subAgentSessionManager.create(id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, exception.getMessage(), exception);
        }
    }

    @PostMapping("/sub-agents/sessions/{id}/messages")
    public Run sendSubAgentSessionMessage(@PathVariable String id, @RequestBody SubAgentRunRequest request) {
        if (request == null || request.prompt() == null || request.prompt().trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "prompt must not be blank");
        }
        try {
            AgentRunHandle handle = subAgentSessionManager.send(id, request.prompt(), request.apiKey());
            Run run = runManager.find(handle.runId());
            if (run == null) throw new IllegalStateException("sub-agent session run was not persisted");
            return run;
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, exception.getMessage(), exception);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, exception.getMessage(), exception);
        }
    }

    @PostMapping("/sub-agents/sessions/{id}/close")
    public SubAgentSession closeSubAgentSession(@PathVariable String id) {
        try {
            return subAgentSessionManager.close(id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, exception.getMessage(), exception);
        }
    }

    @DeleteMapping("/sub-agents/sessions/{id}")
    public void deleteSubAgentSession(@PathVariable String id) throws Exception {
        if (!subAgentSessionManager.delete(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown sub-agent session: " + id);
        }
    }

    @GetMapping("/memories")
    public java.util.List<MemoryRecord> memories(@RequestParam String namespace,
                                                 @RequestParam String subjectKey,
                                                 @RequestParam(defaultValue = "50") int limit) throws Exception {
        return memoryManager.list(namespace, subjectKey, limit);
    }

    @GetMapping("/conversations/{id}/context")
    public ContextResponse conversationContext(@PathVariable String id,
                                               @RequestParam(required = false) String modelId) throws Exception {
        ContextWindow window = contextManager.window(id, modelContextWindow(modelId, null), modelTokenizer(modelId, null));
        return new ContextResponse(id, window.messages().size(), window.estimatedTokens(), window.maxTokens(),
                window.truncated());
    }

    @GetMapping("/conversations")
    public java.util.List<ConversationInfo> conversations(
            @RequestParam(defaultValue = "50") int limit) throws Exception {
        return contextManager.conversations(limit);
    }

    @GetMapping("/conversations/search")
    public java.util.List<ConversationSearchResult> searchAllConversations(
            @RequestParam String query, @RequestParam(defaultValue = "20") int limit) throws Exception {
        try {
            return contextManager.searchAll(query, limit);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @PatchMapping("/conversations/{id}")
    public ConversationInfo renameConversation(@PathVariable String id,
                                                @RequestBody ConversationRenameRequest request) throws Exception {
        if (request == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "conversation title is required");
        try {
            return contextManager.rename(id, request.title());
        } catch (IllegalArgumentException exception) {
            HttpStatus status = exception.getMessage() != null && exception.getMessage().startsWith("unknown conversation:")
                    ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST;
            throw new ResponseStatusException(status, exception.getMessage(), exception);
        }
    }

    @DeleteMapping("/conversations/{id}")
    public void deleteConversation(@PathVariable String id) throws Exception {
        try {
            if (!contextManager.delete(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "unknown conversation: " + id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        }
    }

    @GetMapping("/conversations/{id}/messages")
    public java.util.List<ConversationMessageResponse> replayConversation(@PathVariable String id) throws Exception {
        try {
            java.util.Map<String, String> runsByMessage = new java.util.HashMap<>();
            for (var turn : chatTurnManager.list(id)) {
                if (turn.rootRunId() != null) runsByMessage.put(
                        SessionEventIds.deterministic("chat-user", id + ":" + turn.requestId()), turn.rootRunId());
            }
            return contextManager.replayWithIds(id).stream()
                    .map(item -> conversationMessage(item.message(), runsByMessage.get(item.eventId()))).toList();
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        }
    }

    private static ConversationMessageResponse conversationMessage(ChatMessage message, String runId) {
        return new ConversationMessageResponse(message.role().value(), message.content(), message.reasoningContent(),
                message.toolCallId(), message.toolCalls().stream()
                        .map(call -> new ToolCallResponse(call.id(), call.name(), call.arguments()))
                        .toList(), runId, message.attachments());
    }

    @GetMapping("/conversations/{id}/search")
    public java.util.List<ConversationSearchResult> searchConversation(@PathVariable String id,
                                                                         @RequestParam String query,
                                                                         @RequestParam(defaultValue = "20") int limit)
            throws Exception {
        try {
            return contextManager.search(id, query, limit);
        } catch (IllegalArgumentException exception) {
            HttpStatus status = exception.getMessage() != null
                    && exception.getMessage().startsWith("unknown conversation:")
                    ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST;
            throw new ResponseStatusException(status, exception.getMessage(), exception);
        }
    }

    @PostMapping("/conversations/{id}/fork")
    public java.util.Map<String, String> forkConversation(@PathVariable String id,
                                                           @RequestBody(required = false) ConversationForkRequest request)
            throws Exception {
        try {
            String forkedId = contextManager.fork(id, request == null ? null : request.title());
            return java.util.Map.of("conversationId", forkedId, "sourceConversationId", id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        }
    }

    @GetMapping("/context/providers")
    public java.util.List<String> contextProviders() {
        return contextManager.providerIds();
    }

    @GetMapping("/context/providers/preview")
    public ContextSnapshot contextProviderPreview(@RequestParam(defaultValue = "") String query,
                                                   @RequestParam(required = false) String conversationId,
                                                   @RequestParam(required = false) String modelId,
                                                   @RequestParam(required = false) String agentId,
                                                   @RequestParam(required = false) String mode) {
        return contextManager.collect(new ContextRequest(conversationId, query, modelId, agentId, mode),
                modelTokenizer(modelId, agentId));
    }

    @PostMapping("/conversations/{id}/compact")
    public ContextCompactResponse compactConversation(@PathVariable String id,
                                                      @RequestBody(required = false) ContextCompactRequest request)
            throws Exception {
        String apiKey = request == null ? null : request.apiKey();
        String modelId = request == null ? null : request.modelId();
        try {
            boolean compacted = contextManager.compact(id, chatModel, apiKey, modelId,
                    modelContextWindow(modelId, null), modelTokenizer(modelId, null));
            ContextWindow window = contextManager.window(id, modelContextWindow(modelId, null), modelTokenizer(modelId, null));
            return new ContextCompactResponse(id, compacted, window.messages().size(), window.estimatedTokens(),
                    window.maxTokens(), window.truncated());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @GetMapping("/memories/search")
    public java.util.List<MemoryRecord> searchMemories(@RequestParam String namespace,
                                                       @RequestParam String subjectKey,
                                                       @RequestParam(defaultValue = "") String query,
                                                       @RequestParam(defaultValue = "20") int limit) throws Exception {
        return memoryManager.search(namespace, subjectKey, query, limit);
    }

    @PostMapping("/memories")
    public MemoryRecord createMemory(@RequestBody MemoryRequest request) throws Exception {
        try {
            return memoryManager.save(request.namespace(), request.subjectKey(), request.memoryType(), request.content(),
                    request.metadataJson(), request.importance());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @PatchMapping("/memories/{id}")
    public MemoryRecord updateMemory(@PathVariable long id, @RequestBody MemoryUpdateRequest request) throws Exception {
        if (request == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "memory update must not be null");
        try {
            return memoryManager.update(id, request.memoryType(), request.content(), request.metadataJson(), request.importance());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(exception.getMessage() != null && exception.getMessage().startsWith("unknown memory:")
                    ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @DeleteMapping("/memories/{id}")
    public void deleteMemory(@PathVariable long id) throws Exception {
        memoryManager.delete(id);
    }

    @GetMapping("/runs")
    public java.util.List<Run> runs(@RequestParam(required = false) String conversationId,
                                    @RequestParam(required = false) String planId,
                                    @RequestParam(required = false) String parentRunId) throws Exception {
        return runManager.list().stream()
                .filter(run -> conversationId == null || conversationId.equals(run.conversationId()))
                .filter(run -> planId == null || planId.equals(run.planId()))
                .filter(run -> parentRunId == null || parentRunId.equals(run.parentRunId()))
                .toList();
    }

    @GetMapping("/runs/{id}")
    public Run run(@PathVariable String id) throws Exception {
        Run run = runManager.find(id);
        if (run == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown run: " + id);
        return run;
    }

    @GetMapping("/runs/{id}/events")
    public java.util.List<RunEvent> runEvents(@PathVariable String id) throws Exception {
        if (runManager.find(id) == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown run: " + id);
        return runManager.events(id);
    }

    @GetMapping("/runs/{id}/snapshot")
    public RunSnapshot runSnapshot(@PathVariable String id) {
        try {
            return runSnapshotService.snapshot(id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "failed to load run snapshot", exception);
        }
    }

    @GetMapping(value = "/runs/{id}/events/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter runEventsStream(@PathVariable String id,
                                      @RequestParam(required = false) Long after,
                                      @RequestHeader(value = "Last-Event-ID", required = false) Long lastEventId)
            throws Exception {
        if (runManager.find(id) == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown run: " + id);
        SseEmitter emitter = new SseEmitter(0L);
        java.util.concurrent.atomic.AtomicLong sentVersion = new java.util.concurrent.atomic.AtomicLong();
        Object deliveryLock = new Object();
        synchronized (deliveryLock) {
            var snapshot = runManager.subscribeSnapshot(id, ignored -> {
                synchronized (deliveryLock) {
                    try {
                        for (RunEvent frame : runManager.liveAfter(id, sentVersion.get())) {
                            sentVersion.set(frame.id());
                            send(emitter, "run_event", Map.of("id", frame.id(), "event", frame));
                            if (isTerminalRunEvent(frame.type())) {
                                send(emitter, "done", Map.of("runId", id));
                                emitter.complete();
                                break;
                            }
                        }
                    } catch (RunManager.RunCursorExpiredException exception) {
                        send(emitter, "reset", Map.of("runId", id));
                        emitter.complete();
                    } catch (Exception exception) {
                        emitter.completeWithError(exception);
                    }
                }
            });
            var heartbeat = RUN_HEARTBEATS.scheduleWithFixedDelay(() -> {
                synchronized (deliveryLock) { send(emitter, "heartbeat", Map.of()); }
            }, 10, 10, java.util.concurrent.TimeUnit.SECONDS);
            Runnable cleanup = () -> {
                heartbeat.cancel(false);
                try { snapshot.subscription().close(); }
                catch (Exception ignored) { }
            };
            emitter.onCompletion(cleanup);
            emitter.onTimeout(cleanup);
            emitter.onError(ignored -> cleanup.run());
            sentVersion.set(snapshot.version());
            send(emitter, "run_snapshot", Map.of("events", snapshot.events(), "version", snapshot.version(),
                    "status", snapshot.status().name()));
            if (snapshot.status().terminal()) {
                send(emitter, "done", Map.of("runId", id));
                emitter.complete();
            }
        }
        return emitter;
    }

    private static boolean isTerminalRunEvent(String type) {
        return "run_completed".equals(type) || "run_failed".equals(type) || "run_cancelled".equals(type);
    }

    @GetMapping("/runs/{id}/tree")
    public java.util.List<Run> runTree(@PathVariable String id) throws Exception {
        if (runManager.find(id) == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown run: " + id);
        java.util.List<Run> all = runManager.list();
        java.util.Map<String, Run> byId = all.stream().collect(java.util.stream.Collectors.toMap(Run::id, run -> run));
        return all.stream().filter(run -> isDescendant(run, id, byId)).toList();
    }

    @PostMapping("/runs/{id}/cancel")
    public Run cancelRun(@PathVariable String id) throws Exception {
        Run run = runManager.find(id);
        if (run == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown run: " + id);
        if (run.kind() == io.github.git13166956007.aster.run.RunKind.PLAN && run.planId() != null) {
            planExecutor.cancel(run.planId());
        } else {
            agentLoop.cancel(id);
            agentLoop.cancelPendingApproval(id);
            subAgentRunner.releaseCompletedReservations();
            if (!run.status().terminal() && runManager.find(id) != null
                    && !runManager.find(id).status().terminal()) runManager.cancel(id);
        }
        return runManager.find(id);
    }

    @PostMapping("/runs/{id}/steer")
    public Map<String, Object> steerRun(@PathVariable String id, @RequestBody Map<String, String> request) throws Exception {
        String message = request == null ? null : request.get("message");
        if (message == null || message.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message must not be blank");
        }
        Run run = runManager.find(id);
        if (run == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown run: " + id);
        boolean accepted = agentLoop.steer(id, message.trim());
        if (!accepted) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "run is not in a steerable state: " + id);
        }
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("runId", id);
        result.put("accepted", true);
        result.put("state", agentLoop.runState(id).name());
        return result;
    }

    @GetMapping("/runs/{id}/turns")
    public Map<String, Object> runTurns(@PathVariable String id) {
        java.util.List<io.github.git13166956007.aster.agent.AgentTurn> turns = agentLoop.runTurnHistory(id);
        if (turns.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no turns recorded for run: " + id);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("runId", id);
        result.put("totalTurns", turns.size());
        java.util.List<Map<String, Object>> turnList = new java.util.ArrayList<>();
        for (io.github.git13166956007.aster.agent.AgentTurn t : turns) {
            Map<String, Object> tm = new LinkedHashMap<>();
            tm.put("turnNumber", t.turnNumber());
            tm.put("status", t.status().name());
            tm.put("attempts", t.attempts().size());
            tm.put("steps", t.steps().size());
            turnList.add(tm);
        }
        result.put("turns", turnList);
        return result;
    }

    @GetMapping("/runs/{id}/state")
    public Map<String, Object> runState(@PathVariable String id) {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("runId", id);
        result.put("state", agentLoop.runState(id).name());
        return result;
    }

    @GetMapping("/runs/{id}/approval/pending")
    public io.github.git13166956007.aster.agent.PendingToolApproval pendingApproval(
            @PathVariable String id) throws Exception {
        Run run = runManager.find(id);
        if (run == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown run: " + id);
        io.github.git13166956007.aster.agent.PendingToolApproval approval = agentLoop.pendingApproval(id);
        if (approval == null) throw new ResponseStatusException(HttpStatus.CONFLICT, "run is not awaiting approval: " + id);
        return approval;
    }

    @PostMapping("/runs/{id}/approval")
    public ChatResponse approveRun(@PathVariable String id, @RequestBody ApprovalRequest request) throws Exception {
        if (request == null || request.approved() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "approved must be provided");
        }
        Run run = runManager.find(id);
        if (run == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown run: " + id);
        if (run.status() != io.github.git13166956007.aster.run.RunStatus.WAITING_APPROVAL) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "run is not awaiting approval: " + id);
        }
        try {
            AgentRunResult result = run.planId() == null
                    ? agentLoop.resumeApproval(id, request.approved(), request.apiKey())
                    : planExecutor.resumeApproval(id, request.approved(), request.apiKey());
            appendConversationMessages(run.conversationId(), result);
            subAgentSessionManager.onApprovalResult(result);
            subAgentRunner.releaseCompletedReservations();
            return new ChatResponse(run.conversationId(), result.answer(), result.trace(), result.turns(),
                    result.runId(), result.pendingApproval());
        } catch (IllegalArgumentException exception) {
            subAgentSessionManager.onApprovalFailure(id);
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        } catch (IllegalStateException exception) {
            subAgentSessionManager.onApprovalFailure(id);
            throw new ResponseStatusException(HttpStatus.CONFLICT, exception.getMessage(), exception);
        } catch (Exception exception) {
            subAgentSessionManager.onApprovalFailure(id);
            throw exception;
        }
    }

    @PostMapping(value = "/runs/{id}/approval/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> streamApproval(@PathVariable String id, @RequestBody ApprovalRequest request)
            throws Exception {
        if (request == null || request.approved() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "approved must be provided");
        }
        Run run = runManager.find(id);
        if (run == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown run: " + id);
        if (run.status() != io.github.git13166956007.aster.run.RunStatus.WAITING_APPROVAL) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "run is not awaiting approval: " + id);
        }

        SseEmitter emitter = new SseEmitter(0L);
        emitter.onTimeout(emitter::complete);
        io.github.git13166956007.aster.security.Principal principal =
                io.github.git13166956007.aster.security.SecurityContext.get();
        String tenant = io.github.git13166956007.aster.security.TenantContext.get();
        send(emitter, "ready", Map.of("status", "connected", "runId", id));
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            if (principal != null) io.github.git13166956007.aster.security.SecurityContext.set(principal);
            else io.github.git13166956007.aster.security.TenantContext.set(tenant);
            try {
                AgentStreamListener listener = new AgentStreamListener() {
                    @Override public void onText(String delta) { sendText(emitter, "delta", delta); }
                    @Override public void onReasoning(String delta) { sendText(emitter, "reasoning_delta", delta); }
                    @Override public void onToolCall(ToolCall call) {
                        Map<String, Object> data = new LinkedHashMap<String, Object>();
                        data.put("id", call.id());
                        data.put("name", call.name());
                        data.put("arguments", call.arguments());
                        send(emitter, "tool_call", data);
                    }
                    @Override public void onToolResult(io.github.git13166956007.aster.agent.AgentTraceEvent result) {
                        send(emitter, "tool_result", result);
                    }
                };
                AgentRunResult result = run.planId() == null
                        ? agentLoop.resumeApprovalStreaming(id, request.approved(), request.apiKey(), listener)
                        : planExecutor.resumeApproval(id, request.approved(), request.apiKey());
                appendConversationMessages(run.conversationId(), result);
                subAgentSessionManager.onApprovalResult(result);
                subAgentRunner.releaseCompletedReservations();
                if (result.pendingApproval() != null) {
                    send(emitter, "approval_required", result.pendingApproval());
                }
                send(emitter, "done", new StreamResponse(run.conversationId(), result.answer(), result.trace(),
                        result.turns(), result.runId(), result.pendingApproval()));
                emitter.complete();
            } catch (Exception exception) {
                try {
                    subAgentSessionManager.onApprovalFailure(id);
                } catch (Exception ignored) {
                }
                send(emitter, "error", new ErrorResponse(exception.getMessage()));
                emitter.complete();
            } finally {
                io.github.git13166956007.aster.security.SecurityContext.clear();
            }
        });
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .header("Cache-Control", "no-cache, no-transform")
                .header("X-Accel-Buffering", "no")
                .body(emitter);
    }

    @GetMapping("/plans")
    public java.util.List<Plan> plans() {
        return planRegistry.list();
    }

    @GetMapping("/plans/{id}")
    public Plan plan(@PathVariable String id) {
        Plan plan = planRegistry.find(id);
        if (plan == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown plan: " + id);
        return plan;
    }

    @PatchMapping("/plans/{id}")
    public Plan editPlan(@PathVariable String id, @RequestBody PlanDraftEdit request) {
        if (request == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "plan is required");
        try {
            var edits = request.steps() == null ? null : request.steps().stream()
                    .map(step -> new io.github.git13166956007.aster.plan.PlanRegistry.DraftStepEdit(
                            step.id(), step.title(), step.instruction())).toList();
            return planRegistry.editDraft(id, request.title(), request.goal(), edits);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, exception.getMessage(), exception);
        }
    }

    @PostMapping("/plans")
    public Plan createPlan(@RequestBody PlanRequest request) {
        if (request == null || request.steps() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "title, goal and steps are required");
        }
        try {
            java.util.List<io.github.git13166956007.aster.plan.PlanRegistry.PlanStepInput> steps = request.steps().stream()
                    .map(step -> new io.github.git13166956007.aster.plan.PlanRegistry.PlanStepInput(
                            step.title(), step.instruction(), step.maxAttempts(), step.subAgentId(), step.dependsOn()))
                    .toList();
            return planRegistry.create(request.title(), request.goal(), request.agentId(), request.modelId(),
                    request.approvalRequired() == null || request.approvalRequired(),
                    request.maxConcurrency() == null ? 1 : request.maxConcurrency(), steps);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @PostMapping("/plans/adaptive")
    public Plan createAdaptivePlan(@RequestBody AdaptivePlanRequest request) throws Exception {
        if (request == null || request.prompt() == null || request.prompt().trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "prompt must not be blank");
        }
        try {
            return adaptivePlanService.create(request.prompt(), request.apiKey(), request.agentId(), request.modelId(),
                    request.approvalRequired() == null || request.approvalRequired(), request.maxSteps(), request.maxConcurrency(),
                    Boolean.TRUE.equals(request.allowDynamicSubAgents()));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @PostMapping(value = "/plans/adaptive/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamAdaptivePlan(@RequestBody AdaptivePlanRequest request) {
        if (request == null || request.prompt() == null || request.prompt().trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "prompt must not be blank");
        }
        SseEmitter emitter = new SseEmitter(180_000L);
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            String tenant = io.github.git13166956007.aster.security.TenantContext.get();
            io.github.git13166956007.aster.security.TenantContext.set(tenant);
            try {
                send(emitter, "planning_started", Map.of("status", "started"));
                Plan plan = adaptivePlanService.create(request.prompt(), request.apiKey(), request.agentId(), request.modelId(),
                        request.approvalRequired() == null || request.approvalRequired(), request.maxSteps(),
                        request.maxConcurrency(), Boolean.TRUE.equals(request.allowDynamicSubAgents()),
                        new AgentStreamListener() {
                            @Override
                            public void onText(String delta) {
                                send(emitter, "planning_delta", delta);
                            }

                            @Override
                            public void onReasoning(String delta) {
                                send(emitter, "planning_reasoning_delta", delta);
                            }

                            @Override
                            public void onToolCall(ToolCall call) {
                            }

                            @Override
                            public void onToolResult(io.github.git13166956007.aster.agent.AgentTraceEvent result) {
                            }
                        });
                send(emitter, "plan_created", plan);
                send(emitter, "done", plan);
                emitter.complete();
            } catch (Exception exception) {
                send(emitter, "error", new ErrorResponse(exception.getMessage()));
                emitter.complete();
            }
        });
        return emitter;
    }

    @PostMapping("/plans/{id}/approve")
    public Plan approvePlan(@PathVariable String id) {
        try {
            return planRegistry.approve(id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, exception.getMessage(), exception);
        }
    }

    @PostMapping("/plans/{id}/execute")
    public Plan executePlan(@PathVariable String id, @RequestBody(required = false) PlanExecuteRequest request) {
        try {
            return planExecutor.execute(id, request == null ? null : request.apiKey());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, exception.getMessage(), exception);
        }
    }

    @PostMapping("/plans/{id}/cancel")
    public Plan cancelPlan(@PathVariable String id) {
        try {
            return planExecutor.cancel(id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        }
    }

    @DeleteMapping("/plans/{id}")
    public void deletePlan(@PathVariable String id) {
        if (!planRegistry.delete(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown plan: " + id);
    }

    @PostMapping("/chat")
    public ChatResponse chat(@RequestBody ChatRequest request) throws Exception {
        if (request == null || request.message() == null || request.message().trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message must not be blank");
        }
        AgentMode mode = requestedMode(request.mode());
        ApprovalMode approvalMode = requestedApprovalMode(request.permissionMode());
        String reasoningEffort = requestedReasoningEffort(request.reasoningEffort());
        ChatTurnManager.ClaimResult turn = null;
        try {
            String conversationId = contextManager.open(request.conversationId(), request.message());
            var files = attachmentService.resolve(conversationId, request.attachmentIds());
            turn = claimTurn(conversationId, request);
            if (turn != null && turn.duplicate()) return duplicateChatResponse(turn);
            compactConversationIfNeeded(conversationId, request);
            java.util.List<ChatMessage> history = contextManager.history(conversationId,
                    modelContextWindow(request.modelId(), request.agentId()),
                    modelTokenizer(request.modelId(), request.agentId()));
            appendUserMessage(conversationId, request, files);
            AgentRunResult result = agentLoop.runDetailed(request.message(), request.apiKey(), history, request.modelId(),
                    request.agentId(), mode, "conversation", conversationId,
                    chatRunContext(conversationId, request, turn == null ? null : turn.turn().rootRunId()).withAttachments(files),
                    approvalMode, reasoningEffort);
            if (turn != null) {
                chatTurnManager.updateRootRun(turn.turn().id(), result.runId(),
                        result.pendingApproval() == null ? "COMPLETED" : "WAITING_APPROVAL");
            }
            appendConversationMessages(conversationId, result);
            if (result.pendingApproval() == null) {
                extractMemories(conversationId, request, result.answer());
            }
            return new ChatResponse(conversationId, result.answer(), result.trace(), result.turns(), result.runId(),
                    result.pendingApproval());
        } catch (Exception exception) {
            if (turn != null && !turn.duplicate()) {
                try { chatTurnManager.updateRootRun(turn.turn().id(), turn.turn().rootRunId(), "FAILED"); }
                catch (Exception updateFailure) { exception.addSuppressed(updateFailure); }
            }
            if (exception instanceof ResponseStatusException statusException) throw statusException;
            if (exception instanceof IllegalArgumentException) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
            if (exception instanceof ChatTurnManager.RequestConflictException) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, exception.getMessage(), exception);
            }
            if (exception instanceof ModelQuotaException quotaException) {
                throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED,
                        quotaException.getMessage(), quotaException);
            }
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, exception.getMessage(), exception);
        }
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> stream(@RequestBody ChatRequest request) {
        if (request == null || request.message() == null || request.message().trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message must not be blank");
        }

        String conversationId;
        java.util.List<ChatMessage> history;
        java.util.List<io.github.git13166956007.aster.attachment.ChatAttachment> files;
        ChatTurnManager.ClaimResult turn = null;
        AgentMode mode = requestedMode(request.mode());
        ApprovalMode approvalMode = requestedApprovalMode(request.permissionMode());
        String reasoningEffort = requestedReasoningEffort(request.reasoningEffort());
        try {
            conversationId = contextManager.open(request.conversationId(), request.message());
            files = attachmentService.resolve(conversationId, request.attachmentIds());
            turn = claimTurn(conversationId, request);
            if (turn != null && turn.duplicate()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "chat request was already accepted: " + request.requestId());
            }
            compactConversationIfNeeded(conversationId, request);
            history = contextManager.history(conversationId,
                    modelContextWindow(request.modelId(), request.agentId()),
                    modelTokenizer(request.modelId(), request.agentId()));
            appendUserMessage(conversationId, request, files);
        } catch (Exception exception) {
            if (turn != null && !turn.duplicate()) {
                try { chatTurnManager.updateRootRun(turn.turn().id(), turn.turn().rootRunId(), "FAILED"); }
                catch (Exception updateFailure) { exception.addSuppressed(updateFailure); }
            }
            if (exception instanceof ResponseStatusException statusException) throw statusException;
            if (exception instanceof IllegalArgumentException) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
            if (exception instanceof ChatTurnManager.RequestConflictException) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, exception.getMessage(), exception);
            }
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, exception.getMessage(), exception);
        }

        SseEmitter emitter = new SseEmitter(180_000L);
        emitter.onTimeout(emitter::complete);
        String tenant = io.github.git13166956007.aster.security.TenantContext.get();
        var principal = io.github.git13166956007.aster.security.SecurityContext.get();
        String finalConversationId = conversationId;
        String turnId = turn == null ? null : turn.turn().id();
        String claimedRunId = turn == null ? null : turn.turn().rootRunId();
        java.util.List<ChatMessage> finalHistory = history;
        send(emitter, "ready", Map.of("status", "connected", "conversationId", finalConversationId));
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            if (principal != null) io.github.git13166956007.aster.security.SecurityContext.set(principal);
            else io.github.git13166956007.aster.security.TenantContext.set(tenant);
            try {
                AgentRunResult result = agentLoop.runStreaming(request.message(), request.apiKey(), finalHistory,
                        request.modelId(), request.agentId(), mode, "conversation", finalConversationId,
                        chatRunContext(finalConversationId, request, claimedRunId).withAttachments(files),
                        approvalMode, reasoningEffort,
                        new AgentStreamListener() {
                    @Override
                    public void onText(String delta) {
                        sendText(emitter, "delta", delta);
                    }

                    @Override
                    public void onReasoning(String delta) {
                        sendText(emitter, "reasoning_delta", delta);
                    }

                    @Override
                    public void onToolCall(ToolCall call) {
                        Map<String, Object> data = new LinkedHashMap<String, Object>();
                        data.put("id", call.id());
                        data.put("name", call.name());
                        data.put("arguments", call.arguments());
                        send(emitter, "tool_call", data);
                    }

                    @Override
                    public void onToolResult(io.github.git13166956007.aster.agent.AgentTraceEvent result) {
                        send(emitter, "tool_result", result);
                    }
                });
                if (turnId != null) {
                    chatTurnManager.updateRootRun(turnId, result.runId(),
                            result.pendingApproval() == null ? "COMPLETED" : "WAITING_APPROVAL");
                }
                appendConversationMessages(finalConversationId, result);
                if (result.pendingApproval() != null) {
                    send(emitter, "approval_required", result.pendingApproval());
                } else {
                    extractMemories(finalConversationId, request, result.answer());
                }
                send(emitter, "done", new StreamResponse(finalConversationId, result.answer(), result.trace(), result.turns(),
                        result.runId(), result.pendingApproval()));
                emitter.complete();
            } catch (Exception exception) {
                if (turnId != null) {
                    try {
                        chatTurnManager.updateRootRun(turnId, claimedRunId, "FAILED");
                    } catch (Exception updateFailure) {
                        exception.addSuppressed(updateFailure);
                    }
                }
                org.slf4j.LoggerFactory.getLogger(AsterController.class)
                        .error("Chat stream failed for run {}", claimedRunId, exception);
                send(emitter, "error", new ErrorResponse(
                        io.github.git13166956007.aster.agent.FailureMessage.describe(exception)));
                emitter.complete();
            } finally {
                io.github.git13166956007.aster.security.SecurityContext.clear();
            }
        });
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .header("Cache-Control", "no-cache, no-transform")
                .header("X-Accel-Buffering", "no")
                .body(emitter);
    }

    private static void send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data));
        } catch (Exception ignored) {
            emitter.completeWithError(ignored);
        }
    }

    /**
     * Stream text as a JSON string so SSE field whitespace and token-leading spaces cannot be
     * confused. A raw text delta beginning with a space is otherwise indistinguishable from
     * the optional whitespace after the SSE {@code data:} field separator.
     */
    private void sendText(SseEmitter emitter, String event, String text) {
        try {
            send(emitter, event, objectMapper.writeValueAsString(text == null ? "" : text));
        } catch (Exception exception) {
            emitter.completeWithError(exception);
        }
    }

    private void appendConversationMessages(String conversationId, AgentRunResult result) throws Exception {
        if (conversationId == null || result == null) return;
        for (int index = 0; index < result.conversationMessages().size(); index++) {
            ChatMessage message = result.conversationMessages().get(index);
            contextManager.appendRunMessage(conversationId, result.runId(), index, message);
        }
    }

    private void appendUserMessage(String conversationId, ChatRequest request,
            java.util.List<io.github.git13166956007.aster.attachment.ChatAttachment> files) throws Exception {
        String requestId = request.requestId();
        if (requestId == null || requestId.isBlank()) {
            contextManager.append(conversationId, ChatMessage.user(request.message(), files));
            return;
        }
        contextManager.append(conversationId,
                SessionEventIds.deterministic("chat-user", conversationId + ":" + requestId.trim()),
                ChatMessage.user(request.message(), files));
    }

    private ChatTurnManager.ClaimResult claimTurn(String conversationId, ChatRequest request) {
        String requestId = request.requestId();
        if (requestId == null || requestId.isBlank()) return null;
        String runId = java.util.UUID.randomUUID().toString();
        try {
            runId = java.util.UUID.fromString(requestId.trim()).toString();
        } catch (IllegalArgumentException ignored) {
            // Non-UUID request IDs have an independently generated root run ID.
        }
        return chatTurnManager.claim(conversationId, requestId.trim(),
                chatRequestHash(request), runId);
    }

    private ChatResponse duplicateChatResponse(ChatTurnManager.ClaimResult claim) throws Exception {
        String runId = claim.turn().rootRunId();
        Run run = runId == null ? null : runManager.find(runId);
        if (run == null || !run.status().terminal()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "chat request is already running: " + claim.turn().rootRunId());
        }
        if (run.status() != io.github.git13166956007.aster.run.RunStatus.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "chat request already ended: " + run.status().value());
        }
        return new ChatResponse(run.conversationId(), run.output(), java.util.List.of(), 0,
                run.id(), null);
    }

    private static String chatRequestHash(ChatRequest request) {
        try {
            String canonical = String.join("\u001f",
                    structuredRequestPart(request.message()),
                    structuredRequestPart(request.modelId()),
                    structuredRequestPart(request.agentId()),
                    structuredRequestPart(request.mode()),
                    structuredRequestPart(request.permissionMode()),
                    structuredRequestPart(request.reasoningEffort()),
                    structuredRequestPart(String.join(",", request.attachmentIds())));
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte value : digest) hex.append(String.format("%02x", value));
            return hex.toString();
        } catch (Exception exception) {
            throw new IllegalStateException("failed to hash chat request", exception);
        }
    }

    private static String structuredRequestPart(String value) {
        if (value == null) return "-1:";
        return value.length() + ":" + value;
    }

    private static io.github.git13166956007.aster.agent.AgentRunContext chatRunContext(
            String conversationId, ChatRequest request, String runId) {
        var context = io.github.git13166956007.aster.agent.AgentRunContext.chat(conversationId, request.agentId());
        return runId == null ? context : context.withRequestedRunId(runId);
    }

    private static AgentMode requestedMode(String value) {
        try {
            return value == null || value.trim().isEmpty() ? null : AgentMode.parse(value);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    private static ApprovalMode requestedApprovalMode(String value) {
        try {
            return ApprovalMode.parse(value);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    private static String requestedReasoningEffort(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim().toLowerCase(java.util.Locale.ROOT);
        if (!java.util.Set.of("none", "minimal", "low", "medium", "high", "xhigh", "max").contains(normalized)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unsupported reasoning effort: " + value);
        }
        return normalized;
    }

    private int modelContextWindow(String modelId, String agentId) {
        String selectedModelId = modelId;
        if ((selectedModelId == null || selectedModelId.isBlank()) && agentId != null && !agentId.isBlank()) {
            AgentProfile profile = agentProfileRegistry.find(agentId);
            if (profile != null) selectedModelId = profile.modelId();
        }
        return modelRegistry.resolve(selectedModelId).contextWindow();
    }

    private io.github.git13166956007.aster.model.ModelTokenizer modelTokenizer(String modelId, String agentId) {
        String selectedModelId = modelId;
        if ((selectedModelId == null || selectedModelId.isBlank()) && agentId != null && !agentId.isBlank()) {
            AgentProfile profile = agentProfileRegistry.find(agentId);
            if (profile != null) selectedModelId = profile.modelId();
        }
        return modelRegistry.tokenizer(selectedModelId);
    }

    private void compactConversationIfNeeded(String conversationId, ChatRequest request) {
        try {
            contextManager.compact(conversationId, chatModel, request.apiKey(), request.modelId(),
                    modelContextWindow(request.modelId(), request.agentId()),
                    modelTokenizer(request.modelId(), request.agentId()));
        } catch (Exception ignored) {
            // Context compaction is best effort; truncation remains the fallback when the model is unavailable.
        }
    }

    private void extractMemories(String conversationId, ChatRequest request, String answer) {
        if (!memoryAutoExtractEnabled) return;
        try {
            memoryManager.extractAndSave(chatModel, request.apiKey(), request.modelId(),
                    "conversation", conversationId, request.message(), answer, memoryAutoExtractMaxRecords);
        } catch (Exception ignored) {
            // Memory extraction is best effort and must not change the chat result.
        }
    }

    private static boolean isDescendant(Run run, String rootId, java.util.Map<String, Run> byId) {
        java.util.Set<String> visited = new java.util.HashSet<String>();
        String current = run.id();
        while (current != null && visited.add(current)) {
            if (rootId.equals(current)) return true;
            Run candidate = byId.get(current);
            current = candidate == null ? null : candidate.parentRunId();
        }
        return false;
    }

    @ExceptionHandler(ModelConfigurationException.class)
    public ResponseEntity<ErrorResponse> modelConfigurationError(ModelConfigurationException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ErrorResponse(exception.getMessage()));
    }

    @ExceptionHandler(ModelQuotaException.class)
    public ResponseEntity<ErrorResponse> modelQuotaError(ModelQuotaException exception) {
        return ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED)
                .body(new ErrorResponse(exception.getMessage()));
    }

    public record ChatRequest(String message, String apiKey, String conversationId, String modelId,
                              String agentId, String mode, String requestId, String permissionMode, String reasoningEffort,
                              java.util.List<String> attachmentIds) {
        public ChatRequest {
            attachmentIds = attachmentIds == null ? java.util.List.of() : java.util.List.copyOf(attachmentIds);
            if ((message == null || message.isBlank()) && !attachmentIds.isEmpty()) message = "请查看这些附件。";
        }
        public ChatRequest(String message, String apiKey, String conversationId, String modelId,
                           String agentId, String mode, String requestId, String permissionMode, String reasoningEffort) {
            this(message, apiKey, conversationId, modelId, agentId, mode, requestId, permissionMode, reasoningEffort, null);
        }
        public ChatRequest(String message, String apiKey, String conversationId, String modelId,
                           String agentId, String mode, String requestId, String permissionMode) {
            this(message, apiKey, conversationId, modelId, agentId, mode, requestId, permissionMode, null);
        }
        public ChatRequest(String message, String apiKey, String conversationId, String modelId,
                           String agentId, String mode) {
            this(message, apiKey, conversationId, modelId, agentId, mode, null, null, null);
        }

        public ChatRequest(String message, String apiKey, String conversationId, String modelId,
                           String agentId, String mode, String requestId) {
            this(message, apiKey, conversationId, modelId, agentId, mode, requestId, null, null);
        }
    }

    public record ToolUpdateRequest(String description, tools.jackson.databind.JsonNode parameters,
                                    String result, Boolean enabled, Boolean approvalRequired) {
    }

    public record SkillUpdateRequest(Boolean enabled) {
    }

    public record SkillCreateRequest(String id, String name, String version, String description,
                                     String content, Boolean enabled) {
    }

    public record ModelRequest(String name, String provider, String baseUrl, String model, String apiKey,
                               String proxyHost, Integer proxyPort, Boolean enabled, Boolean active,
                               Boolean supportsTools, Boolean supportsStreaming, Boolean supportsVision,
                               Integer contextWindow, Double temperature, Double topP, Integer maxTokens,
                               Double frequencyPenalty, Double presencePenalty, Integer timeoutSeconds,
                               String requestOptionsJson, String fallbackModelId, String failoverPolicy,
                               Double inputPricePerMillionTokens, Double outputPricePerMillionTokens) {
    }

    public record ModelCatalogRequest(String provider, String baseUrl, String apiKey, String proxyHost,
                                      Integer proxyPort, Integer timeoutSeconds) {
    }

    public record ModelCatalogKeyRequest(String apiKey) {
    }

    public record ModelTestRequest(String apiKey, String prompt) {
    }

    public record ModelTestResponse(String modelId, boolean ok, String message, String content) {
    }

    public record WorkspaceRequest(String name, String directory, Boolean enabled, Boolean active,
                                   Boolean writeEnabled, Long maxReadBytes, Long maxWriteBytes,
                                   Integer maxProcessTimeoutSeconds, Long maxProcessOutputBytes,
                                   java.util.Set<String> allowedCommands) {
    }

    public record ResourceSubscriptionRequest(String uri) {
    }

    public record ConversationForkRequest(String title) {
    }

    public record ConversationRenameRequest(String title) {
    }

    public record AgentProfileRequest(String name, String mode, String modelId, String systemPrompt,
                                      Integer maxTurns, Boolean enabled, Boolean active, Integer maxToolCalls,
                                      Integer timeoutSeconds, Integer maxDepth,
                                      java.util.List<String> allowedToolNames, java.util.List<String> skillIds,
                                      java.util.Map<String, String> permissions) {
    }

    public record SubAgentProfileRequest(String name, String mode, String modelId, String systemPrompt,
                                         Integer maxTurns, java.util.List<String> allowedToolNames,
                                         java.util.List<String> skillIds, Boolean enabled, Integer maxToolCalls,
                                         Integer timeoutSeconds, Integer maxDepth, Integer priority, Double costWeight,
                                         Integer maxConcurrentRuns, java.util.List<String> capabilityTags,
                                         java.util.Map<String, String> permissions) {
    }

    public record SubAgentRunRequest(String prompt, String apiKey) {
    }

    public record PlanRequest(String title, String goal, String agentId, String modelId,
                               Boolean approvalRequired, Integer maxConcurrency, java.util.List<PlanStepRequest> steps) {
    }

    public record PlanDraftEdit(String title, String goal, java.util.List<PlanDraftStepEdit> steps) { }
    public record PlanDraftStepEdit(String id, String title, String instruction) { }

    public record PlanStepRequest(String title, String instruction, Integer maxAttempts, String subAgentId,
                                  java.util.List<Integer> dependsOn) {
    }

    public record PlanExecuteRequest(String apiKey) {
    }

    public record AdaptivePlanRequest(String prompt, String apiKey, String agentId, String modelId,
                                      Boolean approvalRequired, Integer maxSteps, Integer maxConcurrency,
                                      Boolean allowDynamicSubAgents) {
    }

    public record MemoryRequest(String namespace, String subjectKey, String memoryType, String content,
                                String metadataJson, Double importance) {
    }

    public record MemoryUpdateRequest(String memoryType, String content, String metadataJson, Double importance) {
    }

    public record ToolCreateRequest(String name, String description, tools.jackson.databind.JsonNode parameters,
                                    String result, Boolean approvalRequired) {
    }

    public record McpServerRequest(String name, String transport, String endpoint, String command,
                                   java.util.List<String> arguments, Boolean enabled, String credentialRef,
                                   Map<String, String> headers, Map<String, String> environment,
                                   Boolean approvalRequired) {
    }

    public record ChatResponse(String conversationId, String message,
                               java.util.List<io.github.git13166956007.aster.agent.AgentTraceEvent> trace,
                               int turns, String runId,
                               io.github.git13166956007.aster.agent.PendingToolApproval pendingApproval) {
    }

    public record ConversationMessageResponse(String role, String content, String reasoningContent,
                                              String toolCallId, java.util.List<ToolCallResponse> toolCalls,
                                              String runId, java.util.List<io.github.git13166956007.aster.attachment.ChatAttachment> attachments) {
    }

    public record ToolCallResponse(String id, String name, tools.jackson.databind.JsonNode arguments) {
    }

    public record StreamResponse(String conversationId, String answer,
                                 java.util.List<io.github.git13166956007.aster.agent.AgentTraceEvent> trace,
                                 int turns, String runId,
                                 io.github.git13166956007.aster.agent.PendingToolApproval pendingApproval) {
    }

    public record ApprovalRequest(Boolean approved, String apiKey) {
        public ApprovalRequest(Boolean approved) {
            this(approved, null);
        }
    }

    // ── Team API ──────────────────────────────────────────────────────

    @PostMapping("/teams")
    public TeamDefinition createTeam(@RequestBody TeamCreateRequest request) {
        if (request == null || request.name() == null || request.name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "team name is required");
        }
        return teamManager.createTeam(
                request.name().trim(),
                request.description() == null ? "" : request.description(),
                request.goal() == null ? "" : request.goal(),
                request.memberProfileIds() == null ? List.of() : request.memberProfileIds(),
                request.allowedToolNames() == null ? Set.of() : request.allowedToolNames(),
                request.skillIds() == null ? Set.of() : request.skillIds(),
                request.maxConcurrentTasks() == null ? 4 : Math.max(1, Math.min(16, request.maxConcurrentTasks())));
    }

    @GetMapping("/teams")
    public java.util.List<TeamDefinition> listTeams() {
        return teamManager.listAll();
    }

    @GetMapping("/teams/{teamId}")
    public Map<String, Object> teamStatus(@PathVariable String teamId) {
        return teamManager.status(teamId);
    }

    @PostMapping("/teams/{teamId}/tasks")
    public TeamTask createTeamTask(@PathVariable String teamId, @RequestBody TeamTaskRequest request) {
        if (request == null || request.title() == null || request.title().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "task title is required");
        }
        return teamManager.board(teamId).createTask(
                request.title().trim(),
                request.description() == null ? "" : request.description(),
                request.priority() == null ? 50 : Math.max(0, Math.min(100, request.priority())),
                request.dependsOnTaskId());
    }

    @GetMapping("/teams/{teamId}/tasks")
    public java.util.List<TeamTask> listTeamTasks(@PathVariable String teamId) {
        return teamManager.board(teamId).allTasks();
    }

    @PostMapping("/teams/{teamId}/tasks/claim")
    public Map<String, Object> claimTask(@PathVariable String teamId, @RequestBody Map<String, String> body) {
        String memberId = body.getOrDefault("memberId", "default-member");
        var claimed = teamManager.board(teamId).claimNext(memberId);
        if (claimed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no claimable tasks available");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("task", claimed.get());
        result.put("claimed", true);
        return result;
    }

    @PostMapping("/teams/{teamId}/tasks/{taskId}/complete")
    public TeamTask completeTask(@PathVariable String teamId, @PathVariable String taskId,
                                  @RequestBody Map<String, String> body) {
        return teamManager.board(teamId).completeTask(taskId, body.getOrDefault("result", ""));
    }

    @PostMapping("/teams/{teamId}/tasks/{taskId}/fail")
    public TeamTask failTask(@PathVariable String teamId, @PathVariable String taskId,
                              @RequestBody Map<String, String> body) {
        return teamManager.board(teamId).failTask(taskId, body.getOrDefault("reason", "unknown failure"));
    }

    @PostMapping("/teams/{teamId}/messages")
    public Map<String, Object> sendTeamMessage(@PathVariable String teamId, @RequestBody Map<String, String> body) {
        String from = body.getOrDefault("from", "system");
        String to = body.getOrDefault("to", "team:" + teamId);
        String subject = body.getOrDefault("subject", "");
        String content = body.getOrDefault("content", "");
        teamManager.sendMessage(teamId, from, to, subject, content);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sent", true);
        result.put("to", to);
        return result;
    }

    @PostMapping("/teams/{teamId}/messages/drain")
    public java.util.List<TeamMailbox.Message> drainMessages(@PathVariable String teamId,
                                                               @RequestBody Map<String, String> body) {
        String profileId = body.getOrDefault("profileId", "default-member");
        int max = Integer.parseInt(body.getOrDefault("max", "10"));
        return teamManager.drainMessages(teamId, profileId, Math.max(1, Math.min(100, max)));
    }

    public record TeamCreateRequest(String name, String description, String goal,
                                     java.util.List<String> memberProfileIds,
                                     java.util.Set<String> allowedToolNames,
                                     java.util.Set<String> skillIds,
                                     Integer maxConcurrentTasks) {}

    public record TeamTaskRequest(String title, String description, Integer priority,
                                   String dependsOnTaskId) {}

    public record ErrorResponse(String error) {
    }

    public record ContextResponse(String conversationId, int messageCount, int estimatedTokens,
                                  int maxTokens, boolean truncated) {
    }

    public record ContextCompactRequest(String apiKey, String modelId) {
    }

    public record ContextCompactResponse(String conversationId, boolean compacted, int messageCount,
                                         int estimatedTokens, int maxTokens, boolean truncated) {
    }
}
