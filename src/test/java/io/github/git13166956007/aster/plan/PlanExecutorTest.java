package io.github.git13166956007.aster.plan;

import io.github.git13166956007.aster.test.AgentTestSupport;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.git13166956007.aster.agent.AgentLoop;
import io.github.git13166956007.aster.agent.InMemoryAgentContinuationStore;
import io.github.git13166956007.aster.agent.ChatMessage;
import io.github.git13166956007.aster.agent.ChatModel;
import io.github.git13166956007.aster.agent.InMemorySubAgentProfileStore;
import io.github.git13166956007.aster.agent.ModelResponse;
import io.github.git13166956007.aster.agent.SubAgentProfileRegistry;
import io.github.git13166956007.aster.tool.ToolDefinition;
import io.github.git13166956007.aster.tool.ToolRegistry;
import io.github.git13166956007.aster.run.InMemoryRunStore;
import io.github.git13166956007.aster.run.Run;
import io.github.git13166956007.aster.run.RunKind;
import io.github.git13166956007.aster.run.RunManager;
import io.github.git13166956007.aster.run.RunSpec;
import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.ObjectMapper;

class PlanExecutorTest {
    @Test
    void runsIndependentStepsInParallelUpToPlanLimit() throws Exception {
        AtomicInteger active = new AtomicInteger();
        AtomicInteger peak = new AtomicInteger();
        ChatModel model = new ChatModel() {
            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) throws Exception {
                int current = active.incrementAndGet();
                peak.accumulateAndGet(current, Math::max);
                Thread.sleep(100);
                active.decrementAndGet();
                return new ModelResponse("ok", List.of(), "stop");
            }
        };
        PlanRegistry registry = new PlanRegistry(new InMemoryPlanStore());
        Plan plan = registry.create("Parallel", "Run two", null, null, false, 2,
                List.of(new PlanRegistry.PlanStepInput("A", "A", 1),
                        new PlanRegistry.PlanStepInput("B", "B", 1)));
        try (PlanExecutor executor = new PlanExecutor(registry, AgentTestSupport.loop(model, new ToolRegistry(), 1),
                new io.github.git13166956007.aster.agent.SubAgentRunner(
                        AgentTestSupport.loop(model, new ToolRegistry(), 1),
                        new SubAgentProfileRegistry(new InMemorySubAgentProfileStore(), 1)))) {
            executor.execute(plan.id(), null);
            long deadline = System.currentTimeMillis() + 3000;
            Plan current;
            do {
                Thread.sleep(30);
                current = registry.find(plan.id());
            } while (!current.status().terminal() && System.currentTimeMillis() < deadline);

            assertEquals(PlanStatus.COMPLETED, current.status());
            assertTrue(peak.get() >= 2);
        }
    }

    @Test
    void recordsPlanStepAndAgentParentRuns() throws Exception {
        ChatModel model = new ChatModel() {
            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                return new ModelResponse("ok", List.of(), "stop");
            }
        };
        PlanRegistry registry = new PlanRegistry(new InMemoryPlanStore());
        Plan plan = registry.create("Trace", "Run one", null, null, false, 1,
                List.of(new PlanRegistry.PlanStepInput("A", "A", 1)));
        RunManager runs = new RunManager(new InMemoryRunStore());
        AgentLoop tracedAgent = AgentTestSupport.loop(model, new ToolRegistry(), null, null, null, runs, 1);
        try (PlanExecutor executor = new PlanExecutor(registry, tracedAgent,
                new io.github.git13166956007.aster.agent.SubAgentRunner(
                        AgentTestSupport.loop(model, new ToolRegistry(), 1),
                        new SubAgentProfileRegistry(new InMemorySubAgentProfileStore(), 1)), runs)) {
            executor.execute(plan.id(), null);
            long deadline = System.currentTimeMillis() + 3000;
            while (!registry.find(plan.id()).status().terminal() && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
        }

        List<Run> saved = runs.list();
        assertEquals(3, saved.size());
        Run planRun = saved.stream().filter(run -> run.kind() == RunKind.PLAN).findFirst().orElseThrow();
        Run stepRun = saved.stream().filter(run -> run.kind() == RunKind.PLAN_STEP).findFirst().orElseThrow();
        Run agentRun = saved.stream().filter(run -> run.kind() == RunKind.AGENT).findFirst().orElseThrow();
        assertEquals(planRun.id(), stepRun.parentRunId());
        assertEquals(stepRun.id(), agentRun.parentRunId());
    }

    @Test
    void planStepBookkeepingDoesNotConsumeSubAgentConcurrency() throws Exception {
        ChatModel model = (messages, definitions) -> new ModelResponse("ok", List.of(), "stop");
        PlanRegistry registry = new PlanRegistry(new InMemoryPlanStore());
        SubAgentProfileRegistry profiles = new SubAgentProfileRegistry(new InMemorySubAgentProfileStore(), 1);
        io.github.git13166956007.aster.agent.SubAgentProfile worker = profiles.create(
                "Single worker", io.github.git13166956007.aster.agent.AgentMode.EXECUTION, null, "", 2,
                List.of(), List.of(), true, 8, 300, 1, 50, 1.0, 1, List.of());
        Plan plan = registry.create("Sub-agent concurrency", "Run one worker", null, null, false, 1,
                List.of(new PlanRegistry.PlanStepInput("Worker step", "Do the work", 1, worker.id())));
        RunManager runs = new RunManager(new InMemoryRunStore());
        AgentLoop agent = AgentTestSupport.loop(model, new ToolRegistry(), null, null, null, runs, 1);
        try (PlanExecutor executor = new PlanExecutor(registry, agent,
                new io.github.git13166956007.aster.agent.SubAgentRunner(agent, profiles), runs)) {
            executor.execute(plan.id(), null);
            long deadline = System.currentTimeMillis() + 3000;
            while (!registry.find(plan.id()).status().terminal() && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
        } finally {
            agent.close();
        }

        assertEquals(PlanStatus.COMPLETED, registry.find(plan.id()).status());
    }

    @Test
    void passesCompletedDependencyResultsToTheNextStep() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<String> dependentPrompt = new AtomicReference<>();
        ChatModel model = (messages, definitions) -> {
            if (calls.incrementAndGet() == 1) return new ModelResponse("first step result", List.of(), "stop");
            dependentPrompt.set(messages.get(messages.size() - 1).content());
            return new ModelResponse("second step result", List.of(), "stop");
        };
        PlanRegistry registry = new PlanRegistry(new InMemoryPlanStore());
        Plan plan = registry.create("Dependency", "Pass results", null, null, false, 2,
                List.of(new PlanRegistry.PlanStepInput("First", "Produce evidence", 1),
                        new PlanRegistry.PlanStepInput("Second", "Use the evidence", 1, null, List.of(1))));
        try (PlanExecutor executor = new PlanExecutor(registry, AgentTestSupport.loop(model, new ToolRegistry(), 1),
                new io.github.git13166956007.aster.agent.SubAgentRunner(
                        AgentTestSupport.loop(model, new ToolRegistry(), 1),
                        new SubAgentProfileRegistry(new InMemorySubAgentProfileStore(), 1)))) {
            executor.execute(plan.id(), null);
            long deadline = System.currentTimeMillis() + 3000;
            while (!registry.find(plan.id()).status().terminal() && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
        }

        assertEquals(PlanStatus.COMPLETED, registry.find(plan.id()).status());
        assertTrue(dependentPrompt.get().contains("first step result"));
    }

    @Test
    void pausesPlanForToolApprovalAndResumesTheStep() throws Exception {
        AtomicInteger executions = new AtomicInteger();
        ToolRegistry tools = new ToolRegistry();
        tools.register(new ToolDefinition("plan_approval_tool", "Approval tool.",
                JsonNodeFactory.instance.objectNode().put("type", "object")), arguments -> {
            executions.incrementAndGet();
            return "tool ok";
        });
        tools.setApprovalRequired("plan_approval_tool", true);
        ChatModel model = new ChatModel() {
            private int calls;

            @Override
            public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> definitions) {
                calls++;
                if (calls == 1) return new ModelResponse(null,
                        List.of(new io.github.git13166956007.aster.agent.ToolCall("plan-call", "plan_approval_tool",
                                JsonNodeFactory.instance.objectNode())), "tool_calls");
                return new ModelResponse("step completed", List.of(), "stop");
            }
        };
        PlanRegistry registry = new PlanRegistry(new InMemoryPlanStore());
        Plan plan = registry.create("Approval plan", "Run one approved step", null, null, false, 1,
                List.of(new PlanRegistry.PlanStepInput("Approved step", "Use the approval tool", 1)));
        RunManager runs = new RunManager(new InMemoryRunStore());
        InMemoryAgentContinuationStore continuations = new InMemoryAgentContinuationStore();
        AgentLoop agent = AgentTestSupport.loop(model, tools, null, null, null, runs, continuations, new ObjectMapper(), 2);
        Run waiting;
        try (PlanExecutor executor = new PlanExecutor(registry, agent,
                new io.github.git13166956007.aster.agent.SubAgentRunner(agent,
                        new SubAgentProfileRegistry(new InMemorySubAgentProfileStore(), 2)), runs)) {
            executor.execute(plan.id(), null);
            long deadline = System.currentTimeMillis() + 3000;
            do {
                Thread.sleep(20);
                waiting = runs.list().stream().filter(run -> run.kind() == RunKind.AGENT).findFirst().orElse(null);
            } while ((waiting == null || waiting.status() != io.github.git13166956007.aster.run.RunStatus.WAITING_APPROVAL)
                    && System.currentTimeMillis() < deadline);

            assertEquals(PlanStatus.WAITING_APPROVAL, registry.find(plan.id()).status());
            assertEquals(0, executions.get());
        }

        AgentLoop restartedAgent = AgentTestSupport.loop(model, tools, null, null, null, runs,
                continuations, new ObjectMapper(), 2);
        try (PlanExecutor restartedExecutor = new PlanExecutor(registry, restartedAgent,
                new io.github.git13166956007.aster.agent.SubAgentRunner(restartedAgent,
                        new SubAgentProfileRegistry(new InMemorySubAgentProfileStore(), 2)), runs)) {
            restartedExecutor.resumeApproval(waiting.id(), true);
            long deadline = System.currentTimeMillis() + 3000;
            do {
                Thread.sleep(20);
            } while (!registry.find(plan.id()).status().terminal() && System.currentTimeMillis() < deadline);
        }
        assertEquals(PlanStatus.COMPLETED, registry.find(plan.id()).status());
        assertEquals(1, executions.get());
    }

    @Test
    void recoversRunningPlanAndPreservesCompletedDependencySteps() throws Exception {
        ChatModel model = (messages, definitions) -> new ModelResponse("recovered step", List.of(), "stop");
        PlanRegistry registry = new PlanRegistry(new InMemoryPlanStore());
        Plan plan = registry.create("Recover plan", "Continue after restart", null, null, false, 1,
                List.of(new PlanRegistry.PlanStepInput("First", "first", 1),
                        new PlanRegistry.PlanStepInput("Second", "second", 1, null, List.of(1))));
        registry.start(plan.id());
        registry.startStep(plan.id(), plan.steps().get(0).id());
        registry.completeStep(plan.id(), plan.steps().get(0).id(), "first was already completed");
        registry.startStep(plan.id(), plan.steps().get(1).id());

        RunManager runs = new RunManager(new InMemoryRunStore());
        String planRunId = runs.start(new RunSpec(null, RunKind.PLAN, null, plan.id(), null, null, null));
        String staleStepRunId = runs.start(new RunSpec(planRunId, RunKind.PLAN_STEP, null, plan.id(),
                plan.steps().get(1).id(), null, null));
        String staleAgentRunId = runs.start(new RunSpec(staleStepRunId, RunKind.AGENT, null, plan.id(),
                plan.steps().get(1).id(), null, null));

        AgentLoop agent = AgentTestSupport.loop(model, new ToolRegistry(), null, null, null, runs, 1);
        SubAgentProfileRegistry profiles = new SubAgentProfileRegistry(new InMemorySubAgentProfileStore(), 1);
        List<String> observedPlanEvents = new ArrayList<String>();
        runs.subscribe(planRunId, event -> observedPlanEvents.add(event.type()));
        try (PlanExecutor executor = new PlanExecutor(registry, agent,
                new io.github.git13166956007.aster.agent.SubAgentRunner(agent, profiles), runs)) {
            executor.recover();
            long deadline = System.currentTimeMillis() + 3000;
            while (!registry.find(plan.id()).status().terminal() && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
        } finally {
            agent.close();
        }

        assertEquals(PlanStatus.COMPLETED, registry.find(plan.id()).status());
        assertEquals("first was already completed", registry.find(plan.id()).steps().get(0).result());
        assertEquals("recovered step", registry.find(plan.id()).steps().get(1).result());
        assertEquals(io.github.git13166956007.aster.run.RunStatus.CANCELLED, runs.find(staleStepRunId).status());
        assertEquals(io.github.git13166956007.aster.run.RunStatus.CANCELLED, runs.find(staleAgentRunId).status());
        assertEquals(io.github.git13166956007.aster.run.RunStatus.COMPLETED, runs.find(planRunId).status());
        assertTrue(observedPlanEvents.contains("plan_recovered"));
        assertTrue(runs.events(planRunId).stream().anyMatch(event -> "plan_recovered".equals(event.type())));
    }
}
