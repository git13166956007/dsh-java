package io.github.git13166956007.aster.agent;

import io.github.git13166956007.aster.tool.ToolRegistry;
import io.github.git13166956007.aster.tool.ToolApprovalRequiredException;
import io.github.git13166956007.aster.skill.SkillRegistry;
import io.github.git13166956007.aster.memory.MemoryManager;
import io.github.git13166956007.aster.run.Run;
import io.github.git13166956007.aster.run.RunManager;
import io.github.git13166956007.aster.run.RunSpec;
import io.github.git13166956007.aster.context.ContextManager;
import io.github.git13166956007.aster.context.ContextRequest;
import io.github.git13166956007.aster.context.ContextSnapshot;
import io.github.git13166956007.aster.core.profile.ProfilePatch;
import io.github.git13166956007.aster.core.profile.RuntimeProfile;
import io.github.git13166956007.aster.core.scope.Scope;
import io.github.git13166956007.aster.event.EventBus;
import io.github.git13166956007.aster.plugin.AsterServices;
import io.github.git13166956007.aster.plugin.PluginLease;
import io.github.git13166956007.aster.service.ServiceKey;
import io.github.git13166956007.aster.security.PermissionPolicyEngine;
import io.github.git13166956007.aster.security.SecurityContext;
import io.github.git13166956007.aster.security.PolicyDecision;
import io.github.git13166956007.aster.security.PolicyEngine;
import io.github.git13166956007.aster.security.PolicyRequest;
import io.github.git13166956007.aster.security.ApprovalMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import io.github.git13166956007.aster.tool.ToolDefinition;
import io.github.git13166956007.aster.tool.ToolExecutionContext;
import io.github.git13166956007.aster.observability.RunMetrics;

public final class AgentLoop implements AutoCloseable {
    private static final String DELEGATE_TOOL = "delegate_to_subagent";
    private static final int MIN_PLANNING_TURNS = 24;
    private final ObjectMapper objectMapper;
    private final int maxTurns;
    private final ExecutorService asyncExecutor = Executors.newCachedThreadPool();
    private final ExecutorService modelExecutor = Executors.newCachedThreadPool();
    private volatile SubAgentRunner subAgents;
    private final Map<String, PendingExecution> pendingApprovals = new ConcurrentHashMap<String, PendingExecution>();
    private final Object[] approvalLocks = java.util.stream.IntStream.range(0, 64)
            .mapToObj(ignored -> new Object()).toArray();
    private final Map<String, Future<?>> activeRuns = new ConcurrentHashMap<String, Future<?>>();
    private final Map<String, Thread> activeThreads = new ConcurrentHashMap<String, Thread>();
    private final java.util.Set<String> cancelledRuns = ConcurrentHashMap.newKeySet();
    private final Map<String, AgentState> runStates = new ConcurrentHashMap<String, AgentState>();
    private final Map<String, AgentInbox> runInboxes = new ConcurrentHashMap<String, AgentInbox>();
    private final Map<String, List<AgentTurn>> runTurns = new ConcurrentHashMap<String, List<AgentTurn>>();
    private volatile Scope runtimeScope;
    private final ThreadLocal<Scope> executionScopes = new ThreadLocal<Scope>();
    private volatile java.util.function.Function<ServiceKey<?>, PluginLease> serviceLeaser;
    private volatile RunMetrics metrics;

    public AgentLoop(Scope runtimeScope, int maxTurns) {
        this(runtimeScope, maxTurns, null);
    }

    private AgentLoop(Scope runtimeScope, int maxTurns, ObjectMapper objectMapper) {
        if (runtimeScope == null) throw new IllegalArgumentException("runtime scope must not be null");
        if (maxTurns < 1) throw new IllegalArgumentException("maxTurns must be positive");
        this.runtimeScope = runtimeScope;
        this.objectMapper = objectMapper == null ? new ObjectMapper() : objectMapper;
        this.maxTurns = maxTurns;
    }

    public void setSubAgentRunner(SubAgentRunner subAgents) {
        this.subAgents = subAgents;
    }

    public void setMetrics(RunMetrics metrics) { this.metrics = metrics; }

    public void setServiceLeaser(java.util.function.Function<ServiceKey<?>, PluginLease> serviceLeaser) {
        this.serviceLeaser = serviceLeaser;
    }

    /** Returns the current state of a run, or IDLE if unknown. */
    public AgentState runState(String runId) {
        return runStates.getOrDefault(runId, AgentState.IDLE);
    }

    /** Returns the inbox for a run, creating one if necessary. */
    public List<AgentTurn> runTurnHistory(String runId) {
        return runTurns.getOrDefault(runId, List.of());
    }

    public AgentInbox inbox(String runId) {
        return runInboxes.computeIfAbsent(runId, id -> new AgentInbox());
    }

    /** Sends a steering message to a running Agent. */
    public boolean steer(String runId, String message) {
        AgentInbox inbox = runInboxes.get(runId);
        if (inbox == null) return false;
        AgentState state = runStates.getOrDefault(runId, AgentState.IDLE);
        if (state.terminal()) return false;
        String id = UUID.randomUUID().toString();
        if (runId != null) runStates.put(runId, AgentState.STEERING);
        return inbox.send(new AgentInbox.InboxMessage(id, message, "user"));
    }



    public String run(String prompt) throws Exception {
        return runDetailed(prompt).answer();
    }

    public AgentRunResult runDetailed(String prompt) throws Exception {
        return runDetailed(prompt, null);
    }

    public AgentRunResult runDetailed(String prompt, String apiKey) throws Exception {
        return runDetailed(prompt, apiKey, List.of());
    }

    public AgentRunResult runDetailed(String prompt, String apiKey, List<ChatMessage> history) throws Exception {
        return runDetailed(prompt, apiKey, history, (String) null);
    }

    public AgentRunResult runDetailed(String prompt, String apiKey, List<ChatMessage> history,
                                      String modelId) throws Exception {
        return runDetailed(prompt, apiKey, history, modelId, null, null);
    }

    public AgentRunResult runDetailed(String prompt, String apiKey, List<ChatMessage> history,
                                      String modelId, String agentId, AgentMode modeOverride) throws Exception {
        return runResolved(prompt, apiKey, history, options(modelId, agentId, modeOverride, null, null),
                AgentRunContext.standalone());
    }

    public AgentRunResult runDetailed(String prompt, String apiKey, List<ChatMessage> history,
                                      String modelId, String agentId, AgentMode modeOverride,
                                      String memoryNamespace, String memorySubjectKey) throws Exception {
        return runResolved(prompt, apiKey, history,
                options(modelId, agentId, modeOverride, memoryNamespace, memorySubjectKey),
                AgentRunContext.standalone());
    }

    public AgentRunResult runDetailed(String prompt, String apiKey, List<ChatMessage> history,
                                      String modelId, String agentId, AgentMode modeOverride,
                                      String memoryNamespace, String memorySubjectKey,
                                      AgentRunContext context) throws Exception {
        return runDetailed(prompt, apiKey, history, modelId, agentId, modeOverride,
                memoryNamespace, memorySubjectKey, context, ApprovalMode.REQUEST_APPROVAL);
    }

    public AgentRunResult runDetailed(String prompt, String apiKey, List<ChatMessage> history,
                                      String modelId, String agentId, AgentMode modeOverride,
                                      String memoryNamespace, String memorySubjectKey,
                                      AgentRunContext context, ApprovalMode approvalMode) throws Exception {
        return runDetailed(prompt, apiKey, history, modelId, agentId, modeOverride, memoryNamespace,
                memorySubjectKey, context, approvalMode, null);
    }

    public AgentRunResult runDetailed(String prompt, String apiKey, List<ChatMessage> history,
                                      String modelId, String agentId, AgentMode modeOverride,
                                      String memoryNamespace, String memorySubjectKey,
                                      AgentRunContext context, ApprovalMode approvalMode, String reasoningEffort) throws Exception {
        return runResolved(prompt, apiKey, history,
                options(modelId, agentId, modeOverride, memoryNamespace, memorySubjectKey, approvalMode).withReasoningEffort(reasoningEffort), context);
    }

    public AgentRunResult runDetailed(String prompt, String apiKey, List<ChatMessage> history,
                                      AgentExecutionOptions executionOptions) throws Exception {
        if (executionOptions == null) throw new IllegalArgumentException("executionOptions must not be null");
        return runResolved(prompt, apiKey, history, new RunOptions(executionOptions.modelId(), executionOptions.mode(),
                executionOptions.maxTurns(), executionOptions.systemPrompt(), executionOptions.allowedToolNames(),
                executionOptions.skillIds(), executionOptions.maxToolCalls(), executionOptions.timeoutSeconds(),
                executionOptions.maxDepth(), null, null, null, executionOptions.permissions(), executionOptions.approvalMode()), AgentRunContext.standalone());
    }

    public AgentRunResult runDetailed(String prompt, String apiKey, List<ChatMessage> history,
                                      AgentExecutionOptions executionOptions, AgentRunContext context) throws Exception {
        if (executionOptions == null) throw new IllegalArgumentException("executionOptions must not be null");
        return runResolved(prompt, apiKey, history, runOptions(executionOptions, context), context);
    }

    /** Starts a durable Agent run without blocking the caller thread. */
    public AgentRunHandle runAsync(String prompt, String apiKey, List<ChatMessage> history,
                                   AgentExecutionOptions executionOptions, AgentRunContext context) throws Exception {
        if (executionOptions == null) throw new IllegalArgumentException("executionOptions must not be null");
        if (runManager() == null) throw new IllegalStateException("async agent runs require a RunManager");
        RunOptions options = effectiveOptions(runOptions(executionOptions, context));
        validatePrompt(prompt);
        String runId = beginRun(options, context);
        return submitAsync(runId, prompt, apiKey, history, options, context);
    }

    /** Reattaches an async execution to an existing durable Run after a restart. */
    public AgentRunHandle resumeAsync(String runId, String prompt, String apiKey, List<ChatMessage> history,
                                      AgentExecutionOptions executionOptions, AgentRunContext context) throws Exception {
        if (executionOptions == null) throw new IllegalArgumentException("executionOptions must not be null");
        if (runManager() == null) throw new IllegalStateException("async agent runs require a RunManager");
        Run run = runManager().find(runId);
        if (run == null) throw new IllegalArgumentException("unknown run: " + runId);
        if (run.status() != io.github.git13166956007.aster.run.RunStatus.RUNNING) {
            throw new IllegalStateException("run is not recoverable: " + runId);
        }
        RunOptions options = effectiveOptions(runOptions(executionOptions, context));
        validatePrompt(prompt);
        return submitAsync(runId, prompt, apiKey, history, options, context);
    }

    private AgentRunHandle submitAsync(String runId, String prompt, String apiKey, List<ChatMessage> history,
                                        RunOptions options, AgentRunContext context) throws Exception {
        persistAsyncRequest(runId, prompt, history, options);
        CompletableFuture<AgentRunResult> result = new CompletableFuture<AgentRunResult>();
        String tenant = io.github.git13166956007.aster.security.TenantContext.get();
        Future<?> task = asyncExecutor.submit(() -> {
            io.github.git13166956007.aster.security.TenantContext.set(tenant);
            try {
                result.complete(runResolved(prompt, apiKey, history, options, context, runId));
            } catch (Throwable exception) {
                result.completeExceptionally(exception);
            } finally {
                io.github.git13166956007.aster.security.TenantContext.clear();
                activeRuns.remove(runId);
                cancelledRuns.remove(runId);
            }
        });
        activeRuns.put(runId, task);
        if (result.isDone()) activeRuns.remove(runId, task);
        return new AgentRunHandle(runId, result, () -> cancel(runId));
    }

