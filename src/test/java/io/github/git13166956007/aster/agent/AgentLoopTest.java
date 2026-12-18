package io.github.git13166956007.aster.agent;

import io.github.git13166956007.aster.test.AgentTestSupport;
import tools.jackson.databind.node.JsonNodeFactory;
import io.github.git13166956007.aster.tool.ToolDefinition;
import io.github.git13166956007.aster.tool.ToolRegistry;
import io.github.git13166956007.aster.run.InMemoryRunStore;
import io.github.git13166956007.aster.run.RunManager;
import io.github.git13166956007.aster.run.RunStatus;
import io.github.git13166956007.aster.run.RunStore;
import io.github.git13166956007.aster.context.ContextManager;
import io.github.git13166956007.aster.context.ContextProvider;
import io.github.git13166956007.aster.context.ContextFragment;
import io.github.git13166956007.aster.context.InMemoryConversationStore;
import io.github.git13166956007.aster.security.ApprovalMode;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentLoopTest {
    @Test
    void runsSubAgentAsynchronouslyAndCanCancelTheLiveModelCall() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        ChatModel model = (messages, definitions) -> {
            started.countDown();
            Thread.sleep(10_000);
            return new ModelResponse("late result", List.of(), "stop");
        };
        RunManager runs = new RunManager(new InMemoryRunStore());
        AgentLoop loop = AgentTestSupport.loop(model, new ToolRegistry(), null, null, null, runs, null,
                new ObjectMapper(), 2);
        try {
            AgentRunHandle handle = loop.runAsync("background task", null, List.of(),
                    new AgentExecutionOptions(null, AgentMode.EXECUTION, "", 2, null, null, 4, 300, 4),
                    AgentRunContext.child(null, io.github.git13166956007.aster.run.RunKind.SUB_AGENT,
                            null, null, null, "worker"));

            assertTrue(started.await(2, TimeUnit.SECONDS));
            assertEquals(RunStatus.RUNNING, runs.find(handle.runId()).status());
            assertTrue(handle.cancel());
            assertEquals(RunStatus.CANCELLED, runs.find(handle.runId()).status());

            Thread.sleep(100);
            assertEquals(RunStatus.CANCELLED, runs.find(handle.runId()).status());
        } finally {
            loop.close();
        }
    }

    @Test
    void instructsConversationAgentsToTrackSubstantialTasksWhenTodoToolsAreAvailable() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        new io.github.git13166956007.aster.tool.TodoToolProvider(new ObjectMapper(),
                new io.github.git13166956007.aster.todo.InMemoryTodoStore()).register(tools);
        List<String> prompts = new ArrayList<>();
        ChatModel model = (messages, definitions) -> {
            prompts.add(messages.get(0).content());
            return new ModelResponse("done", List.of(), "stop");
        };
        AgentLoop loop = AgentTestSupport.loop(model, tools, 2);
        try {
            loop.runDetailed("multi-step work", null, List.of(), null, null, AgentMode.CHAT,
                    "conversation", "conversation-1", AgentRunContext.chat("conversation-1", null), ApprovalMode.FULL_ACCESS);
            loop.runDetailed("plan work", null, List.of(), null, null, AgentMode.PLANNING,
                    "conversation", "conversation-1", AgentRunContext.chat("conversation-1", null), ApprovalMode.FULL_ACCESS);
            assertTrue(prompts.get(0).contains("todo_start"));
            assertFalse(prompts.get(1).contains("todo_start"));
        } finally {
            loop.close();
        }
    }

    @Test
    void executesToolThenReturnsFinalAnswer() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        AtomicInteger executions = new AtomicInteger();
        tools.register(new ToolDefinition("demo_echo", "Echo a value.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> {
            executions.incrementAndGet();
            return "tool-result";
        });

        ChatModel model = new ChatModel() {
            private int calls;

            @Override
            public ModelResponse complete(List<ChatMessage> messages,
                                          List<ToolDefinition> definitions) {
                calls++;
                if (calls == 1) {
                    return new ModelResponse(null,
                            Collections.singletonList(new ToolCall(
                                    "call-1", "demo_echo", JsonNodeFactory.instance.objectNode())),
                            "tool_calls");
                }
                return new ModelResponse("done", Collections.emptyList(), "stop");
            }
        };

        AgentRunResult result = AgentTestSupport.loop(model, tools, 2).runDetailed("hello");
        assertEquals("done", result.answer());
        assertEquals(1, executions.get());
        assertEquals(3, result.conversationMessages().size());
        assertEquals(ChatMessage.Role.ASSISTANT, result.conversationMessages().get(0).role());
        assertEquals("demo_echo", result.conversationMessages().get(0).toolCalls().get(0).name());
        assertEquals(ChatMessage.Role.TOOL, result.conversationMessages().get(1).role());
        assertEquals(ChatMessage.Role.ASSISTANT, result.conversationMessages().get(2).role());
    }

    @Test
    void planningModeGetsEnoughTurnsForReadOnlyProjectInspection() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        AtomicInteger modelCalls = new AtomicInteger();
        ChatModel model = (messages, definitions) -> {
            int call = modelCalls.incrementAndGet();
            if (call <= 3) {
                return new ModelResponse(null,
                        List.of(new ToolCall("plan-read-" + call, "time_now",
                                JsonNodeFactory.instance.objectNode())), "tool_calls");
            }
            return new ModelResponse("## Implementation plan\n\n1. Inspect\n2. Verify", List.of(), "stop");
        };

        AgentExecutionOptions options = new AgentExecutionOptions(null, AgentMode.PLANNING, "", 1,
                Set.of("time_now"), null, 16, 300, 4, Map.of(), ApprovalMode.REQUEST_APPROVAL);
        AgentLoop loop = AgentTestSupport.loop(model, tools, 1);
        try {
            AgentRunResult result = loop.runDetailed("plan a read-only inspection", null, List.of(), options);
            assertEquals("## Implementation plan\n\n1. Inspect\n2. Verify", result.answer());
            assertEquals(4, modelCalls.get());
        } finally {
            loop.close();
        }
    }

    @Test
    void productiveTaskContinuesBeyondLegacyTurnLimit() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        AtomicInteger executions = new AtomicInteger();
        tools.register(new ToolDefinition("lookup_step", "Look up the next step.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> {
                    executions.incrementAndGet();
                    return "step-" + arguments.path("step").asInt();
                });
        AtomicInteger modelCalls = new AtomicInteger();
        ChatModel model = (messages, definitions) -> {
            int call = modelCalls.incrementAndGet();
            if (call <= 5) {
                return new ModelResponse(null, List.of(new ToolCall("lookup-" + call, "lookup_step",
                        JsonNodeFactory.instance.objectNode().put("step", call))), "tool_calls");
            }
            return new ModelResponse("completed long task", List.of(), "stop");
        };
        AgentExecutionOptions options = new AgentExecutionOptions(null, AgentMode.CHAT, "", 2,
                Set.of("lookup_step"), null, 20, 300, 4, Map.of(), ApprovalMode.FULL_ACCESS);
        AgentLoop loop = AgentTestSupport.loop(model, tools, 2);
        try {
            AgentRunResult result = loop.runDetailed("finish all steps", null, List.of(), options);
            assertEquals("completed long task", result.answer());
            assertEquals(5, executions.get());
            assertEquals(6, modelCalls.get());
        } finally {
            loop.close();
        }
    }

    @Test
    void identicalImmediateToolCallReusesResultAndLetsModelContinue() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        AtomicInteger executions = new AtomicInteger();
        tools.register(new ToolDefinition("weather", "Return a weather forecast.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> {
                    executions.incrementAndGet();
                    return "tomorrow: snow";
                });
        AtomicInteger modelCalls = new AtomicInteger();
        ChatModel model = (messages, definitions) -> {
            int call = modelCalls.incrementAndGet();
            if (call <= 2) {
                return new ModelResponse(null, List.of(new ToolCall("weather-" + call, "weather",
                        JsonNodeFactory.instance.objectNode().put("city", "咸阳"))), "tool_calls");
            }
            return new ModelResponse("weather received; route next", List.of(), "stop");
        };
        AgentExecutionOptions options = new AgentExecutionOptions(null, AgentMode.CHAT, "", 20,
                Set.of("weather"), null, 20, 300, 4, Map.of(), ApprovalMode.FULL_ACCESS);
        AgentLoop loop = AgentTestSupport.loop(model, tools, 20);
        try {
            AgentRunResult result = loop.runDetailed("weather route", null, List.of(), options);
            assertEquals("weather received; route next", result.answer());
            assertEquals(1, executions.get());
        } finally {
            loop.close();
        }
    }

    @Test
    void repeatedIdenticalToolCallsWithoutProgressAreStopped() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        AtomicInteger executions = new AtomicInteger();
        tools.register(new ToolDefinition("weather", "Return a weather forecast.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> {
                    executions.incrementAndGet();
                    return "tomorrow: snow";
                });
        ChatModel model = (messages, definitions) -> new ModelResponse(null,
                List.of(new ToolCall("weather-" + System.nanoTime(), "weather",
                        JsonNodeFactory.instance.objectNode().put("city", "咸阳"))), "tool_calls");
        AgentExecutionOptions options = new AgentExecutionOptions(null, AgentMode.CHAT, "", 20,
                Set.of("weather"), null, 20, 300, 4, Map.of(), ApprovalMode.FULL_ACCESS);
        AgentLoop loop = AgentTestSupport.loop(model, tools, 20);
        try {
            assertThrows(AgentBudgetExceededException.class,
                    () -> loop.runDetailed("weather route", null, List.of(), options));
            assertEquals(1, executions.get());
        } finally {
            loop.close();
        }
    }

    @Test
    void fullAccessExecutesApprovalRequiredToolWithoutPausing() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        AtomicInteger executions = new AtomicInteger();
        tools.register(new ToolDefinition("approval_tool", "Approval tool.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> {
            executions.incrementAndGet();
            return "tool-result";
        });
        tools.setApprovalRequired("approval_tool", true);
        ChatModel model = new ChatModel() {
            private int calls;

            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                return calls++ == 0
                        ? new ModelResponse(null, List.of(new ToolCall("approval-1", "approval_tool",
                                JsonNodeFactory.instance.objectNode())), "tool_calls")
                        : new ModelResponse("done", List.of(), "stop");
            }
        };
        AgentExecutionOptions options = new AgentExecutionOptions(null, AgentMode.EXECUTION, "", 2,
                Set.of("approval_tool"), null, 4, 300, 4, Map.of(), ApprovalMode.FULL_ACCESS);

        AgentRunResult result = AgentTestSupport.loop(model, tools, 2)
                .runDetailed("hello", null, List.of(), options);

        assertEquals("done", result.answer());
        assertEquals(1, executions.get());
        assertEquals(null, result.pendingApproval());
    }

    @Test
    void delegatesToExecutionSubAgentAndReturnsItsResultToParent() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        SubAgentProfileRegistry profiles = new SubAgentProfileRegistry(new InMemorySubAgentProfileStore(), 8);
        SubAgentProfile worker = profiles.create("Research worker", AgentMode.EXECUTION, null, "", 2,
                List.of(), List.of(), true);
        RunManager runs = new RunManager(new InMemoryRunStore());
        ChatModel model = new ChatModel() {
            private int calls;

            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                calls++;
                if (calls == 1) {
                    assertTrue(definitions.stream().anyMatch(definition ->
                            "delegate_to_subagent".equals(definition.name())));
                    return new ModelResponse(null, List.of(new ToolCall("delegate-1", "delegate_to_subagent",
                            new ObjectMapper().createObjectNode().put("profileId", worker.id())
                                    .put("task", "delegate task"))), "tool_calls");
                }
                if (messages.get(messages.size() - 1).role() == ChatMessage.Role.USER) {
                    return new ModelResponse("child answer", List.of(), "stop");
                }
                return new ModelResponse("parent answer", List.of(), "stop");
            }
        };

        AgentLoop loop = AgentTestSupport.loop(model, tools, null, null, null, runs, null,
                new ObjectMapper(), 4);
        loop.setSubAgentRunner(new SubAgentRunner(loop, profiles));

        AgentRunResult result = loop.runDetailed("parent task", null, List.of());

        assertEquals("parent answer", result.answer());
        assertTrue(result.trace().stream().anyMatch(event ->
                "delegate_to_subagent".equals(event.name()) && event.result().contains("child answer")));
        assertEquals(1, runs.list().stream().filter(run -> run.kind() == io.github.git13166956007.aster.run.RunKind.SUB_AGENT).count());
        assertTrue(runs.events(result.runId()).stream().anyMatch(event -> "sub_agent_completed".equals(event.type())));
    }

    @Test
    void propagatesSubAgentApprovalBackToTheParentRun() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        AtomicInteger executions = new AtomicInteger();
        tools.register(new ToolDefinition("child_approval_tool", "Approval tool.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> {
            executions.incrementAndGet();
            return "child tool result";
        });
        tools.setApprovalRequired("child_approval_tool", true);
        SubAgentProfileRegistry profiles = new SubAgentProfileRegistry(new InMemorySubAgentProfileStore(), 8);
        SubAgentProfile worker = profiles.create("Approval worker", AgentMode.EXECUTION, null, "", 3,
                List.of("child_approval_tool"), List.of(), true);
        RunManager runs = new RunManager(new InMemoryRunStore());
        InMemoryAgentContinuationStore continuations = new InMemoryAgentContinuationStore();
        ChatModel model = new ChatModel() {
            private int calls;

            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                switch (calls++) {
                    case 0:
                        return new ModelResponse(null, List.of(new ToolCall("delegate-approval", "delegate_to_subagent",
                                new ObjectMapper().createObjectNode().put("profileId", worker.id())
                                        .put("task", "run approval task"))), "tool_calls");
                    case 1:
                        return new ModelResponse(null, List.of(new ToolCall("child-approval", "child_approval_tool",
                                JsonNodeFactory.instance.objectNode())), "tool_calls");
                    case 2:
                        return new ModelResponse("child completed", List.of(), "stop");
                    default:
                        return new ModelResponse("parent completed", List.of(), "stop");
                }
            }
        };
        AgentLoop loop = AgentTestSupport.loop(model, tools, null, null, null, runs, continuations,
                new ObjectMapper(), 4);
        loop.setSubAgentRunner(new SubAgentRunner(loop, profiles));

        AgentRunResult pending = loop.runDetailed("parent task", null, List.of());

        assertNotNull(pending.pendingApproval());
        assertNotNull(pending.pendingApproval().delegatedRunId());
        assertEquals(RunStatus.WAITING_APPROVAL, runs.find(pending.runId()).status());
        assertEquals(RunStatus.WAITING_APPROVAL, runs.find(pending.pendingApproval().delegatedRunId()).status());

        AgentRunResult result = loop.resumeApproval(pending.runId(), true);

        assertEquals("parent completed", result.answer());
        assertEquals(1, executions.get());
        assertEquals(RunStatus.COMPLETED, runs.find(pending.runId()).status());
        assertEquals(RunStatus.COMPLETED, runs.find(result.runId()).status());
    }

    @Test
    void streamsDelegationThroughTheNormalToolLifecycle() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        SubAgentProfileRegistry profiles = new SubAgentProfileRegistry(new InMemorySubAgentProfileStore(), 8);
        SubAgentProfile worker = profiles.create("Streaming worker", AgentMode.EXECUTION, null, "", 2,
                List.of(), List.of(), true);
        ChatModel model = new ChatModel() {
            private int completeCalls;
            private int streamCalls;

            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                completeCalls++;
                return new ModelResponse("child streamed result", List.of(), "stop");
            }

            @Override
            public ModelResponse stream(List<ChatMessage> messages, List<ToolDefinition> definitions,
                                        String apiKey, ModelStreamListener listener) {
                streamCalls++;
                if (streamCalls == 1) {
                    return new ModelResponse(null, List.of(new ToolCall("delegate-stream", "delegate_to_subagent",
                            new ObjectMapper().createObjectNode().put("profileId", worker.id())
                                    .put("task", "stream task"))), "tool_calls");
                }
                listener.onText("parent streamed answer");
                return new ModelResponse("parent streamed answer", List.of(), "stop");
            }
        };
        AgentLoop loop = AgentTestSupport.loop(model, tools, null, null, null, null, null,
                new ObjectMapper(), 4);
        loop.setSubAgentRunner(new SubAgentRunner(loop, profiles));
        List<String> events = new ArrayList<>();

        AgentRunResult result = loop.runStreaming("parent task", null, List.of(),
                new AgentStreamListener() {
                    @Override
                    public void onText(String delta) {
                        events.add("text:" + delta);
                    }

                    @Override
                    public void onToolCall(ToolCall call) {
                        events.add("call:" + call.name());
                    }

                    @Override
                    public void onToolResult(AgentTraceEvent event) {
                        events.add("result:" + event.result());
                    }
                });

        assertEquals("parent streamed answer", result.answer());
        assertEquals(List.of("call:delegate_to_subagent", "result:Sub-agent " + worker.id()
                + " completed:\nchild streamed result", "text:parent streamed answer"), events);
    }

    @Test
    void rejectsDelegationWhenParentSubAgentDepthLimitIsZero() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        SubAgentProfileRegistry profiles = new SubAgentProfileRegistry(new InMemorySubAgentProfileStore(), 8);
        SubAgentProfile worker = profiles.create("Depth limited", AgentMode.EXECUTION, null, "", 2,
                List.of(), List.of(), true, 64, 300, 4);
        RunManager runs = new RunManager(new InMemoryRunStore());
        ChatModel model = new ChatModel() {
            private int calls;

            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                if (calls++ == 0) {
                    return new ModelResponse(null, List.of(new ToolCall("delegate-depth", "delegate_to_subagent",
                            new ObjectMapper().createObjectNode().put("profileId", worker.id())
                                    .put("task", "should be rejected"))), "tool_calls");
                }
                return new ModelResponse("parent recovered", List.of(), "stop");
            }
        };
        AgentLoop loop = AgentTestSupport.loop(model, tools, null, null, null, runs, null,
                new ObjectMapper(), 4);
        loop.setSubAgentRunner(new SubAgentRunner(loop, profiles));

        AgentRunResult result = loop.runDetailed("parent task", null, List.of(),
                new AgentExecutionOptions(null, AgentMode.CHAT, "", 4, null, null, 64, 300, 0));

        assertEquals("parent recovered", result.answer());
        assertEquals(0, runs.list().stream().filter(run -> run.kind() == io.github.git13166956007.aster.run.RunKind.SUB_AGENT).count());
        assertTrue(runs.events(result.runId()).stream().anyMatch(event -> "sub_agent_failed".equals(event.type())));
    }

    @Test
    void streamsTextAndToolLifecycleEvents() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        tools.register(new ToolDefinition("demo_echo", "Echo a value.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> "tool-result");
        List<String> text = new ArrayList<>();
        List<String> events = new ArrayList<>();

        ChatModel model = new ChatModel() {
            private int calls;

            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                throw new UnsupportedOperationException("streaming test model");
            }

            @Override
            public ModelResponse stream(List<ChatMessage> messages, List<ToolDefinition> definitions,
                                        String apiKey, ModelStreamListener listener) {
                calls++;
                if (calls == 1) {
                    return new ModelResponse(null,
                            Collections.singletonList(new ToolCall(
                                    "call-1", "demo_echo", JsonNodeFactory.instance.objectNode())),
                            "tool_calls");
                }
                listener.onText("done");
                return new ModelResponse("done", Collections.emptyList(), "stop");
            }
        };

        AgentRunResult result = AgentTestSupport.loop(model, tools, 2).runStreaming("hello", null,
                new AgentStreamListener() {
                    @Override
                    public void onText(String delta) {
                        text.add(delta);
                    }

                    @Override
                    public void onToolCall(ToolCall call) {
                        events.add("call:" + call.name());
                    }

                    @Override
                    public void onToolResult(AgentTraceEvent event) {
                        events.add("result:" + event.result());
                    }
                });

        assertEquals("done", result.answer());
        assertEquals(Collections.singletonList("done"), text);
        assertEquals(List.of("call:demo_echo", "result:tool-result"), events);
    }

    @Test
    void planningModeOnlyExposesReadOnlyInspectionTools() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        tools.register(new ToolDefinition("workspace_read_file", "Read a file.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> "file");
        tools.register(new ToolDefinition("workspace_write_file", "Write a file.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> "written");
        tools.register(new ToolDefinition("demo_echo", "Echo a value.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> "tool-result");
        List<Integer> definitionCounts = new ArrayList<>();
        ChatModel model = new ChatModel() {
            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                definitionCounts.add(definitions.size());
                assertEquals(List.of("workspace_read_file"), definitions.stream().map(ToolDefinition::name).toList());
                return new ModelResponse("1. Plan\n2. Verify", List.of(), "stop");
            }
        };

        AgentProfileRegistry profiles = new AgentProfileRegistry(new InMemoryAgentProfileStore(), 8);
        profiles.update("default", null, AgentMode.PLANNING, null, null, null, null, null);

        AgentRunResult result = AgentTestSupport.loop(model, tools, null, profiles, 8)
                .runDetailed("plan this", null, List.of(), null, null, null);

        assertEquals("1. Plan\n2. Verify", result.answer());
        assertEquals(List.of(1), definitionCounts);
    }

    @Test
    void planningModeBlocksWriteToolEvenWhenModelRequestsItWithFullAccess() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        AtomicInteger writes = new AtomicInteger();
        tools.register(new ToolDefinition("workspace_write_file", "Write a file.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> {
                    writes.incrementAndGet();
                    return "written";
                });
        AtomicInteger calls = new AtomicInteger();
        ChatModel model = (messages, definitions) -> calls.getAndIncrement() == 0
                ? new ModelResponse(null, List.of(new ToolCall("write-1", "workspace_write_file",
                        JsonNodeFactory.instance.objectNode())), "tool_calls")
                : new ModelResponse("plan", List.of(), "stop");
        AgentLoop loop = AgentTestSupport.loop(model, tools, 2);
        try {
            var options = new AgentExecutionOptions(null, AgentMode.PLANNING, "", 2,
                    null, null, 4, 300, 4, Map.of(), ApprovalMode.FULL_ACCESS);
            AgentRunResult result = loop.runDetailed("plan without changes", null, List.of(), options);
            assertEquals(0, writes.get());
            assertTrue(result.conversationMessages().stream().anyMatch(message ->
                    message.role() == ChatMessage.Role.TOOL && message.content().contains("planning mode only")));
        } finally {
            loop.close();
        }
    }

    @Test
    void injectsRequestScopedProviderContextIntoTheSystemPrompt() throws Exception {
        ContextManager contexts = new ContextManager(new InMemoryConversationStore(), 10, 100, 40);
        contexts.registerProvider(new ContextProvider() {
            @Override
            public String id() {
                return "workspace";
            }

            @Override
            public List<ContextFragment> provide(io.github.git13166956007.aster.context.ContextRequest request) {
                return List.of(new ContextFragment("Current workspace", "release branch is ready", 1));
            }
        });
        List<ChatMessage> captured = new ArrayList<>();
        ChatModel model = (messages, definitions) -> {
            captured.addAll(messages);
            return new ModelResponse("done", List.of(), "stop");
        };

        AgentLoop loop = AgentTestSupport.loop(model, new ToolRegistry(), null, null, null, null, null,
                new ObjectMapper(), contexts, 2);
        AgentRunResult result = loop.runDetailed("check status", null, List.of());

        assertEquals("done", result.answer());
        assertTrue(captured.get(0).content().contains("release branch is ready"));
        assertTrue(captured.get(0).content().contains("workspace"));
    }

    @Test
    void subAgentCapabilityListFiltersDefinitionsAndExecution() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        AtomicInteger executions = new AtomicInteger();
        tools.register(new ToolDefinition("allowed_tool", "Allowed tool.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> {
            executions.incrementAndGet();
            return "allowed";
        });
        tools.register(new ToolDefinition("blocked_tool", "Blocked tool.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> "blocked");

        ChatModel model = new ChatModel() {
            private int calls;

            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                assertEquals(List.of("allowed_tool"), definitions.stream().map(ToolDefinition::name).toList());
                calls++;
                if (calls == 1) return new ModelResponse(null,
                        List.of(new ToolCall("call-1", "allowed_tool", JsonNodeFactory.instance.objectNode())),
                        "tool_calls");
                return new ModelResponse("finished", List.of(), "stop");
            }
        };
        SubAgentProfileRegistry profiles = new SubAgentProfileRegistry(new InMemorySubAgentProfileStore(), 8);
        SubAgentProfile profile = profiles.create("Worker", AgentMode.EXECUTION, null, "", 2,
                List.of("allowed_tool"), List.of(), true);

        AgentRunResult result = new SubAgentRunner(AgentTestSupport.loop(model, tools, 2), profiles)
                .run("do work", null, profile.id());

        assertEquals("finished", result.answer());
        assertEquals(1, executions.get());
        assertThrows(IllegalStateException.class, () -> tools.execute("blocked_tool", JsonNodeFactory.instance.objectNode(),
                java.util.Set.of("allowed_tool")));
    }

    @Test
    void concurrentApprovalsExecuteTheToolOnlyOnce() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        AtomicInteger executions = new AtomicInteger();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        tools.register(new ToolDefinition("once", "Approval tool",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> {
            executions.incrementAndGet();
            entered.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("timed out");
            return "done";
        });
        tools.setApprovalRequired("once", true);
        AtomicInteger calls = new AtomicInteger();
        ChatModel model = (messages, definitions) -> calls.getAndIncrement() == 0
                ? new ModelResponse(null, List.of(new ToolCall("stable-call", "once",
                        JsonNodeFactory.instance.objectNode())), "tool_calls")
                : new ModelResponse("finished", List.of(), "stop");
        RunManager runs = new RunManager(new InMemoryRunStore());
        AgentLoop loop = AgentTestSupport.loop(model, tools, null, null, null, runs,
                new InMemoryAgentContinuationStore(), new ObjectMapper(), 2);
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            String runId = loop.runDetailed("approve", null, List.of()).runId();
            var first = executor.submit(() -> loop.resumeApproval(runId, true));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            var second = executor.submit(() -> loop.resumeApproval(runId, true));
            release.countDown();
            assertEquals("finished", first.get(5, TimeUnit.SECONDS).answer());
            assertThrows(java.util.concurrent.ExecutionException.class, () -> second.get(5, TimeUnit.SECONDS));
            assertEquals(1, executions.get());
        } finally {
            release.countDown();
            executor.shutdownNow();
            loop.close();
        }
    }

    @Test
    void approvalPausesRunAndResumeContinuesModel() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        AtomicInteger executions = new AtomicInteger();
        tools.register(new ToolDefinition("approval_echo", "Approval tool.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> {
            executions.incrementAndGet();
            return "approved-result";
        });
        tools.setApprovalRequired("approval_echo", true);

        ChatModel model = new ChatModel() {
            private int calls;

            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                calls++;
                if (calls == 1) {
                    return new ModelResponse(null, List.of(new ToolCall("approval-1", "approval_echo",
                            JsonNodeFactory.instance.objectNode())), "tool_calls");
                }
                return new ModelResponse("finished after approval", List.of(), "stop");
            }
        };
        RunManager runs = new RunManager(new InMemoryRunStore());
        AgentLoop loop = AgentTestSupport.loop(model, tools, null, null, null, runs, 2);

        AgentRunResult pending = loop.runDetailed("approve this", null, List.of());
        assertNotNull(pending.pendingApproval());
        assertEquals(RunStatus.WAITING_APPROVAL, runs.find(pending.runId()).status());
        assertEquals(0, executions.get());
        assertEquals(1, pending.conversationMessages().size());
        assertEquals("approval_echo", pending.conversationMessages().get(0).toolCalls().get(0).name());

        AgentRunResult result = loop.resumeApproval(pending.runId(), true);
        assertEquals("finished after approval", result.answer());
        assertEquals(1, executions.get());
        assertEquals(RunStatus.COMPLETED, runs.find(pending.runId()).status());
        assertEquals(2, result.conversationMessages().size());
        assertEquals(ChatMessage.Role.TOOL, result.conversationMessages().get(0).role());
        assertEquals(ChatMessage.Role.ASSISTANT, result.conversationMessages().get(1).role());
    }

    @Test
    void approvalPreservesAndExecutesRemainingCallsFromSameModelTurn() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        AtomicInteger firstExecutions = new AtomicInteger();
        AtomicInteger secondExecutions = new AtomicInteger();
        tools.register(new ToolDefinition("needs_approval", "Needs approval.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> {
                    firstExecutions.incrementAndGet();
                    return "first-result";
                });
        tools.setApprovalRequired("needs_approval", true);
        tools.register(new ToolDefinition("runs_after_approval", "Runs after approval.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> {
                    secondExecutions.incrementAndGet();
                    return "second-result";
                });
        ChatModel model = new ChatModel() {
            private int calls;

            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                calls++;
                if (calls == 1) {
                    return new ModelResponse("plan then tools", List.of(
                            new ToolCall("approval-first", "needs_approval", JsonNodeFactory.instance.objectNode()),
                            new ToolCall("after-approval", "runs_after_approval", JsonNodeFactory.instance.objectNode())),
                            "tool_calls");
                }
                return new ModelResponse("all tools complete", List.of(), "stop");
            }
        };
        AgentLoop loop = AgentTestSupport.loop(model, tools, 20);
        try {
            AgentRunResult pending = loop.runDetailed("run both tools", null, List.of());
            assertNotNull(pending.pendingApproval());
            assertEquals(0, firstExecutions.get());
            assertEquals(0, secondExecutions.get());

            AgentRunResult result = loop.resumeApproval(pending.runId(), true);
            assertEquals("all tools complete", result.answer());
            assertEquals(1, firstExecutions.get());
            assertEquals(1, secondExecutions.get());
        } finally {
            loop.close();
        }
    }

    @Test
    void streamingApprovalResumesAndForwardsModelAndToolEvents() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        tools.register(new ToolDefinition("stream_approval_tool", "Approval stream tool.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> "approved-stream-result");
        tools.setApprovalRequired("stream_approval_tool", true);
        ChatModel model = new ChatModel() {
            private int calls;

            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                calls++;
                if (calls == 1) {
                    return new ModelResponse(null, List.of(new ToolCall("stream-approval-1",
                            "stream_approval_tool", JsonNodeFactory.instance.objectNode())), "tool_calls");
                }
                return new ModelResponse("not used", List.of(), "stop");
            }

            @Override
            public ModelResponse stream(List<ChatMessage> messages, List<ToolDefinition> definitions,
                                        String apiKey, ModelStreamListener listener) {
                listener.onReasoning("check result ");
                listener.onText("approved result received");
                return new ModelResponse("approved result received", List.of(), "stop");
            }
        };
        AgentLoop loop = AgentTestSupport.loop(model, tools, 2);
        try {
            AgentRunResult pending = loop.runDetailed("approve and stream", null, List.of());
            assertNotNull(pending.pendingApproval());
            List<String> events = new ArrayList<>();
            AgentRunResult result = loop.resumeApprovalStreaming(pending.runId(), true, null,
                    new AgentStreamListener() {
                        @Override public void onText(String delta) { events.add("text:" + delta); }
                        @Override public void onReasoning(String delta) { events.add("reasoning:" + delta); }
                        @Override public void onToolCall(ToolCall call) { events.add("tool:" + call.name()); }
                        @Override public void onToolResult(AgentTraceEvent event) {
                            events.add("result:" + event.result());
                        }
                    });
            assertEquals("approved result received", result.answer());
            assertTrue(events.contains("result:approved-stream-result"));
            assertTrue(events.contains("reasoning:check result "));
            assertTrue(events.contains("text:approved result received"));
        } finally {
            loop.close();
        }
    }

    @Test
    void passesReasoningEffortToStreamingModel() throws Exception {
        List<String> efforts = new ArrayList<>();
        ChatModel model = new ChatModel() {
            @Override public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                throw new AssertionError("expected streaming");
            }
            @Override public ModelResponse stream(List<ChatMessage> messages, List<ToolDefinition> definitions,
                                                  String apiKey, String modelId, String effort, ModelStreamListener listener) {
                efforts.add(effort);
                listener.onText("done");
                return new ModelResponse("done", List.of(), "stop");
            }
        };
        AgentLoop loop = AgentTestSupport.loop(model, new ToolRegistry(), 2);
        try {
            AgentRunResult result = loop.runStreaming("test", null, List.of(), null, null, null,
                    null, null, AgentRunContext.standalone(), ApprovalMode.REQUEST_APPROVAL, "medium",
                    new AgentStreamListener() {
                        @Override public void onText(String delta) { }
                        @Override public void onToolCall(ToolCall call) { }
                        @Override public void onToolResult(AgentTraceEvent result) { }
                    });
            assertEquals("done", result.answer());
            assertEquals(List.of("medium"), efforts);
        } finally {
            loop.close();
        }
    }

    @Test
    void reasoningEffortSurvivesApprovalAndRestart() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        tools.register(new ToolDefinition("reasoning_approval", "Approval tool.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> "approved");
        tools.setApprovalRequired("reasoning_approval", true);
        RunManager runs = new RunManager(new InMemoryRunStore());
        InMemoryAgentContinuationStore continuations = new InMemoryAgentContinuationStore();
        List<String> efforts = new ArrayList<>();
        ChatModel firstModel = new ChatModel() {
            @Override public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                throw new AssertionError("reasoning effort was not propagated");
            }
            @Override public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions,
                                                     String apiKey, String modelId, String effort) {
                efforts.add(effort);
                return new ModelResponse(null, List.of(new ToolCall("reasoning-call", "reasoning_approval",
                        JsonNodeFactory.instance.objectNode())), "tool_calls");
            }
        };
        AgentLoop first = AgentTestSupport.loop(firstModel, tools, null, null, null, runs,
                continuations, new ObjectMapper(), 2);
        AgentRunResult pending = first.runDetailed("test", null, List.of(), null, null, null,
                null, null, AgentRunContext.standalone(), ApprovalMode.REQUEST_APPROVAL, "high");
        assertNotNull(pending.pendingApproval());
        first.close();

        ChatModel secondModel = new ChatModel() {
            @Override public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                throw new AssertionError("reasoning effort was not restored");
            }
            @Override public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions,
                                                     String apiKey, String modelId, String effort) {
                efforts.add(effort);
                return new ModelResponse("done", List.of(), "stop");
            }
        };
        AgentLoop second = AgentTestSupport.loop(secondModel, tools, null, null, null, runs,
                continuations, new ObjectMapper(), 2);
        try {
            assertEquals("done", second.resumeApproval(pending.runId(), true).answer());
            assertEquals(List.of("high", "high"), efforts);
        } finally {
            second.close();
        }
    }

    @Test
    void restoresApprovalContinuationAfterAgentRestart() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        AtomicInteger executions = new AtomicInteger();
        tools.register(new ToolDefinition("restart_approval", "Approval tool.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> {
            executions.incrementAndGet();
            return "approved";
        });
        tools.setApprovalRequired("restart_approval", true);
        RunStore runStore = new InMemoryRunStore();
        RunManager runs = new RunManager(runStore);
        InMemoryAgentContinuationStore continuations = new InMemoryAgentContinuationStore();

        ChatModel firstModel = new ChatModel() {
            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                return new ModelResponse(null, List.of(new ToolCall("restart-call", "restart_approval",
                        JsonNodeFactory.instance.objectNode())), "tool_calls");
            }
        };
        AgentLoop firstLoop = AgentTestSupport.loop(firstModel, tools, null, null, null, runs,
                continuations, new ObjectMapper(), 2);
        AgentRunResult pending = firstLoop.runDetailed("restart", null, List.of());
        assertNotNull(continuations.load(pending.runId()));

        ChatModel restartedModel = new ChatModel() {
            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                return new ModelResponse("resumed", List.of(), "stop");
            }
        };
        AgentLoop restartedLoop = AgentTestSupport.loop(restartedModel, tools, null, null, null, runs,
                continuations, new ObjectMapper(), 2);

        AgentRunResult result = restartedLoop.resumeApproval(pending.runId(), true);

        assertEquals("resumed", result.answer());
        assertEquals(1, executions.get());
        assertEquals(RunStatus.COMPLETED, runs.find(pending.runId()).status());
        assertEquals(null, continuations.load(pending.runId()));
    }

    @Test
    void approvalResumeCanUseAOneRequestApiKeyWithoutPersistingIt() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        tools.register(new ToolDefinition("debug_key_tool", "Approval tool.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> "approved");
        tools.setApprovalRequired("debug_key_tool", true);
        InMemoryAgentContinuationStore continuations = new InMemoryAgentContinuationStore();
        AtomicInteger calls = new AtomicInteger();
        List<String> receivedKeys = new ArrayList<>();
        ChatModel model = new ChatModel() {
            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                return complete(messages, definitions, null, null);
            }

            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions,
                                          String apiKey, String modelId) {
                receivedKeys.add(apiKey);
                if (calls.getAndIncrement() == 0) {
                    return new ModelResponse(null, List.of(new ToolCall("debug-key-call", "debug_key_tool",
                            JsonNodeFactory.instance.objectNode())), "tool_calls");
                }
                return new ModelResponse("resumed", List.of(), "stop");
            }
        };
        AgentLoop loop = AgentTestSupport.loop(model, tools, null, null, null, null, continuations,
                new ObjectMapper(), 2);

        AgentRunResult pending = loop.runDetailed("debug key", null, List.of());
        assertFalse(continuations.load(pending.runId()).contains("temporary-debug-key"));

        AgentRunResult result = loop.resumeApproval(pending.runId(), true, "temporary-debug-key");

        assertEquals("resumed", result.answer());
        assertEquals(java.util.Arrays.asList(null, "temporary-debug-key"), receivedKeys);
        assertEquals(null, continuations.load(pending.runId()));
    }

    @Test
    void persistsRunAndToolEvents() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        tools.register(new ToolDefinition("demo_echo", "Echo a value.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> "echoed");
        ChatModel model = new ChatModel() {
            private int calls;

            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                calls++;
                if (calls == 1) return new ModelResponse(null,
                        List.of(new ToolCall("call-1", "demo_echo", JsonNodeFactory.instance.objectNode())),
                        "tool_calls");
                return new ModelResponse("finished", List.of(), "stop");
            }
        };
        RunManager runs = new RunManager(new InMemoryRunStore());
        AgentRunResult result = AgentTestSupport.loop(model, tools, null, null, null, runs, 2)
                .runDetailed("hello");

        assertNotNull(result.runId());
        assertEquals(RunStatus.COMPLETED, runs.find(result.runId()).status());
        assertTrue(runs.events(result.runId()).stream().anyMatch(event -> "tool_result".equals(event.type())));
    }

    @Test
    void persistsStreamedDeltasAfterApprovalResumes() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        tools.register(new ToolDefinition("approval_stream", "Approval tool.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> "ok");
        tools.setApprovalRequired("approval_stream", true);
        ChatModel model = new ChatModel() {
            int calls;
            @Override public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                throw new UnsupportedOperationException();
            }
            @Override public ModelResponse stream(List<ChatMessage> messages, List<ToolDefinition> definitions,
                                                  String apiKey, ModelStreamListener listener) {
                if (calls++ == 0) return new ModelResponse(null, List.of(new ToolCall("call", "approval_stream",
                        JsonNodeFactory.instance.objectNode())), "tool_calls");
                listener.onText("after ");
                listener.onText("approval");
                return new ModelResponse("after approval", List.of(), "stop");
            }
        };
        RunManager runs = new RunManager(new InMemoryRunStore());
        AgentLoop loop = AgentTestSupport.loop(model, tools, null, null, null, runs,
                new InMemoryAgentContinuationStore(), new ObjectMapper(), 2);
        AgentStreamListener listener = new AgentStreamListener() {
            @Override public void onText(String delta) { }
            @Override public void onToolCall(ToolCall call) { }
            @Override public void onToolResult(AgentTraceEvent event) { }
        };
        List<String> observedDeltas = new ArrayList<String>();
        try {
            AgentRunResult pending = loop.runStreaming("test", null, listener);
            assertNotNull(pending.pendingApproval());
            assertTrue(runs.events(pending.runId()).stream().anyMatch(event -> "tool_approval_required".equals(event.type())));
            runs.subscribe(pending.runId(), event -> {
                if ("model_delta".equals(event.type())) observedDeltas.add(event.payload());
            });
            AgentRunResult resumed = loop.resumeApprovalStreaming(pending.runId(), true, null, listener);
            assertEquals("after approval", resumed.answer());
            assertEquals("after approval", String.join("", observedDeltas));
            assertTrue(runs.events(pending.runId()).stream().anyMatch(event -> "after approval".equals(event.payload())));
        } finally { loop.close(); }
    }

    @Test
    void recordsFullResponseWhenProviderDoesNotEmitStreamDeltas() throws Exception {
        ChatModel model = (messages, definitions) -> new ModelResponse("完整回答", List.of(), "stop");
        RunManager manager = new RunManager(new InMemoryRunStore());
        AgentLoop loop = AgentTestSupport.loop(model, new ToolRegistry(), null, null, null, manager, 2);
        List<String> text = new ArrayList<>();
        AgentStreamListener listener = new AgentStreamListener() {
            @Override public void onText(String delta) { text.add(delta); }
            @Override public void onToolCall(ToolCall call) { }
            @Override public void onToolResult(AgentTraceEvent result) { }
        };
        try {
            AgentRunResult result = loop.runStreaming("test", null, listener);
            assertEquals("完整回答", String.join("", text));
            assertTrue(manager.events(result.runId()).stream()
                    .anyMatch(event -> "model_delta".equals(event.type()) && "完整回答".equals(event.payload())));
        } finally { loop.close(); }
    }

    @Test
    void persistsAnIdleStreamingDeltaWithoutWaitingForAnotherToken() throws Exception {
        CountDownLatch emitted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ChatModel model = new ChatModel() {
            @Override public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                throw new UnsupportedOperationException();
            }
            @Override public ModelResponse stream(List<ChatMessage> messages, List<ToolDefinition> definitions,
                                                   String apiKey, ModelStreamListener listener) throws Exception {
                listener.onText("已生成");
                emitted.countDown();
                if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("test timed out");
                return new ModelResponse("已生成", List.of(), "stop");
            }
        };
        InMemoryRunStore store = new InMemoryRunStore();
        RunManager manager = new RunManager(store);
        RunManager durableReader = new RunManager(store);
        AgentLoop loop = AgentTestSupport.loop(model, new ToolRegistry(), null, null, null, manager, 2);
        AgentStreamListener listener = new AgentStreamListener() {
            @Override public void onText(String delta) { }
            @Override public void onToolCall(ToolCall call) { }
            @Override public void onToolResult(AgentTraceEvent result) { }
        };
        var executor = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            var result = executor.submit(() -> loop.runStreaming("test", null, listener));
            assertTrue(emitted.await(2, TimeUnit.SECONDS));
            String runId = manager.list().get(0).id();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
            boolean persisted = false;
            while (System.nanoTime() < deadline) {
                persisted = durableReader.events(runId).stream().anyMatch(event -> "已生成".equals(event.payload()));
                if (persisted) break;
                Thread.sleep(50);
            }
            assertTrue(persisted, "the idle delta should be flushed independently of later tokens");
            release.countDown();
            assertEquals("已生成", result.get(3, TimeUnit.SECONDS).answer());
        } finally {
            release.countDown();
            executor.shutdownNow();
            loop.close();
        }
    }

    @Test
    void enforcesToolCallBudget() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        tools.register(new ToolDefinition("budget_tool", "Budget tool.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> "ok");
        ChatModel model = new ChatModel() {
            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                return new ModelResponse(null, List.of(new ToolCall("budget-1", "budget_tool",
                        JsonNodeFactory.instance.objectNode())), "tool_calls");
            }
        };
        AgentExecutionOptions options = new AgentExecutionOptions(null, AgentMode.EXECUTION, "", 2,
                null, null, 0, 300, 4);
        assertThrows(AgentBudgetExceededException.class,
                () -> AgentTestSupport.loop(model, tools, 2).runDetailed("loop", null, List.of(), options));
    }

    @Test
    void interruptsAStuckModelWhenRunBudgetExpires() throws Exception {
        AtomicBoolean interrupted = new AtomicBoolean();
        CountDownLatch interruptObserved = new CountDownLatch(1);
        ChatModel model = new ChatModel() {
            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) throws Exception {
                try {
                    Thread.sleep(10_000);
                } catch (InterruptedException exception) {
                    interrupted.set(true);
                    interruptObserved.countDown();
                    throw exception;
                }
                return new ModelResponse("late", List.of(), "stop");
            }
        };
        AgentExecutionOptions options = new AgentExecutionOptions(null, AgentMode.CHAT, "", 1,
                null, null, 4, 1, 4);
        AgentLoop loop = AgentTestSupport.loop(model, new ToolRegistry(), 1);
        try {
            assertThrows(AgentBudgetExceededException.class,
                    () -> loop.runDetailed("timeout", null, List.of(), options));
            assertEquals(true, interruptObserved.await(2, TimeUnit.SECONDS));
            assertEquals(true, interrupted.get());
        } finally {
            loop.close();
        }
    }

    @Test
    void enforcesProfileToolPermissionDuringExecution() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        tools.register(new ToolDefinition("restricted_tool", "Restricted tool.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> "must not run");
        ChatModel model = (messages, definitions) -> new ModelResponse(null,
                List.of(new ToolCall("permission-1", "restricted_tool", JsonNodeFactory.instance.objectNode())),
                "tool_calls");
        AgentExecutionOptions options = new AgentExecutionOptions(null, AgentMode.EXECUTION, "", 2,
                Set.of("restricted_tool"), null, 4, 300, 4, Map.of("tool.restricted_tool", "deny"));
        assertThrows(IllegalStateException.class,
                () -> AgentTestSupport.loop(model, tools, 2).runDetailed("blocked", null, List.of(), options));
    }

    @Test
    void enforcesSubAgentDepth() throws Exception {
        ToolRegistry tools = new ToolRegistry();
        ChatModel model = new ChatModel() {
            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                return new ModelResponse("done", List.of(), "stop");
            }
        };
        RunManager runs = new RunManager(new InMemoryRunStore());
        String parent = runs.start(new io.github.git13166956007.aster.run.RunSpec(null,
                io.github.git13166956007.aster.run.RunKind.SUB_AGENT, null, null, null, "parent", null));
        AgentExecutionOptions options = new AgentExecutionOptions(null, AgentMode.EXECUTION, "", 2,
                null, null, 4, 300, 1);
        assertThrows(AgentBudgetExceededException.class, () -> AgentTestSupport.loop(model, tools, null, null, null, runs, 2)
                .runDetailed("nested", null, List.of(), options,
                        AgentRunContext.child(parent, io.github.git13166956007.aster.run.RunKind.SUB_AGENT,
                                null, null, null, "child")));
    }
}
