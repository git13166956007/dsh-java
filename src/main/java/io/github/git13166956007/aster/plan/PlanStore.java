package io.github.git13166956007.aster.plan;

import java.util.List;

public interface PlanStore {
    List<PlanData> listPlans() throws Exception;

    List<PlanStepData> listSteps(String planId) throws Exception;

    void savePlan(PlanData plan) throws Exception;

    void saveStep(PlanStepData step) throws Exception;

    /** Atomically updates a draft plan and its existing steps. */
    default void updateDraft(PlanData plan, List<PlanStepData> steps) throws Exception {
        throw new UnsupportedOperationException("draft editing is not supported by this store");
    }

    void deletePlan(String id) throws Exception;
}