    private AgentRunResult runResolved(String prompt, String apiKey, List<ChatMessage> history,
                                       RunOptions options, AgentRunContext context) throws Exception {
        validatePrompt(prompt);
        options = effectiveOptions(options);
        String runId = beginRun(options, context);
        return runResolved(prompt, apiKey, history, options, context, runId);
    }

    private AgentRunResult runResolved(String prompt, String apiKey, List<ChatMessage> history,
                                       RunOptions options, AgentRunContext context, String runId) throws Exception {
        if (runId != null) activeThreads.put(runId, Thread.currentThread());
        List<PluginLease> leases = new ArrayList<PluginLease>();
        try {
            acquireServiceLeases(leases);
            Scope scope = openExecutionScope(context, options, runId);
            executionScopes.set(scope);
            emitRunEvent(runId, options, AgentEvents.Phase.STARTED, null);
            List<ChatMessage> messages = new ArrayList<ChatMessage>();
            List<ChatMessage> conversationMessages = new ArrayList<ChatMessage>();
            List<AgentTraceEvent> trace = new ArrayList<AgentTraceEvent>();
            ExecutionBudget budget = new ExecutionBudget(options);
            ChatModel activeModel = model();
            messages.add(ChatMessage.system(systemPrompt(options, prompt, context)));
            messages.addAll(ChatMessage.normalizeForModel(history));
            messages.add(ChatMessage.user(prompt, context == null ? List.of() : context.attachments()));
            List<ToolDefinition> definitions = definitions(options);

            List<AgentTurn> turns = runId != null ? runTurns.computeIfAbsent(runId, k -> new ArrayList<>()) : null;
            // maxTurns is kept as a compatibility setting for persisted profiles. It is not a
            // task-length limit: productive long-running work continues until completion or until
            // an explicit resource budget (time/tool calls) is exhausted.
            for (int turn = 0; ; turn++) {
                budget.check();
                List<AgentInbox.InboxMessage> steering = drainInbox(runId);
                for (AgentInbox.InboxMessage msg : steering) {
                    messages.add(ChatMessage.user("[steering] " + msg.content()));
                }
                if (runId != null) runStates.put(runId, AgentState.MODEL_CALLING);
                emitRunEvent(runId, options, AgentEvents.Phase.MODEL_REQUESTED, "turn=" + turn);
                AgentTurn currentTurn = new AgentTurn(turn);
                if (turns != null) turns.add(currentTurn);
                currentTurn.beginAttempt(0);
                ModelResponse response = complete(activeModel, runId, messages, definitions, apiKey, options.modelId(), budget);
                budget.observeModelTurn(response);
                recordEvent(runId, "model_response", response.content());
                currentTurn.modelResponseReceived();
                ChatMessage assistantMessage = ChatMessage.assistant(response.content(), response.toolCalls(),
                        response.reasoningContent());
                messages.add(assistantMessage);
                conversationMessages.add(assistantMessage);
                persistChatMessage(runId, conversationMessages.size() - 1, assistantMessage);
                if (hasModelOutput(response)) {
                    trace.add(AgentTraceEvent.model(response.content(), response));
                }
                currentTurn.complete();
                if (response.toolCalls().isEmpty()) {
                    String answer = response.content() == null ? "" : response.content();
                    finishRun(runId, answer);
                    emitRunEvent(runId, options, AgentEvents.Phase.COMPLETED, answer);
                    return new AgentRunResult(answer, trace, turn + 1, runId, null, conversationMessages);
                }

                if (runId != null) runStates.put(runId, AgentState.TOOL_EXECUTING);
                for (ToolCall call : response.toolCalls()) {
                    AgentTurn.TurnStep step = currentTurn.addStep(call);
                    String result;
                    call = rewriteToolCall(runId, call);
                    recordToolCall(runId, call);
                    result = budget.cachedToolResult(call);
                    if (result == null) {
                        budget.beforeToolCall();
                        emitRunEvent(runId, options, AgentEvents.Phase.TOOL_REQUESTED, call.name());
                    }
                    try {
                        if (result == null) {
                            result = executeTool(call, options, apiKey, runId, budget);
                        }
                    } catch (SubAgentApprovalRequiredException exception) {
                        PendingToolApproval approval = new PendingToolApproval(call.id(), call.name(), call.arguments(),
                                exception.pendingResult().runId());
                        String approvalRunId = pauseForApproval(runId, messages, trace, turn + 1, options, apiKey,
                                definitions, budget, approval, remainingCalls(response.toolCalls(), call));
                        return new AgentRunResult("", trace, turn + 1, approvalRunId, approval, conversationMessages);
                    } catch (ToolApprovalRequiredException exception) {
                        PendingToolApproval approval = new PendingToolApproval(call.id(), call.name(), call.arguments());
                        String approvalRunId = pauseForApproval(runId, messages, trace, turn + 1, options, apiKey,
                                definitions, budget, approval, remainingCalls(response.toolCalls(), call));
                        return new AgentRunResult("", trace, turn + 1, approvalRunId, approval, conversationMessages);
                    } catch (EventBus.EventRejectedException exception) {
                        throw exception;
                    } catch (Exception exception) {
                        result = "Tool execution failed: " + exception.getMessage();
                    }
                    result = rewriteToolResult(runId, call, result);
                    budget.rememberToolResult(call, result);
                    recordToolResult(runId, call, result);
                    trace.add(AgentTraceEvent.tool(call.name(), call.arguments(), result));
                    step.complete(result);
                    ChatMessage toolMessage = ChatMessage.tool(call.id(), result);
                    messages.add(toolMessage);
                    conversationMessages.add(toolMessage);
                    persistChatMessage(runId, conversationMessages.size() - 1, toolMessage);
                    emitRunEvent(runId, options, AgentEvents.Phase.TOOL_COMPLETED, call.name());
                }
                budget.finishModelTurn();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            cancelRun(runId);
            throw exception;
        } catch (Exception exception) {
            if (runId != null && cancelledRuns.contains(runId)) {
                cancelRun(runId);
                throw exception;
            }
            failRun(runId, exception);
            emitRunEventUnchecked(runId, options, AgentEvents.Phase.FAILED, exception.getMessage());
            throw exception;
        } finally {
            if (runId != null) activeThreads.remove(runId, Thread.currentThread());
            Scope scope = executionScopes.get();
            executionScopes.remove();
            if (scope != null) scope.close();
            for (int index = leases.size() - 1; index >= 0; index--) {
                try { leases.get(index).close(); } catch (Exception ignored) { }
            }
        }
    }

    private void acquireServiceLeases(List<PluginLease> leases) {
        java.util.function.Function<ServiceKey<?>, PluginLease> leaser = serviceLeaser;
        if (leaser == null) return;
        for (ServiceKey<?> key : List.of(AsterServices.TOOLS, AsterServices.CHAT_MODEL, AsterServices.CONTEXT)) {
            try { leases.add(leaser.apply(key)); } catch (Exception exception) {
                releaseLeases(leases);
                throw new IllegalStateException("failed to lease runtime service for agent run", exception);
            }
        }
    }

    private static void releaseLeases(List<PluginLease> leases) {
        for (int index = leases.size() - 1; index >= 0; index--) {
            try { leases.get(index).close(); } catch (Exception ignored) { }
        }
        leases.clear();
    }

    private static void validatePrompt(String prompt) {
        if (prompt == null || prompt.trim().isEmpty()) {
            throw new IllegalArgumentException("prompt must not be blank");
        }
    }

    private static boolean hasModelOutput(ModelResponse response) {
        return response != null && ((response.content() != null && !response.content().isEmpty())
                || (response.reasoningContent() != null && !response.reasoningContent().isEmpty()));
    }

    private Scope openExecutionScope(AgentRunContext context, RunOptions options, String runId) {
        if (runtimeScope == null) return null;
        String id = "run:" + (runId == null ? UUID.randomUUID() : runId);
        Scope scope = runtimeScope.child(id);
        if (options != null) {
            scope.withProfile(new ProfilePatch(options.modelId(), options.systemPrompt(),
                    options.allowedToolNames(), options.skillIds(), options.permissions())
                    .apply(runtimeScope.profile(), id));
        }
        return scope;
    }

    private <T> T resolve(ServiceKey<T> key) {
        Scope current = executionScopes.get();
        if (current != null) {
            T local = current.local(key);
            if (local != null) return local;
            try { return current.resolve(key); } catch (IllegalStateException ignored) { }
        }
        if (runtimeScope == null) throw new IllegalStateException("agent runtime scope is not bound");
        return runtimeScope.resolve(key);
    }

    private <T> T optional(ServiceKey<T> key) {
        try { return resolve(key); } catch (IllegalStateException ignored) { return null; }
    }

    private ChatModel model() { return resolve(AsterServices.CHAT_MODEL); }

    private ToolRegistry toolRegistry() { return resolve(AsterServices.TOOLS); }

    private SkillRegistry skillRegistry() { return optional(AsterServices.SKILLS); }

    private AgentProfileRegistry profileRegistry() { return optional(AsterServices.AGENTS); }

    private MemoryManager memoryManager() { return optional(AsterServices.MEMORIES); }

    private RunManager runManager() { return optional(AsterServices.RUNS); }

    private ContextManager contextManager() { return optional(AsterServices.CONTEXT); }

    private EventBus eventBus() { return optional(AsterServices.EVENTS); }

    private PolicyEngine policyEngine() {
        PolicyEngine engine = optional(AsterServices.POLICY);
        return engine == null ? new PermissionPolicyEngine() : engine;
    }

    private AgentContinuationStore continuationStore() { return optional(AsterServices.CONTINUATIONS); }

    private void emitRunEvent(String runId, RunOptions options, AgentEvents.Phase phase, String detail)
            throws Exception {
        EventBus bus = eventBus();
        if (bus != null) bus.rewrite(AgentEvents.RUN,
                new AgentEvents.RunEvent(runId, options == null ? null : options.agentId(), phase, detail));
    }

    private void emitRunEventUnchecked(String runId, RunOptions options, AgentEvents.Phase phase, String detail) {
        try { emitRunEvent(runId, options, phase, detail); }
        catch (Exception exception) { throw new IllegalStateException("agent lifecycle event rejected", exception); }
    }

    private ModelResponse complete(ChatModel activeModel, String runId, List<ChatMessage> messages,
                                   List<ToolDefinition> definitions, String apiKey, String modelId,
                                   ExecutionBudget budget) throws Exception {
        EventBus bus = eventBus();
        AgentEvents.ModelRequest request = new AgentEvents.ModelRequest(runId, messages, definitions, apiKey, modelId, false);
        if (bus != null) request = bus.rewrite(AgentEvents.MODEL_REQUEST, request);
        AgentEvents.ModelRequest finalRequest = request;
        ModelResponse response = runWithBudget(() -> activeModel.complete(finalRequest.messages(), finalRequest.tools(),
                finalRequest.apiKey(), finalRequest.modelId(), budget.reasoningEffort), budget);
        if (bus != null) response = bus.rewrite(AgentEvents.MODEL_RESPONSE,
                new AgentEvents.ModelResponseEvent(runId, response)).response();
        return response;
    }

    private ModelResponse stream(ChatModel activeModel, String runId, List<ChatMessage> messages,
                                 List<ToolDefinition> definitions, String apiKey, String modelId,
                                 AgentStreamListener listener, ExecutionBudget budget) throws Exception {
        EventBus bus = eventBus();
        AgentEvents.ModelRequest request = new AgentEvents.ModelRequest(runId, messages, definitions, apiKey, modelId, true);
        if (bus != null) request = bus.rewrite(AgentEvents.MODEL_REQUEST, request);
        RunDeltaBuffer deltaBuffer = new RunDeltaBuffer(runId, runManager(), listener);
        ModelStreamListener streamListener = new ModelStreamListener() {
            @Override public void onText(String delta) {
                deltaBuffer.text(rewriteDelta(runId, "text", delta));
            }
            @Override public void onReasoning(String delta) {
                deltaBuffer.reasoning(rewriteDelta(runId, "reasoning", delta));
            }
        };
        AgentEvents.ModelRequest finalRequest = request;
        ModelResponse response;
        try {
            response = runWithBudget(() -> activeModel.stream(finalRequest.messages(), finalRequest.tools(),
                    finalRequest.apiKey(), finalRequest.modelId(), budget.reasoningEffort, streamListener), budget);
            deltaBuffer.emitMissing(response, streamListener);
        } finally {
            deltaBuffer.flushAll();
        }
        if (bus != null) response = bus.rewrite(AgentEvents.MODEL_RESPONSE,
                new AgentEvents.ModelResponseEvent(runId, response)).response();
        return response;
    }

    private String rewriteDelta(String runId, String kind, String delta) {
        try {
            EventBus bus = eventBus();
            if (bus == null) return delta;
            return bus.rewrite(AgentEvents.STREAM_DELTA, new AgentEvents.StreamDelta(runId, kind, delta)).delta();
        } catch (Exception exception) {
            throw new IllegalStateException("model stream event rejected", exception);
        }
    }

    private ToolCall rewriteToolCall(String runId, ToolCall call) throws Exception {
        EventBus bus = eventBus();
        return bus == null ? call : bus.rewrite(AgentEvents.TOOL_CALL, new AgentEvents.ToolCallEvent(runId, call)).call();
    }

    private String rewriteToolResult(String runId, ToolCall call, String result) throws Exception {
        EventBus bus = eventBus();
        return bus == null ? result : bus.rewrite(AgentEvents.TOOL_RESULT,
                new AgentEvents.ToolResultEvent(runId, call, result)).result();
    }

    private static RunOptions runOptions(AgentExecutionOptions options, AgentRunContext context) {
        return new RunOptions(options.modelId(), options.mode(), options.maxTurns(), options.systemPrompt(),
                options.allowedToolNames(), options.skillIds(), options.maxToolCalls(), options.timeoutSeconds(),
                options.maxDepth(), null, null, context == null ? null : context.agentId(), options.permissions(),
                options.approvalMode());
    }

    public AgentRunResult runStreaming(String prompt, String apiKey, AgentStreamListener listener) throws Exception {
        return runStreaming(prompt, apiKey, List.of(), listener);
    }

    public AgentRunResult runStreaming(String prompt, String apiKey, List<ChatMessage> history,
                                       AgentStreamListener listener) throws Exception {
        return runStreaming(prompt, apiKey, history, null, listener);
    }

    public AgentRunResult runStreaming(String prompt, String apiKey, List<ChatMessage> history,
                                       String modelId, AgentStreamListener listener) throws Exception {
        return runStreaming(prompt, apiKey, history, modelId, null, null, listener);
    }

    public AgentRunResult runStreaming(String prompt, String apiKey, List<ChatMessage> history,
                                       String modelId, String agentId, AgentMode modeOverride,
                                       AgentStreamListener listener) throws Exception {
        return runStreaming(prompt, apiKey, history, modelId, agentId, modeOverride,
                null, null, listener);
    }

    public AgentRunResult runStreaming(String prompt, String apiKey, List<ChatMessage> history,
                                       String modelId, String agentId, AgentMode modeOverride,
                                       String memoryNamespace, String memorySubjectKey,
                                       AgentStreamListener listener) throws Exception {
        return runStreaming(prompt, apiKey, history, modelId, agentId, modeOverride, memoryNamespace,
                memorySubjectKey, AgentRunContext.standalone(), listener);
    }

    public AgentRunResult runStreaming(String prompt, String apiKey, List<ChatMessage> history,
                                       String modelId, String agentId, AgentMode modeOverride,
                                       String memoryNamespace, String memorySubjectKey,
                                       AgentRunContext context, AgentStreamListener listener) throws Exception {
        return runStreaming(prompt, apiKey, history, modelId, agentId, modeOverride,
                memoryNamespace, memorySubjectKey, context, ApprovalMode.REQUEST_APPROVAL, listener);
    }

    public AgentRunResult runStreaming(String prompt, String apiKey, List<ChatMessage> history,
                                       String modelId, String agentId, AgentMode modeOverride,
                                       String memoryNamespace, String memorySubjectKey,
                                       AgentRunContext context, ApprovalMode approvalMode,
                                       AgentStreamListener listener) throws Exception {
        return runStreaming(prompt, apiKey, history, modelId, agentId, modeOverride, memoryNamespace,
                memorySubjectKey, context, approvalMode, null, listener);
    }

    public AgentRunResult runStreaming(String prompt, String apiKey, List<ChatMessage> history,
                                       String modelId, String agentId, AgentMode modeOverride,
                                       String memoryNamespace, String memorySubjectKey,
                                       AgentRunContext context, ApprovalMode approvalMode, String reasoningEffort,
                                       AgentStreamListener listener) throws Exception {
        if (prompt == null || prompt.trim().isEmpty()) {
            throw new IllegalArgumentException("prompt must not be blank");
        }

        RunOptions options = effectiveOptions(options(modelId, agentId, modeOverride, memoryNamespace, memorySubjectKey,
                approvalMode).withReasoningEffort(reasoningEffort));
        String runId = beginRun(options, context);
        if (runId != null) activeThreads.put(runId, Thread.currentThread());
        try {
            Scope scope = openExecutionScope(context, options, runId);
            executionScopes.set(scope);
            emitRunEvent(runId, options, AgentEvents.Phase.STARTED, null);
            List<ChatMessage> messages = new ArrayList<ChatMessage>();
            List<ChatMessage> conversationMessages = new ArrayList<ChatMessage>();
            List<AgentTraceEvent> trace = new ArrayList<AgentTraceEvent>();
            ExecutionBudget budget = new ExecutionBudget(options);
            ChatModel activeModel = model();
            messages.add(ChatMessage.system(systemPrompt(options, prompt, context)));
            messages.addAll(ChatMessage.normalizeForModel(history));
            messages.add(ChatMessage.user(prompt, context == null ? List.of() : context.attachments()));
            List<ToolDefinition> definitions = definitions(options);

            List<AgentTurn> turns = runId != null ? runTurns.computeIfAbsent(runId, k -> new ArrayList<>()) : null;
            for (int turn = 0; ; turn++) {
                budget.check();
                List<AgentInbox.InboxMessage> steering = drainInbox(runId);
                for (AgentInbox.InboxMessage msg : steering) {
                    messages.add(ChatMessage.user("[steering] " + msg.content()));
                }
                if (runId != null) runStates.put(runId, AgentState.MODEL_CALLING);
                emitRunEvent(runId, options, AgentEvents.Phase.MODEL_REQUESTED, "turn=" + turn);
                AgentTurn currentTurn = new AgentTurn(turn);
                if (turns != null) turns.add(currentTurn);
                currentTurn.beginAttempt(0);
                ModelResponse response = stream(activeModel, runId, messages, definitions, apiKey, options.modelId(),
                        new AgentStreamListener() {
                            @Override public void onText(String delta) {
                                listener.onText(delta);
                            }
                            @Override public void onReasoning(String delta) {
                                listener.onReasoning(delta);
                            }
                            @Override public void onToolCall(ToolCall call) { }
                            @Override public void onToolResult(AgentTraceEvent result) { }
                        }, budget);
                budget.observeModelTurn(response);
                recordEvent(runId, "model_response", null);
                currentTurn.modelResponseReceived();
                ChatMessage assistantMessage = ChatMessage.assistant(response.content(), response.toolCalls(),
                        response.reasoningContent());
                messages.add(assistantMessage);
                conversationMessages.add(assistantMessage);
                persistChatMessage(runId, conversationMessages.size() - 1, assistantMessage);
                if (hasModelOutput(response)) {
                    trace.add(AgentTraceEvent.model(response.content(), response));
                }
                currentTurn.complete();
                if (response.toolCalls().isEmpty()) {
                    String answer = response.content() == null ? "" : response.content();
                    finishRun(runId, answer);
                    emitRunEvent(runId, options, AgentEvents.Phase.COMPLETED, answer);
                    return new AgentRunResult(answer, trace, turn + 1, runId, null, conversationMessages);
                }

                if (runId != null) runStates.put(runId, AgentState.TOOL_EXECUTING);
                for (ToolCall call : response.toolCalls()) {
                    AgentTurn.TurnStep step = currentTurn.addStep(call);
                    String result;
                    call = rewriteToolCall(runId, call);
                    recordToolCall(runId, call);
                    result = budget.cachedToolResult(call);
                    if (result == null) {
                        budget.beforeToolCall();
                        emitRunEvent(runId, options, AgentEvents.Phase.TOOL_REQUESTED, call.name());
                        listener.onToolCall(call);
                    }
                    try {
                        if (result == null) {
                            result = executeTool(call, options, apiKey, runId, budget);
                        }
                    } catch (SubAgentApprovalRequiredException exception) {
                        PendingToolApproval approval = new PendingToolApproval(call.id(), call.name(), call.arguments(),
                                exception.pendingResult().runId());
                        String approvalRunId = pauseForApproval(runId, messages, trace, turn + 1, options, apiKey,
                                definitions, budget, approval, remainingCalls(response.toolCalls(), call));
                        return new AgentRunResult("", trace, turn + 1, approvalRunId, approval, conversationMessages);
                    } catch (ToolApprovalRequiredException exception) {
                        PendingToolApproval approval = new PendingToolApproval(call.id(), call.name(), call.arguments());
                        String approvalRunId = pauseForApproval(runId, messages, trace, turn + 1, options, apiKey,
                                definitions, budget, approval, remainingCalls(response.toolCalls(), call));
                        return new AgentRunResult("", trace, turn + 1, approvalRunId, approval, conversationMessages);
                    } catch (EventBus.EventRejectedException exception) {
                        throw exception;
                    } catch (Exception exception) {
                        result = "Tool execution failed: " + exception.getMessage();
                    }
                    result = rewriteToolResult(runId, call, result);
                    budget.rememberToolResult(call, result);
                    AgentTraceEvent event = AgentTraceEvent.tool(call.name(), call.arguments(), result);
                    recordToolResult(runId, call, result);
                    trace.add(event);
                    listener.onToolResult(event);
                    emitRunEvent(runId, options, AgentEvents.Phase.TOOL_COMPLETED, call.name());
                    ChatMessage toolMessage = ChatMessage.tool(call.id(), result);
                    messages.add(toolMessage);
                    conversationMessages.add(toolMessage);
                    persistChatMessage(runId, conversationMessages.size() - 1, toolMessage);
                }
                budget.finishModelTurn();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            cancelRun(runId);
            throw exception;
        } catch (Exception exception) {
            if (runId != null && cancelledRuns.contains(runId)) {
                cancelRun(runId);
                throw exception;
            }
            failRun(runId, exception);
            emitRunEventUnchecked(runId, options, AgentEvents.Phase.FAILED, exception.getMessage());
            throw exception;
        } finally {
            if (runId != null) activeThreads.remove(runId, Thread.currentThread());
            Scope scope = executionScopes.get();
            executionScopes.remove();
            if (scope != null) scope.close();
        }
    }

    public AgentRunResult resumeApproval(String runId, boolean approved) throws Exception {
        return resumeApproval(runId, approved, null);
    }

    public AgentRunResult resumeApproval(String runId, boolean approved, String requestApiKey) throws Exception {
        return resumeApprovalInternal(runId, approved, requestApiKey, null);
    }

    /** Resumes a paused run as a live stream, including model deltas and subsequent tool events. */
    public AgentRunResult resumeApprovalStreaming(String runId, boolean approved, String requestApiKey,
                                                  AgentStreamListener listener) throws Exception {
        if (listener == null) throw new IllegalArgumentException("stream listener must not be null");
        return resumeApprovalInternal(runId, approved, requestApiKey, listener);
    }

    private AgentRunResult resumeApprovalInternal(String runId, boolean approved, String requestApiKey,
                                                   AgentStreamListener listener) throws Exception {
        if (runId == null || runId.isBlank()) throw new IllegalArgumentException("runId must not be blank");
        synchronized (approvalLocks[(runId.hashCode() & Integer.MAX_VALUE) % approvalLocks.length]) {
            return resumeApprovalLocked(runId, approved, requestApiKey, listener);
        }
    }

    private AgentRunResult resumeApprovalLocked(String runId, boolean approved, String requestApiKey,
                                                AgentStreamListener listener) throws Exception {
        if (runManager() != null) {
            var run = runManager().find(runId);
            if (run == null || run.status() != io.github.git13166956007.aster.run.RunStatus.WAITING_APPROVAL)
                throw new IllegalArgumentException("run is not awaiting tool approval: " + runId);
        }
        PendingExecution pending = pendingApprovals.remove(runId);
        runStates.remove(runId);
        if (pending == null) pending = restoreContinuation(runId);
        if (pending == null) throw new IllegalArgumentException("run is not awaiting tool approval: " + runId);
        String effectiveApiKey = blankToNull(requestApiKey);
        if (effectiveApiKey != null) pending.apiKey = effectiveApiKey;
        try {
            if (runManager() != null) {
                if (runManager().find(runId) == null) throw new IllegalArgumentException("unknown run: " + runId);
                runManager().resume(runId);
                recordEvent(runId, approved ? "tool_approval_granted" : "tool_approval_denied",
                        pending.approval.toolName());
            }
            deleteContinuation(runId);
            String result;
            if (pending.approval.delegatedRunId() != null) {
                AgentRunResult child = resumeApproval(pending.approval.delegatedRunId(), approved, pending.apiKey);
                if (child.pendingApproval() != null) {
                    PendingToolApproval nextApproval = new PendingToolApproval(pending.approval.toolCallId(),
                            pending.approval.toolName(), pending.approval.arguments(), child.runId());
                    pauseForApproval(pending.runId, pending.messages, pending.trace, pending.nextTurn,
                            pending.options, pending.apiKey, pending.definitions, pending.budget, nextApproval,
                            pending.remainingCalls);
                    return new AgentRunResult("", pending.trace, pending.nextTurn, pending.runId, nextApproval);
                }
                result = delegationResult(pending.approval.arguments(), child);
                recordEvent(pending.runId, "sub_agent_completed", result);
            } else if (!approved) {
                result = "Tool execution denied by user: " + pending.approval.toolName();
            } else {
                pending.budget.check();
                checkToolPermission(new ToolCall(pending.approval.toolCallId(), pending.approval.toolName(),
                        pending.approval.arguments()), pending.options, pending.runId, true);
                try {
                    PendingExecution approvedPending = pending;
                    result = runWithBudget(() -> executeRegisteredTool(
                            approvedPending.approval.toolName(),
                            approvedPending.approval.arguments(),
                            approvedPending.options.allowedToolNames(),
                            approvedPending.options, approvedPending.runId),
                            approvedPending.budget);
                } catch (Exception exception) {
                    result = "Tool execution failed: " + exception.getMessage();
                }
            }
            recordToolResult(runId, new ToolCall(pending.approval.toolCallId(),
                    pending.approval.toolName(), pending.approval.arguments()), result);
            pending.budget.rememberToolResult(new ToolCall(pending.approval.toolCallId(),
                    pending.approval.toolName(), pending.approval.arguments()), result);
            AgentTraceEvent toolEvent = AgentTraceEvent.tool(pending.approval.toolName(),
                    pending.approval.arguments(), result);
            pending.trace.add(toolEvent);
            if (listener != null) listener.onToolResult(toolEvent);
            ChatMessage toolMessage = ChatMessage.tool(pending.approval.toolCallId(), result);
            pending.messages.add(toolMessage);
            List<ChatMessage> conversationMessages = new ArrayList<ChatMessage>(List.of(toolMessage));
            persistChatMessage(runId, 0, toolMessage);
            AgentRunResult remainingResult = continueRemainingCalls(pending, pending.remainingCalls,
                    conversationMessages, listener);
            if (remainingResult != null) return remainingResult;
            return continueDetailed(pending, conversationMessages, listener);
        } catch (Exception exception) {
            failRun(runId, exception);
            throw exception;
        }
    }

    public boolean cancelPendingApproval(String runId) {
        if (runId == null) return false;
        boolean removed = pendingApprovals.remove(runId) != null;
        try {
            deleteContinuation(runId);
        } catch (Exception exception) {
            throw new IllegalStateException("failed to delete agent continuation", exception);
        }
        return removed;
    }

    /** Returns the next action requiring confirmation without consuming the continuation. */
    public PendingToolApproval pendingApproval(String runId) throws Exception {
        if (runId == null || runId.isBlank()) return null;
        PendingExecution pending = pendingApprovals.get(runId);
        if (pending == null) pending = restoreContinuation(runId);
        return pending == null ? null : pending.approval;
    }

    /** Interrupts a live run and marks it cancelled without turning it into a failure. */
    public boolean cancel(String runId) {
        if (runId == null || runId.isBlank()) return false;
        Future<?> task = activeRuns.remove(runId);
        boolean cancelled = task != null && task.cancel(true);
        Thread thread = activeThreads.get(runId);
        if (thread != null) {
            thread.interrupt();
            cancelled = true;
        }
        boolean pending = pendingApprovals.containsKey(runId);
        if (!cancelled && !pending) return false;
        cancelledRuns.add(runId);
        if (runId != null) runStates.put(runId, AgentState.CANCELLED);
        cancelPendingApproval(runId);
        if (runId != null) runStates.put(runId, AgentState.CANCELLED);
        cancelRun(runId);
        return cancelled;
    }

    private AgentRunResult continueDetailed(PendingExecution pending, List<ChatMessage> conversationMessages,
                                            AgentStreamListener listener) throws Exception {
        Scope existing = executionScopes.get();
        if (existing == null && runtimeScope != null) {
            Scope scope = openExecutionScope(AgentRunContext.standalone(), pending.options, pending.runId);
            executionScopes.set(scope);
            try {
                return continueDetailedInScope(pending, conversationMessages, listener);
            } finally {
                executionScopes.remove();
                scope.close();
            }
        }
        return continueDetailedInScope(pending, conversationMessages, listener);
    }

    /**
     * Finishes calls that followed the paused call in the same model turn before asking the model
     * for another plan. This keeps a multi-tool model turn atomic across approval pauses.
     */
    private AgentRunResult continueRemainingCalls(PendingExecution pending, List<ToolCall> calls,
                                                  List<ChatMessage> conversationMessages,
                                                  AgentStreamListener listener) throws Exception {
        for (int index = 0; index < calls.size(); index++) {
            ToolCall call = rewriteToolCall(pending.runId, calls.get(index));
            recordToolCall(pending.runId, call);
            String result = pending.budget.cachedToolResult(call);
            if (result == null) {
                pending.budget.beforeToolCall();
                emitRunEvent(pending.runId, pending.options, AgentEvents.Phase.TOOL_REQUESTED, call.name());
                if (listener != null) listener.onToolCall(call);
            }
            try {
                if (result == null) {
                    result = executeTool(call, pending.options, pending.apiKey, pending.runId, pending.budget);
                }
            } catch (SubAgentApprovalRequiredException exception) {
                PendingToolApproval approval = new PendingToolApproval(call.id(), call.name(), call.arguments(),
                        exception.pendingResult().runId());
                pauseForApproval(pending.runId, pending.messages, pending.trace, pending.nextTurn,
                        pending.options, pending.apiKey, pending.definitions, pending.budget, approval,
                        calls.subList(index + 1, calls.size()));
                return new AgentRunResult("", pending.trace, pending.nextTurn, pending.runId, approval,
                        conversationMessages);
            } catch (ToolApprovalRequiredException exception) {
                PendingToolApproval approval = new PendingToolApproval(call.id(), call.name(), call.arguments());
                pauseForApproval(pending.runId, pending.messages, pending.trace, pending.nextTurn,
                        pending.options, pending.apiKey, pending.definitions, pending.budget, approval,
                        calls.subList(index + 1, calls.size()));
                return new AgentRunResult("", pending.trace, pending.nextTurn, pending.runId, approval,
                        conversationMessages);
            } catch (EventBus.EventRejectedException exception) {
                throw exception;
            } catch (Exception exception) {
                result = "Tool execution failed: " + exception.getMessage();
            }
            result = rewriteToolResult(pending.runId, call, result);
            pending.budget.rememberToolResult(call, result);
            recordToolResult(pending.runId, call, result);
            AgentTraceEvent event = AgentTraceEvent.tool(call.name(), call.arguments(), result);
            pending.trace.add(event);
            if (listener != null) listener.onToolResult(event);
            ChatMessage toolMessage = ChatMessage.tool(call.id(), result);
            pending.messages.add(toolMessage);
            conversationMessages.add(toolMessage);
            persistChatMessage(pending.runId, conversationMessages.size() - 1, toolMessage);
            emitRunEvent(pending.runId, pending.options, AgentEvents.Phase.TOOL_COMPLETED, call.name());
        }
        return null;
    }

    private AgentRunResult continueDetailedInScope(PendingExecution pending, List<ChatMessage> conversationMessages,
                                                   AgentStreamListener listener) throws Exception {
        for (int turn = pending.nextTurn; ; turn++) {
            pending.budget.check();
            emitRunEvent(pending.runId, pending.options, AgentEvents.Phase.MODEL_REQUESTED, "turn=" + turn);
            ModelResponse response = listener == null
                    ? complete(model(), pending.runId, pending.messages, pending.definitions,
                            pending.apiKey, pending.options.modelId(), pending.budget)
                    : stream(model(), pending.runId, pending.messages, pending.definitions,
                            pending.apiKey, pending.options.modelId(), listener, pending.budget);
            pending.budget.observeModelTurn(response);
            recordEvent(pending.runId, "model_response", null);
            ChatMessage assistantMessage = ChatMessage.assistant(response.content(), response.toolCalls(),
                    response.reasoningContent());
            pending.messages.add(assistantMessage);
            conversationMessages.add(assistantMessage);
            persistChatMessage(pending.runId, conversationMessages.size() - 1, assistantMessage);
            if (hasModelOutput(response)) {
                pending.trace.add(AgentTraceEvent.model(response.content(), response));
            }
            if (response.toolCalls().isEmpty()) {
                String answer = response.content() == null ? "" : response.content();
                finishRun(pending.runId, answer);
                emitRunEvent(pending.runId, pending.options, AgentEvents.Phase.COMPLETED, answer);
                return new AgentRunResult(answer, pending.trace, turn + 1, pending.runId, null, conversationMessages);
            }
            for (ToolCall call : response.toolCalls()) {
                String result;
                call = rewriteToolCall(pending.runId, call);
                recordToolCall(pending.runId, call);
                result = pending.budget.cachedToolResult(call);
                if (result == null) {
                    pending.budget.beforeToolCall();
                    emitRunEvent(pending.runId, pending.options, AgentEvents.Phase.TOOL_REQUESTED, call.name());
                    if (listener != null) listener.onToolCall(call);
                }
                try {
                    if (result == null) {
                        result = executeTool(call, pending.options, pending.apiKey, pending.runId, pending.budget);
                    }
                } catch (SubAgentApprovalRequiredException exception) {
                    PendingToolApproval approval = new PendingToolApproval(call.id(), call.name(), call.arguments(),
                            exception.pendingResult().runId());
                    List<ToolCall> remaining = remainingCalls(response.toolCalls(), call);
                    pauseForApproval(pending.runId, pending.messages, pending.trace, turn + 1, pending.options,
                            pending.apiKey, pending.definitions, pending.budget, approval, remaining);
                    return new AgentRunResult("", pending.trace, turn + 1, pending.runId, approval, conversationMessages);
                } catch (ToolApprovalRequiredException exception) {
                    PendingToolApproval approval = new PendingToolApproval(call.id(), call.name(), call.arguments());
                    List<ToolCall> remaining = remainingCalls(response.toolCalls(), call);
                    pauseForApproval(pending.runId, pending.messages, pending.trace, turn + 1, pending.options,
                            pending.apiKey, pending.definitions, pending.budget, approval, remaining);
                    return new AgentRunResult("", pending.trace, turn + 1, pending.runId, approval, conversationMessages);
                } catch (EventBus.EventRejectedException exception) {
                    throw exception;
                } catch (Exception exception) {
                    result = "Tool execution failed: " + exception.getMessage();
                }
                result = rewriteToolResult(pending.runId, call, result);
                pending.budget.rememberToolResult(call, result);
                recordToolResult(pending.runId, call, result);
                pending.trace.add(AgentTraceEvent.tool(call.name(), call.arguments(), result));
                if (listener != null) {
                    listener.onToolResult(pending.trace.get(pending.trace.size() - 1));
                }
                ChatMessage toolMessage = ChatMessage.tool(call.id(), result);
                pending.messages.add(toolMessage);
                conversationMessages.add(toolMessage);
            persistChatMessage(pending.runId, conversationMessages.size() - 1, toolMessage);
                emitRunEvent(pending.runId, pending.options, AgentEvents.Phase.TOOL_COMPLETED, call.name());
            }
            pending.budget.finishModelTurn();
        }
    }

    private String pauseForApproval(String runId, List<ChatMessage> messages, List<AgentTraceEvent> trace,
                                    int nextTurn, RunOptions options, String apiKey,
                                    List<io.github.git13166956007.aster.tool.ToolDefinition> definitions,
                                    ExecutionBudget budget, PendingToolApproval approval,
                                    List<ToolCall> remainingCalls) throws Exception {
        String actualRunId = runId == null ? UUID.randomUUID().toString() : runId;
        PendingExecution pending = new PendingExecution(actualRunId, messages, trace, nextTurn, options, apiKey,
                definitions, budget, approval, remainingCalls == null ? List.of() : remainingCalls);
        runStates.put(actualRunId, AgentState.WAITING_APPROVAL);
        pendingApprovals.put(actualRunId, pending);
        persistContinuation(pending);
        if (runManager() != null) {
            runManager().waitForApproval(actualRunId, toolPayload(new ToolCall(approval.toolCallId(),
                    approval.toolName(), approval.arguments()), null, false));
        }
        return actualRunId;
    }

    private static List<ToolCall> remainingCalls(List<ToolCall> calls, ToolCall current) {
        if (calls == null || calls.isEmpty()) return List.of();
        int index = calls.indexOf(current);
        if (index < 0 || index + 1 >= calls.size()) return List.of();
        return List.copyOf(calls.subList(index + 1, calls.size()));
    }

    private List<ToolDefinition> definitions(RunOptions options) {
        if (!options.mode().toolsEnabled()) return List.of();
        List<ToolDefinition> result = new ArrayList<ToolDefinition>(options.mode() == AgentMode.PLANNING
                ? toolRegistry().planningDefinitions(options.allowedToolNames())
                : toolRegistry().definitions(options.allowedToolNames()));
        if (options.mode() != AgentMode.PLANNING && delegationAllowed(options)) result.add(delegationDefinition());
        return result;
    }

    private boolean delegationAllowed(RunOptions options) {
        return subAgents != null
                && (options.allowedToolNames() == null || options.allowedToolNames().contains(DELEGATE_TOOL))
                && !subAgents.delegableProfiles().isEmpty();
    }

    private ToolDefinition delegationDefinition() {
        ObjectNode schema = objectMapper.createObjectNode();
        schema.put("type", "object");
        ObjectNode properties = schema.putObject("properties");
        properties.putObject("profileId").put("type", "string")
                .put("description", "The execution sub-agent profile ID.");
        properties.putObject("task").put("type", "string")
                .put("description", "A self-contained task for the sub-agent to complete.");
        schema.putArray("required").add("profileId").add("task");

        StringBuilder description = new StringBuilder("Delegate a self-contained task to an enabled execution sub-agent. Available profiles: ");
        boolean first = true;
        for (SubAgentProfile profile : subAgents.delegableProfiles()) {
            if (!first) description.append("; ");
            description.append(profile.id()).append(" (").append(profile.name())
                    .append(", tools=").append(profile.allowedToolNames())
                    .append(", skills=").append(profile.skillIds()).append(')');
            first = false;
        }
        return new ToolDefinition(DELEGATE_TOOL, description.toString(), schema);
    }

    private String executeTool(ToolCall call, RunOptions options, String apiKey, String runId,
                               ExecutionBudget budget) throws Exception {
        if (options.mode() == AgentMode.PLANNING && !toolRegistry().isPlanningSafe(call.name())) {
            throw new IllegalStateException("planning mode only allows read-only inspection tools: " + call.name());
        }
        boolean fullAccess = options.approvalMode() == ApprovalMode.FULL_ACCESS;
        if (!fullAccess && toolApprovalRequired(call, options)) throw new ToolApprovalRequiredException(call.name());
        checkToolPermission(call, options, runId, fullAccess);
        if (!DELEGATE_TOOL.equals(call.name())) {
            toolRegistry().validateArguments(call.name(), call.arguments(), options.allowedToolNames());
            return runWithBudget(() -> executeRegisteredTool(call.name(), call.arguments(),
                            options.allowedToolNames(), options, runId),
                    budget);
        }
        if (!delegationAllowed(options)) {
            throw new IllegalStateException("sub-agent delegation is not allowed for this agent");
        }
        JsonNode arguments = call.arguments() == null ? objectMapper.createObjectNode() : call.arguments();
        String profileId = arguments.path("profileId").asString(null);
        String task = arguments.path("task").asString(null);
        if (profileId == null || profileId.isBlank()) {
            throw new IllegalArgumentException("delegate_to_subagent requires profileId");
        }
        if (task == null || task.isBlank()) {
            throw new IllegalArgumentException("delegate_to_subagent requires task");
        }
        if (!subAgents.canDelegate(profileId.trim())) {
            throw new IllegalArgumentException("unknown or non-execution sub-agent profile: " + profileId);
        }
        String normalizedProfileId = profileId.trim();
        String normalizedTask = task.trim();
        recordEvent(runId, "sub_agent_started", normalizedProfileId + " " + normalizedTask);
        try {
            if (runManager() != null && runId != null && runManager().subAgentDepth(runId) + 1 > options.maxDepth()) {
                throw new AgentBudgetExceededException("maximum sub-agent depth exceeded: " + options.maxDepth());
            }
            AgentRunResult child = subAgents.runForExecution(normalizedTask, apiKey, normalizedProfileId,
                    runId, null, null);
            budget.check();
            if (child.pendingApproval() != null) {
                recordEvent(runId, "sub_agent_waiting_approval", normalizedProfileId + " " + child.runId());
                throw new SubAgentApprovalRequiredException(child);
            }
            String result = delegationResult(normalizedProfileId, child);
            recordEvent(runId, "sub_agent_completed", normalizedProfileId + " " + result);
            return result;
        } catch (SubAgentApprovalRequiredException exception) {
            throw exception;
        } catch (Exception exception) {
            recordEvent(runId, "sub_agent_failed", normalizedProfileId + " " + exception.getMessage());
            throw exception;
        }
    }

    private void checkToolPermission(ToolCall call, RunOptions options, String runId, boolean approvalGranted) {
        PolicyDecision decision = policyEngine().evaluate(new PolicyRequest(runId, options.agentId(), call.name(),
                call.arguments(), options.permissions(), approvalGranted, SecurityContext.get()));
        if (decision.effect() == PolicyDecision.Effect.DENY) {
            throw new IllegalStateException(decision.reason() == null
                    ? "tool permission denied: " + call.name() : decision.reason());
        }
        if (decision.effect() == PolicyDecision.Effect.REQUIRE_APPROVAL) {
            throw new ToolApprovalRequiredException(call.name());
        }
    }

    private String executeRegisteredTool(String name, JsonNode arguments, Set<String> allowedToolNames,
                                         RunOptions options, String runId) throws Exception {
        String conversationId = options != null && "conversation".equals(options.memoryNamespace())
                ? options.memorySubjectKey() : null;
        ToolExecutionContext.set(new ToolExecutionContext.Context(runId, conversationId,
                options == null ? null : options.agentId(),
                options == null ? null : options.mode().value()));
        try {
            return toolRegistry().executeApproved(name, arguments, allowedToolNames);
        } finally {
            ToolExecutionContext.clear();
        }
    }

    private boolean toolApprovalRequired(ToolCall call, RunOptions options) {
        // Delegation is an internal orchestration call; the delegated run owns its tool approvals.
        if (DELEGATE_TOOL.equals(call.name())) return false;
        if (options.mode() == AgentMode.PLANNING) return false;
        ToolRegistry registry = toolRegistry();
        if (options.approvalMode() == ApprovalMode.RISKY_ONLY) {
            return registry.isRisky(call.name(), call.arguments());
        }
        return registry.requiresApproval(call.name()) || registry.isRisky(call.name(), call.arguments());
    }

    private String delegationResult(JsonNode arguments, AgentRunResult child) {
        String profileId = arguments == null ? "unknown" : arguments.path("profileId").asString("unknown");
        return delegationResult(profileId, child);
    }

    private String delegationResult(String profileId, AgentRunResult child) {
        String answer = child.answer() == null ? "" : child.answer();
        String runLabel = child.runId() == null ? "" : " (run " + child.runId() + ")";
        return "Sub-agent " + profileId + " completed" + runLabel + ":\n" + answer;
    }

    private RunOptions options(String modelId, String agentId, AgentMode modeOverride) {
        return options(modelId, agentId, modeOverride, null, null);
    }

    private RunOptions options(String modelId, String agentId, AgentMode modeOverride,
                               String memoryNamespace, String memorySubjectKey) {
        return options(modelId, agentId, modeOverride, memoryNamespace, memorySubjectKey,
                ApprovalMode.REQUEST_APPROVAL);
    }

    private RunOptions options(String modelId, String agentId, AgentMode modeOverride,
                               String memoryNamespace, String memorySubjectKey, ApprovalMode approvalMode) {
        AgentProfileRegistry profileRegistry = profileRegistry();
        if (profileRegistry == null) {
            return new RunOptions(blankToNull(modelId), modeOverride == null ? AgentMode.CHAT : modeOverride,
                    maxTurns, "", null, null, 64, 300, 4, memoryNamespace, memorySubjectKey, agentId, Map.of(), approvalMode);
        }
        AgentProfileData profile = profileRegistry.resolve(agentId);
        return new RunOptions(blankToNull(modelId) == null ? profile.modelId() : blankToNull(modelId),
                modeOverride == null ? profile.mode() : modeOverride, profile.maxTurns(), profile.systemPrompt(),
                profile.allowedToolNames().isEmpty() ? null : Set.copyOf(profile.allowedToolNames()),
                profile.skillIds().isEmpty() ? null : Set.copyOf(profile.skillIds()), profile.maxToolCalls(),
                profile.timeoutSeconds(), profile.maxDepth(), memoryNamespace, memorySubjectKey,
                agentId == null || agentId.isBlank() ? profile.id() : agentId, profile.permissions(), approvalMode);
    }

    private RunOptions effectiveOptions(RunOptions options) {
        if (options == null) return null;
        int maxTurns = options.mode() == AgentMode.PLANNING
                ? Math.max(options.maxTurns(), MIN_PLANNING_TURNS) : options.maxTurns();
        if (runtimeScope == null) {
            return new RunOptions(options.modelId(), options.mode(), maxTurns, options.systemPrompt(),
                    options.allowedToolNames(), options.skillIds(), options.maxToolCalls(), options.timeoutSeconds(),
                    options.maxDepth(), options.memoryNamespace(), options.memorySubjectKey(), options.agentId(),
                    options.permissions(), options.approvalMode(), options.reasoningEffort());
        }
        RuntimeProfile profile = runtimeScope.profile();
        if (profile == null) {
            return new RunOptions(options.modelId(), options.mode(), maxTurns, options.systemPrompt(),
                    options.allowedToolNames(), options.skillIds(), options.maxToolCalls(), options.timeoutSeconds(),
                    options.maxDepth(), options.memoryNamespace(), options.memorySubjectKey(), options.agentId(),
                    options.permissions(), options.approvalMode(), options.reasoningEffort());
        }
        String modelId = options.modelId() == null ? profile.modelId() : options.modelId();
        String systemPrompt = options.systemPrompt() == null || options.systemPrompt().isBlank()
                ? profile.systemPrompt() : options.systemPrompt();
        Set<String> allowedTools = options.allowedToolNames() == null && !profile.allowedToolNames().isEmpty()
                ? profile.allowedToolNames() : options.allowedToolNames();
        Set<String> skillIds = options.skillIds() == null && !profile.allowedSkillIds().isEmpty()
                ? profile.allowedSkillIds() : options.skillIds();
        Map<String, String> permissions = options.permissions().isEmpty() && !profile.permissions().isEmpty()
                ? profile.permissions() : options.permissions();
        String agentId = options.agentId() == null ? profile.id() : options.agentId();
        return new RunOptions(modelId, options.mode(), maxTurns, systemPrompt, allowedTools, skillIds,
                options.maxToolCalls(), options.timeoutSeconds(), options.maxDepth(), options.memoryNamespace(),
                options.memorySubjectKey(), agentId, permissions, options.approvalMode(), options.reasoningEffort());
    }

    private String systemPrompt(RunOptions options, String query, AgentRunContext context) throws Exception {
        SkillRegistry skillRegistry = skillRegistry();
        String base = skillRegistry == null ? "You are a helpful assistant. Use available tools when they are useful, then give a concise final answer. The final answer must directly satisfy the user's original request; never substitute a status report about completed tasks unless that is exactly what was asked."
                : skillRegistry.systemPrompt(options.skillIds());
        String modeInstruction = switch (options.mode()) {
            case CHAT -> "Stay conversational and use tools only when they help answer the request. After tool calls, state the requested information directly in your final answer. If the user asked a question, answer the question; if a task was requested, report both completion and the requested result when applicable.";
            case PLANNING -> "You are in Plan Mode. Inspect the project with available read-only tools when evidence is needed. Do not modify files, execute commands, call external side-effecting tools, or delegate work. Produce an implementation plan with findings, affected files, dependencies, risks, and verification steps. Clearly separate observed facts from assumptions.";
            case EXECUTION -> "You are in execution mode. Carry out the requested plan with available tools, verify important results, and report what was completed. When the original request contains a question or data need, include the direct answer or retrieved data in the final report.";
        };
        String custom = options.systemPrompt();
        String result = custom == null || custom.isBlank() ? base + "\n\n" + modeInstruction
                : base + "\n\n" + modeInstruction + "\n\nProfile instructions:\n" + custom;
        Set<String> availableTools = definitions(options).stream().map(ToolDefinition::name)
                .collect(java.util.stream.Collectors.toSet());
        if (context != null && context.conversationId() != null && availableTools.contains("publish_artifact")) {
            result += "\n\nWhen you create an image or text file for the user, save it inside the active workspace "
                    + "and call publish_artifact with its path. The chat displays published images and provides downloads. "
                    + "Do not claim that a local file path alone is visible in chat or invent a URL. For SVG artwork, also create and publish a PNG preview.";
        }
        if (context != null && context.conversationId() != null && "conversation".equals(options.memoryNamespace())
                && availableTools.containsAll(Set.of("todo_add", "todo_start", "todo_done"))) {
            result += "\n\nFor substantial multi-step tasks, track concrete steps with todo_add; "
                    + "call todo_start when beginning a step and todo_done only after completing it. "
                    + "For simple requests, do not create a todo list.";
        }
        MemoryManager memoryManager = memoryManager();
        if (memoryManager != null && options.memoryNamespace() != null && options.memorySubjectKey() != null) {
            String memoryContext = memoryManager.context(options.memoryNamespace(), options.memorySubjectKey(), query, 5);
            if (!memoryContext.isBlank()) result += "\n\n" + memoryContext;
        }
        ContextManager contextManager = contextManager();
        if (contextManager != null) {
            ChatModel activeModel = model();
            ContextSnapshot snapshot = contextManager.collect(new ContextRequest(
                    context == null ? null : context.conversationId(), query, options.modelId(),
                    options.agentId(), options.mode().name()), activeModel.contextWindow(options.modelId()),
                    activeModel.tokenizer(options.modelId()));
            String dynamic = snapshot.promptText();
            if (!dynamic.isBlank()) result += "\n\n" + dynamic;
        }
        return result;
    }

    private static String blankToNull(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    private String beginRun(RunOptions options, AgentRunContext context) throws Exception {
        RunManager runManager = runManager();
        String runId = null;
        if (runManager == null) return null;
        AgentRunContext actual = context == null ? AgentRunContext.standalone() : context;
        if (actual.kind() == io.github.git13166956007.aster.run.RunKind.SUB_AGENT) {
            int depth = runManager.subAgentDepth(actual.parentRunId()) + 1;
            if (depth > options.maxDepth()) {
                throw new AgentBudgetExceededException("maximum sub-agent depth exceeded: " + options.maxDepth());
            }
        }
        String newRunId = runManager.start(new RunSpec(actual.parentRunId(), actual.kind(), actual.conversationId(), actual.planId(),
                actual.stepId(), actual.agentId() == null ? options.agentId() : actual.agentId(), options.modelId()), actual.requestedRunId());
        if (newRunId != null) { runStates.put(newRunId, AgentState.IDLE); if (metrics != null) metrics.recordRunStarted(); }
        return newRunId;
    }

    private void persistChatMessage(String runId, int index, ChatMessage message) throws Exception {
        if (runId == null || runManager() == null || contextManager() == null) return;
        io.github.git13166956007.aster.run.Run run = runManager().find(runId);
        if (run != null && run.kind() == io.github.git13166956007.aster.run.RunKind.CHAT
                && run.conversationId() != null) {
            contextManager().appendRunMessage(run.conversationId(), runId, index, message);
        }
    }

    private void finishRun(String runId, String answer) throws Exception {
        if (runId != null) { runStates.put(runId, AgentState.COMPLETED); if (metrics != null) metrics.recordRunCompleted(); }
        RunManager runManager = runManager();
        if (runId != null && runManager != null) {
            runManager.complete(runId, answer);
            deleteContinuation(runId);
        }
        else if (runId != null) deleteContinuation(runId);
        if (runId != null) cleanupRun(runId);
    }

    private void failRun(String runId, Exception exception) {
        if (runId == null) return;
        runStates.put(runId, AgentState.FAILED);
        if (metrics != null) metrics.recordRunFailed();
        try {
            RunManager runManager = runManager();
            if (runManager != null) runManager.fail(runId, FailureMessage.describe(exception));
            deleteContinuation(runId);
        } catch (Exception auditFailure) {
            exception.addSuppressed(auditFailure);
        }
        if (runId != null) cleanupRun(runId);
    }

    private void cancelRun(String runId) {
        if (runId != null) { runStates.put(runId, AgentState.CANCELLED); if (metrics != null) metrics.recordRunCancelled(); }
        RunManager runManager = runManager();
        if (runId == null || runManager == null) { if (runId != null) cleanupRun(runId); return; }
        try {
            io.github.git13166956007.aster.run.Run run = runManager.find(runId);
            if (run != null && !run.status().terminal()) runManager.cancel(runId);
        } catch (Exception exception) {
            // Cancellation is best effort after the execution thread has been interrupted.
        }
        if (runId != null) cleanupRun(runId);
    }

    private java.util.List<AgentInbox.InboxMessage> drainInbox(String runId) {
        if (runId == null) return java.util.List.of();
        AgentInbox inbox = runInboxes.get(runId);
        return inbox == null ? java.util.List.of() : inbox.drain(16);
    }

    private void cleanupRun(String runId) {
        if (runId == null) return;
        AgentInbox inbox = runInboxes.remove(runId);
        if (inbox != null) inbox.close();
    }

    private void recordEvent(String runId, String type, String payload) throws Exception {
        RunManager runManager = runManager();
        if (runId != null && runManager != null) runManager.event(runId, type, payload);
    }

    private void recordToolCall(String runId, ToolCall call) throws Exception {
        recordEvent(runId, "tool_call", toolPayload(call, null, false));
    }

    private void recordToolResult(String runId, ToolCall call, String result) throws Exception {
        recordEvent(runId, "tool_result", toolPayload(call, result, true));
    }

    private String toolPayload(ToolCall call, String result, boolean includeResult) throws Exception {
        ObjectNode value = objectMapper.createObjectNode();
        value.put("version", 1);
        value.put("toolCallId", call.id());
        value.put("name", call.name());
        value.set("arguments", call.arguments() == null ? objectMapper.createObjectNode() : call.arguments());
        if (includeResult) value.put("result", result);
        return objectMapper.writeValueAsString(value);
    }

    private void recordEventUnchecked(String runId, String type, String payload) {
        try {
            recordEvent(runId, type, payload);
        } catch (Exception exception) {
            throw new IllegalStateException("failed to persist run event", exception);
        }
    }

    private void persistContinuation(PendingExecution pending) throws Exception {
        AgentContinuationStore continuations = continuationStore();
        if (continuations != null) continuations.save(pending.runId, serializeContinuation(pending));
    }

    private void persistAsyncRequest(String runId, String prompt, List<ChatMessage> history,
                                     RunOptions options) throws Exception {
        AgentContinuationStore continuations = continuationStore();
        if (continuations == null) return;
        ObjectNode root = objectMapper.createObjectNode();
        root.put("kind", "async_request");
        root.put("prompt", prompt);
        root.set("options", writeOptions(options));
        root.set("history", writeMessages(history == null ? List.of() : history));
        continuations.save(runId, objectMapper.writeValueAsString(root));
    }

    AsyncRequest readAsyncRequest(String payload) throws Exception {
        if (payload == null || payload.isBlank()) return null;
        JsonNode root = objectMapper.readTree(payload);
        if (root == null || !"async_request".equals(root.path("kind").asString(null))) return null;
        return new AsyncRequest(root.path("prompt").asString(null), readMessages(root.path("history")),
                readOptions(root.path("options")));
    }

    private PendingExecution restoreContinuation(String runId) throws Exception {
        AgentContinuationStore continuations = continuationStore();
        if (continuations == null) return null;
        String payload = continuations.load(runId);
        if (payload == null || payload.isBlank()) return null;
        JsonNode root = objectMapper.readTree(payload);
        RunOptions options = readOptions(root.path("options"));
        List<ChatMessage> messages = readMessages(root.path("messages"));
        List<AgentTraceEvent> trace = readTrace(root.path("trace"));
        PendingToolApproval approval = readApproval(root.path("approval"));
        List<ToolDefinition> definitions = definitions(options);
        ExecutionBudget budget = new ExecutionBudget(options, root.path("toolCalls").asInt(0),
                root.path("remainingMillis").asLong(Long.MAX_VALUE));
        return new PendingExecution(runId, messages, trace, root.path("nextTurn").asInt(0), options, null,
                definitions, budget, approval, readRemainingCalls(root.path("remainingCalls")));
    }

    private String serializeContinuation(PendingExecution pending) throws Exception {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("nextTurn", pending.nextTurn);
        root.put("toolCalls", pending.budget.toolCalls);
        root.put("remainingMillis", pending.budget.remainingMillis());
        root.set("options", writeOptions(pending.options));
        root.set("messages", writeMessages(pending.messages));
        root.set("trace", writeTrace(pending.trace));
        root.set("approval", writeApproval(pending.approval));
        root.set("remainingCalls", writeToolCalls(pending.remainingCalls));
        return objectMapper.writeValueAsString(root);
    }

    private tools.jackson.databind.node.ArrayNode writeToolCalls(List<ToolCall> calls) {
        tools.jackson.databind.node.ArrayNode result = objectMapper.createArrayNode();
        for (ToolCall call : calls) {
            ObjectNode node = result.addObject();
            putNullable(node, "id", call.id());
            node.put("name", call.name());
            node.set("arguments", call.arguments() == null ? objectMapper.createObjectNode() : call.arguments());
        }
        return result;
    }

    private List<ToolCall> readRemainingCalls(JsonNode node) {
        if (node == null || !node.isArray()) return List.of();
        List<ToolCall> result = new ArrayList<ToolCall>();
        for (JsonNode item : node) {
            result.add(new ToolCall(item.path("id").asString(null), item.path("name").asString(null),
                    item.path("arguments")));
        }
        return List.copyOf(result);
    }

    private ObjectNode writeOptions(RunOptions options) {
        ObjectNode node = objectMapper.createObjectNode();
        putNullable(node, "modelId", options.modelId());
        node.put("mode", options.mode().name());
        node.put("systemPrompt", options.systemPrompt());
        node.put("maxTurns", options.maxTurns());
        node.put("maxToolCalls", options.maxToolCalls());
        node.put("timeoutSeconds", options.timeoutSeconds());
        node.put("maxDepth", options.maxDepth());
        node.put("approvalMode", options.approvalMode().name());
        putNullable(node, "reasoningEffort", options.reasoningEffort());
        ObjectNode permissions = node.putObject("permissions");
        options.permissions().forEach(permissions::put);
        putNullable(node, "memoryNamespace", options.memoryNamespace());
        putNullable(node, "memorySubjectKey", options.memorySubjectKey());
        putNullable(node, "agentId", options.agentId());
        writeSet(node, "allowedToolNames", options.allowedToolNames());
        writeSet(node, "skillIds", options.skillIds());
        return node;
    }

    private RunOptions readOptions(JsonNode node) {
        String modelId = node.path("modelId").asString(null);
        AgentMode mode = AgentMode.parse(node.path("mode").asString(AgentMode.CHAT.name()));
        return new RunOptions(modelId, mode, node.path("maxTurns").asInt(maxTurns),
                node.path("systemPrompt").asString(""), readSet(node.path("allowedToolNames")),
                readSet(node.path("skillIds")), node.path("maxToolCalls").asInt(64),
                node.path("timeoutSeconds").asInt(300), node.path("maxDepth").asInt(4),
                node.path("memoryNamespace").asString(null), node.path("memorySubjectKey").asString(null),
                node.path("agentId").asString(null), readMap(node.path("permissions")),
                ApprovalMode.parse(node.path("approvalMode").asString(ApprovalMode.REQUEST_APPROVAL.name())),
                node.path("reasoningEffort").asString(null));
    }

    private ArrayNode writeMessages(List<ChatMessage> messages) {
        ArrayNode array = objectMapper.createArrayNode();
        for (ChatMessage message : messages) array.add(
                io.github.git13166956007.aster.session.event.SessionEventCodec.message(objectMapper, message));
        return array;
    }

    private List<ChatMessage> readMessages(JsonNode array) {
        List<ChatMessage> messages = new ArrayList<ChatMessage>();
        for (JsonNode node : array) messages.add(
                io.github.git13166956007.aster.session.event.SessionEventCodec.readMessage(node));
        return messages;
    }

    private List<ToolCall> readToolCalls(JsonNode array) {
        List<ToolCall> calls = new ArrayList<ToolCall>();
        for (JsonNode node : array) {
            calls.add(new ToolCall(node.path("id").asString(null), node.path("name").asString(null),
                    node.path("arguments").deepCopy()));
        }
        return calls;
    }

    private ArrayNode writeTrace(List<AgentTraceEvent> trace) {
        ArrayNode array = objectMapper.createArrayNode();
        for (AgentTraceEvent event : trace) {
            ObjectNode node = array.addObject();
            putNullable(node, "type", event.type());
            putNullable(node, "name", event.name());
            putNullable(node, "content", event.content());
            putNullable(node, "reasoningContent", event.reasoningContent());
            putNullable(node, "result", event.result());
            putNullable(node, "promptTokens", event.promptTokens());
            putNullable(node, "completionTokens", event.completionTokens());
            putNullable(node, "totalTokens", event.totalTokens());
            if (event.arguments() != null) node.set("arguments", event.arguments().deepCopy());
        }
        return array;
    }

    private List<AgentTraceEvent> readTrace(JsonNode array) {
        List<AgentTraceEvent> trace = new ArrayList<AgentTraceEvent>();
        for (JsonNode node : array) {
            trace.add(new AgentTraceEvent(node.path("type").asString(null), node.path("name").asString(null),
                    node.has("arguments") ? node.path("arguments").deepCopy() : null,
                    node.path("content").asString(null), node.path("result").asString(null),
                    integerValue(node, "promptTokens"), integerValue(node, "completionTokens"),
                    integerValue(node, "totalTokens"), node.path("reasoningContent").asString(null)));
        }
        return trace;
    }

    private static Integer integerValue(JsonNode node, String field) {
        return node.has(field) && node.path(field).isIntegralNumber() ? node.path(field).asInt() : null;
    }

    private ObjectNode writeApproval(PendingToolApproval approval) {
        ObjectNode node = objectMapper.createObjectNode();
        putNullable(node, "toolCallId", approval.toolCallId());
        putNullable(node, "toolName", approval.toolName());
        putNullable(node, "delegatedRunId", approval.delegatedRunId());
        node.set("arguments", approval.arguments() == null ? objectMapper.createObjectNode() : approval.arguments().deepCopy());
        return node;
    }

    private PendingToolApproval readApproval(JsonNode node) {
        return new PendingToolApproval(node.path("toolCallId").asString(null), node.path("toolName").asString(null),
                node.path("arguments").deepCopy(), node.path("delegatedRunId").asString(null));
    }

    private static void putNullable(ObjectNode node, String name, String value) {
        if (value == null) node.putNull(name);
        else node.put(name, value);
    }

    private static void putNullable(ObjectNode node, String name, Integer value) {
        if (value == null) node.putNull(name);
        else node.put(name, value);
    }

    private static void writeSet(ObjectNode node, String name, java.util.Set<String> values) {
        if (values == null) {
            node.putNull(name);
            return;
        }
        ArrayNode array = node.putArray(name);
        values.forEach(array::add);
    }

    record AsyncRequest(String prompt, List<ChatMessage> history, AgentLoop.RunOptions options) {
    }

    private static java.util.Set<String> readSet(JsonNode array) {
        if (array == null || array.isNull() || array.isMissingNode()) return null;
        java.util.Set<String> result = new java.util.LinkedHashSet<String>();
        for (JsonNode value : array) {
            String item = value.asString(null);
            if (item != null) result.add(item);
        }
        return result;
    }

    private static Map<String, String> readMap(JsonNode object) {
        if (object == null || object.isNull() || object.isMissingNode() || !object.isObject()) return Map.of();
        Map<String, String> result = new java.util.LinkedHashMap<String, String>();
        object.properties().forEach(entry -> result.put(entry.getKey(), entry.getValue().asString("")));
        return result;
    }

    private void deleteContinuation(String runId) throws Exception {
        AgentContinuationStore continuations = continuationStore();
        if (continuations != null && runId != null) continuations.delete(runId);
    }

    /** Streams immediately and periodically persists the current bounded content block. */
    private static final class RunDeltaBuffer {
        private static final java.util.concurrent.ScheduledExecutorService FLUSHER =
                java.util.concurrent.Executors.newScheduledThreadPool(2, task -> {
                    Thread thread = new Thread(task, "aster-run-text-flush");
                    thread.setDaemon(true);
                    return thread;
                });
        private final String runId;
        private final RunManager runManager;
        private final AgentStreamListener listener;
        private final String tenant;
        private final java.util.concurrent.ScheduledFuture<?> periodic;
        private Exception writeFailure;
        private boolean sawText;
        private boolean sawReasoning;
        private boolean closed;

        private RunDeltaBuffer(String runId, RunManager runManager, AgentStreamListener listener) {
            this.runId = runId;
            this.runManager = runManager;
            this.listener = listener;
            this.tenant = io.github.git13166956007.aster.security.TenantContext.get();
            this.periodic = runId == null || runManager == null ? null
                    : FLUSHER.scheduleWithFixedDelay(this::flushPeriodic, 1, 1, java.util.concurrent.TimeUnit.SECONDS);
        }

        private synchronized void text(String delta) {
            publish("model_delta", delta, false);
        }

        private synchronized void reasoning(String delta) {
            publish("reasoning_delta", delta, true);
        }

        private void publish(String type, String delta, boolean reasoning) {
            if (closed || delta == null || delta.isEmpty()) return;
            if (writeFailure != null) throw new IllegalStateException("failed to persist run text", writeFailure);
            if (runId != null && runManager != null) {
                try { runManager.textDelta(runId, type, delta); }
                catch (Exception exception) { throw new IllegalStateException("failed to record run text", exception); }
            }
            if (reasoning) {
                sawReasoning = true;
                listener.onReasoning(delta);
            } else {
                sawText = true;
                listener.onText(delta);
            }
        }

        private synchronized void emitMissing(ModelResponse response, ModelStreamListener source) {
            if (response == null) return;
            if (!sawReasoning && response.reasoningContent() != null) source.onReasoning(response.reasoningContent());
            if (!sawText && response.content() != null) source.onText(response.content());
        }

        private synchronized void flushPeriodic() {
            if (closed || writeFailure != null) return;
            io.github.git13166956007.aster.security.TenantContext.set(tenant);
            try { runManager.flushText(runId); }
            catch (Exception exception) { writeFailure = exception; }
            finally { io.github.git13166956007.aster.security.TenantContext.clear(); }
        }

        private synchronized void flushAll() {
            if (closed) return;
            closed = true;
            if (periodic != null) periodic.cancel(false);
            try {
                if (runId != null && runManager != null) runManager.finishText(runId);
                if (writeFailure != null) throw new IllegalStateException("failed to persist run text", writeFailure);
            } catch (Exception exception) {
                throw new IllegalStateException("failed to finish run text", exception);
            }
        }
    }

    @Override
    public void close() {
        asyncExecutor.shutdownNow();
        modelExecutor.shutdownNow();
        activeRuns.clear();
        activeThreads.values().forEach(Thread::interrupt);
        activeThreads.clear();
    }

        record RunOptions(String modelId, AgentMode mode, int maxTurns, String systemPrompt,
                              java.util.Set<String> allowedToolNames, java.util.Set<String> skillIds,
                              int maxToolCalls, int timeoutSeconds, int maxDepth,
                              String memoryNamespace, String memorySubjectKey, String agentId,
                              Map<String, String> permissions, ApprovalMode approvalMode, String reasoningEffort) {
        public RunOptions(String modelId, AgentMode mode, int maxTurns, String systemPrompt,
                          Set<String> allowedToolNames, Set<String> skillIds, int maxToolCalls,
                          int timeoutSeconds, int maxDepth, String memoryNamespace, String memorySubjectKey,
                          String agentId, Map<String, String> permissions, ApprovalMode approvalMode) {
            this(modelId, mode, maxTurns, systemPrompt, allowedToolNames, skillIds, maxToolCalls, timeoutSeconds,
                    maxDepth, memoryNamespace, memorySubjectKey, agentId, permissions, approvalMode, null);
        }
        public RunOptions {
            permissions = permissions == null ? Map.of() : Map.copyOf(permissions);
            if (approvalMode == null) approvalMode = ApprovalMode.REQUEST_APPROVAL;
        }
        RunOptions withReasoningEffort(String effort) {
            return new RunOptions(modelId, mode, maxTurns, systemPrompt, allowedToolNames, skillIds, maxToolCalls,
                    timeoutSeconds, maxDepth, memoryNamespace, memorySubjectKey, agentId, permissions, approvalMode, effort);
        }
    }

    private static final class PendingExecution {
        private final String runId;
        private final List<ChatMessage> messages;
        private final List<AgentTraceEvent> trace;
        private final int nextTurn;
        private final RunOptions options;
        private String apiKey;
        private final List<io.github.git13166956007.aster.tool.ToolDefinition> definitions;
        private final ExecutionBudget budget;
        private final PendingToolApproval approval;
        private final List<ToolCall> remainingCalls;

        private PendingExecution(String runId, List<ChatMessage> messages, List<AgentTraceEvent> trace, int nextTurn,
                                 RunOptions options, String apiKey,
                                 List<io.github.git13166956007.aster.tool.ToolDefinition> definitions,
                                 ExecutionBudget budget, PendingToolApproval approval,
                                 List<ToolCall> remainingCalls) {
            this.runId = runId;
            this.messages = messages;
            this.trace = trace;
            this.nextTurn = nextTurn;
            this.options = options;
            this.apiKey = apiKey;
            this.definitions = definitions;
            this.budget = budget;
            this.approval = approval;
            this.remainingCalls = remainingCalls == null ? List.of() : List.copyOf(remainingCalls);
        }
    }

    private final class ExecutionBudget {
        private final int maxToolCalls;
        private final String reasoningEffort;
        private final long deadlineNanos;
        private int toolCalls;
        private final java.util.Map<String, String> toolResults = new java.util.HashMap<String, String>();
        private final java.util.Map<String, Integer> duplicateAttempts = new java.util.HashMap<String, Integer>();
        private String lastTurnSignature;
        private int repeatedPlanTurns;
        private boolean turnHadFreshToolExecution;

        private ExecutionBudget(RunOptions options) {
            this.maxToolCalls = options.maxToolCalls();
            this.reasoningEffort = options.reasoningEffort();
            this.deadlineNanos = options.timeoutSeconds() == 0 ? Long.MAX_VALUE
                    : System.nanoTime() + options.timeoutSeconds() * 1_000_000_000L;
        }

        private ExecutionBudget(RunOptions options, int toolCalls, long remainingMillis) {
            this.maxToolCalls = options.maxToolCalls();
            this.reasoningEffort = options.reasoningEffort();
            this.toolCalls = Math.max(0, toolCalls);
            this.deadlineNanos = remainingMillis == Long.MAX_VALUE ? Long.MAX_VALUE
                    : System.nanoTime() + Math.max(0, remainingMillis) * 1_000_000L;
        }

        private long remainingMillis() {
            return deadlineNanos == Long.MAX_VALUE ? Long.MAX_VALUE
                    : Math.max(0, (deadlineNanos - System.nanoTime()) / 1_000_000L);
        }

        private void check() {
            if (System.nanoTime() > deadlineNanos) {
                throw new AgentBudgetExceededException("agent timeout exceeded");
            }
        }

        private void beforeToolCall() {
            check();
            if (toolCalls >= maxToolCalls) {
                throw new AgentBudgetExceededException("maximum tool calls exceeded: " + maxToolCalls);
            }
            toolCalls++;
        }

        /**
         * Immediate identical retries add no information and can otherwise loop through approval
         * indefinitely. A different intervening call resets this cache, so A -> B -> A remains valid.
         */
        private String cachedToolResult(ToolCall call) {
            String key = toolKey(call);
            String cached = toolResults.get(key);
            if (cached == null) return null;
            int attempts = duplicateAttempts.getOrDefault(key, 0) + 1;
            duplicateAttempts.put(key, attempts);
            if (attempts >= 3) {
                throw new AgentBudgetExceededException("repeated identical tool call made no progress: "
                        + call.name());
            }
            return "Duplicate tool call suppressed. Use the result already returned below and choose "
                    + "a different next step:\n" + cached;
        }

        private void rememberToolResult(ToolCall call, String result) {
            String key = toolKey(call);
            if (!toolResults.containsKey(key)) turnHadFreshToolExecution = true;
            toolResults.putIfAbsent(key, result == null ? "" : result);
            duplicateAttempts.putIfAbsent(key, 0);
        }

        private void observeModelTurn(ModelResponse response) {
            if (response == null || response.toolCalls() == null || response.toolCalls().isEmpty()) return;
            turnHadFreshToolExecution = false;
        }

        private void finishModelTurn() {
            if (!turnHadFreshToolExecution) repeatedPlanTurns++;
            else repeatedPlanTurns = 0;
            turnHadFreshToolExecution = false;
            if (repeatedPlanTurns >= 4) {
                throw new AgentBudgetExceededException("agent repeated the same plan and tool calls without progress");
            }
        }

        private String toolKey(ToolCall call) {
            String arguments;
            try {
                arguments = objectMapper.writeValueAsString(call.arguments() == null
                        ? objectMapper.createObjectNode() : call.arguments());
            } catch (Exception exception) {
                arguments = String.valueOf(call.arguments());
            }
            return call.name() + "|" + arguments;
        }
    }

    private <T> T runWithBudget(java.util.concurrent.Callable<T> task, ExecutionBudget budget) throws Exception {
        long remainingMillis = budget.remainingMillis();
        if (remainingMillis == Long.MAX_VALUE) return task.call();
        if (remainingMillis <= 0) throw new AgentBudgetExceededException("agent timeout exceeded");
        Scope executionScope = executionScopes.get();
        var principal = SecurityContext.get();
        String tenant = io.github.git13166956007.aster.security.TenantContext.get();
        Future<T> future = modelExecutor.submit(() -> {
            Scope previous = executionScopes.get();
            var previousPrincipal = SecurityContext.get();
            String previousTenant = io.github.git13166956007.aster.security.TenantContext.get();
            if (executionScope != null) executionScopes.set(executionScope);
            if (principal != null) SecurityContext.set(principal);
            else io.github.git13166956007.aster.security.TenantContext.set(tenant);
            try {
                return task.call();
            } finally {
                if (previous == null) executionScopes.remove(); else executionScopes.set(previous);
                SecurityContext.clear();
                if (previousPrincipal != null) SecurityContext.set(previousPrincipal);
                else io.github.git13166956007.aster.security.TenantContext.set(previousTenant);
            }
        });
        try {
            return future.get(remainingMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException exception) {
            future.cancel(true);
            throw new AgentBudgetExceededException("agent timeout exceeded");
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof Exception checked) throw checked;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException(cause);
        } catch (InterruptedException exception) {
            future.cancel(true);
            throw exception;
        }
    }
}
