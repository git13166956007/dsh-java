package io.github.git13166956007.aster.plan;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MariaDbPlanEditIntegrationTest {
    @Test
    void draftEditPersistsAndRollsBackOnStepFailure() {
        assumeTrue("true".equals(System.getenv("ASTER_TEST_ALLOW_GLOBAL_RECOVERY")), "requires isolated database");
        MariaDbPlanStore store = new MariaDbPlanStore(System.getenv("ASTER_DB_URL"),
                System.getenv("ASTER_DB_USER"), System.getenv("ASTER_DB_PASSWORD"));
        PlanRegistry registry = new PlanRegistry(store);
        Plan plan = registry.create("Before", "Original goal", null, null, true,
                List.of(new PlanRegistry.PlanStepInput("One", "Do one", 1),
                        new PlanRegistry.PlanStepInput("Two", "Do two", 1)));
        try {
            var first = new PlanRegistry.DraftStepEdit(plan.steps().get(0).id(), "New one", "New work");
            var second = new PlanRegistry.DraftStepEdit(plan.steps().get(1).id(), "Two", "Do two");
            registry.editDraft(plan.id(), "After", "Changed goal", List.of(first, second));
            Plan reloaded = new PlanRegistry(store).find(plan.id());
            assertEquals("After", reloaded.title());
            assertEquals("New work", reloaded.steps().get(0).instruction());
            var invalid = new PlanRegistry.DraftStepEdit(plan.steps().get(1).id(), "x".repeat(300), "Do two");
            assertThrows(IllegalStateException.class,
                    () -> registry.editDraft(plan.id(), "Should roll back", "Goal", List.of(first, invalid)));
            Plan afterFailure = new PlanRegistry(store).find(plan.id());
            assertEquals("After", afterFailure.title());
            assertEquals("Two", afterFailure.steps().get(1).title());
        } finally {
            registry.delete(plan.id());
        }
    }
}
