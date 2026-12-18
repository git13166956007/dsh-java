package io.github.git13166956007.aster.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;
import io.github.git13166956007.aster.security.SecurityContext;
import io.github.git13166956007.aster.security.TenantContext;

class PlanRegistryTest {
    @Test
    void editsDraftAtomicallyAndKeepsStepIdentityAndDependencies() {
        InMemoryPlanStore store = new InMemoryPlanStore();
        PlanRegistry registry = new PlanRegistry(store);
        Plan plan = registry.create("Old", "Goal", null, null, true, 2,
                List.of(new PlanRegistry.PlanStepInput("First", "First instruction", 1, null, List.of()),
                        new PlanRegistry.PlanStepInput("Second", "Second instruction", 1, null, List.of(1))));
        var changes = List.of(new PlanRegistry.DraftStepEdit(plan.steps().get(0).id(), "New first", "New instruction"),
                new PlanRegistry.DraftStepEdit(plan.steps().get(1).id(), "Second", "Second instruction"));
        Plan edited = registry.editDraft(plan.id(), "New title", "New goal", changes);
        Plan reloaded = new PlanRegistry(store).find(plan.id());
        assertEquals("New title", reloaded.title());
        assertEquals("New instruction", reloaded.steps().get(0).instruction());
        assertEquals(plan.steps().get(1).id(), edited.steps().get(1).id());
        assertEquals(List.of(1), edited.steps().get(1).dependsOn());
        assertThrows(IllegalArgumentException.class, () -> registry.editDraft(plan.id(), "Bad", "Goal", List.of(changes.get(0))));
        assertEquals("New title", registry.find(plan.id()).title());
        registry.approve(plan.id());
        assertThrows(IllegalStateException.class, () -> registry.editDraft(plan.id(), "Bad", "Goal", changes));
    }
    @Test
    void approvalAndStepTransitionsArePersisted() {
        InMemoryPlanStore store = new InMemoryPlanStore();
        PlanRegistry registry = new PlanRegistry(store);
        Plan plan = registry.create("Release", "Ship the release", "default", "default", true,
                List.of(new PlanRegistry.PlanStepInput("Build", "Run the build", 2),
                        new PlanRegistry.PlanStepInput("Verify", "Check the result", 1)));

        assertEquals(PlanStatus.DRAFT, plan.status());
        registry.approve(plan.id());
        registry.start(plan.id());
        registry.startStep(plan.id(), plan.steps().get(0).id());
        registry.completeStep(plan.id(), plan.steps().get(0).id(), "build ok");

        Plan current = registry.find(plan.id());
        assertEquals(PlanStatus.RUNNING, current.status());
        assertEquals(PlanStepStatus.COMPLETED, current.steps().get(0).status());
        assertEquals("build ok", current.steps().get(0).result());
        assertEquals(1, current.steps().get(0).attempts());
    }

    @Test
    void executionRequiresApproval() {
        PlanRegistry registry = new PlanRegistry(new InMemoryPlanStore());
        Plan plan = registry.create("Draft", "Needs review", null, null, true,
                List.of(new PlanRegistry.PlanStepInput("Step", "Do it", null)));

        assertThrows(IllegalStateException.class, () -> registry.start(plan.id()));
        assertEquals(PlanStatus.DRAFT, registry.find(plan.id()).status());
    }

    @Test
    void nonApprovalPlanStartsReadyForExecution() {
        PlanRegistry registry = new PlanRegistry(new InMemoryPlanStore());
        Plan plan = registry.create("Auto", "Run it", null, null, false,
                List.of(new PlanRegistry.PlanStepInput("Step", "Do it", null)));

        assertEquals(PlanStatus.APPROVED, plan.status());
    }

    @Test
    void validatesDependenciesAndStoresConcurrencyPolicy() {
        PlanRegistry registry = new PlanRegistry(new InMemoryPlanStore());
        Plan plan = registry.create("Parallel", "Run dependent work", null, null, false, 2,
                List.of(new PlanRegistry.PlanStepInput("First", "Do first", 1, null, List.of()),
                        new PlanRegistry.PlanStepInput("Second", "Do second", 1, null, List.of(1))));

        assertEquals(2, plan.maxConcurrency());
        assertEquals(List.of(1), plan.steps().get(1).dependsOn());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> registry.create(
                "Invalid", "Bad dependency", null, null, false, 1,
                List.of(new PlanRegistry.PlanStepInput("First", "Do first", 1, null, List.of(1)))));
    }

    @Test
    void cachesAreReloadedWhenTenantChanges() {
        TenantAwarePlanStore store = new TenantAwarePlanStore();
        PlanRegistry registry;
        String planId;
        try {
            SecurityContext.set(new io.github.git13166956007.aster.security.Principal("user-a", "tenant-a", java.util.Set.of()));
            registry = new PlanRegistry(store);
            Plan plan = registry.create("Tenant A", "Keep A separate", null, null, false,
                    List.of(new PlanRegistry.PlanStepInput("Step", "Do it", null)));
            planId = plan.id();
            assertEquals(1, registry.list().size());
        } finally {
            SecurityContext.clear();
        }

        try {
            SecurityContext.set(new io.github.git13166956007.aster.security.Principal("user-b", "tenant-b", java.util.Set.of()));
            assertEquals(0, registry.list().size());
            assertEquals(null, registry.find(planId));
            assertEquals(false, registry.delete(planId));
        } finally {
            SecurityContext.clear();
        }

        try {
            TenantContext.set("tenant-a");
            assertEquals(planId, registry.find(planId).id());
        } finally {
            TenantContext.set("default");
        }
    }

    private static final class TenantAwarePlanStore implements PlanStore {
        private final java.util.Map<String, List<PlanData>> plans = new java.util.LinkedHashMap<>();
        private final java.util.Map<String, List<PlanStepData>> steps = new java.util.LinkedHashMap<>();

        @Override
        public List<PlanData> listPlans() {
            return plans.getOrDefault(TenantContext.get(), List.of());
        }

        @Override
        public List<PlanStepData> listSteps(String planId) {
            return steps.getOrDefault(TenantContext.get(), List.of()).stream()
                    .filter(step -> step.planId().equals(planId)).toList();
        }

        @Override
        public void savePlan(PlanData plan) {
            List<PlanData> values = plans.computeIfAbsent(TenantContext.get(), ignored -> new java.util.ArrayList<>());
            values.removeIf(current -> current.id().equals(plan.id()));
            values.add(plan);
        }

        @Override
        public void saveStep(PlanStepData step) {
            List<PlanStepData> values = steps.computeIfAbsent(TenantContext.get(), ignored -> new java.util.ArrayList<>());
            values.removeIf(current -> current.id().equals(step.id()));
            values.add(step);
        }

        @Override
        public void deletePlan(String id) {
            List<PlanData> values = plans.get(TenantContext.get());
            if (values != null) values.removeIf(plan -> plan.id().equals(id));
        }
    }
}
