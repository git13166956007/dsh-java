package io.github.git13166956007.aster.plan;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import io.github.git13166956007.aster.security.TenantContext;

public final class InMemoryPlanStore implements PlanStore {
    private final Map<String, PlanData> plans = new LinkedHashMap<String, PlanData>();
    private final Map<String, PlanStepData> steps = new LinkedHashMap<String, PlanStepData>();

    @Override
    public synchronized List<PlanData> listPlans() {
        String tenant = TenantContext.get();
        return plans.values().stream().filter(plan -> tenant.equals(plan.tenantId()))
                .collect(java.util.stream.Collectors.toList());
    }

    @Override
    public synchronized List<PlanStepData> listSteps(String planId) {
        String tenant = TenantContext.get();
        PlanData plan = plans.get(planId);
        if (plan == null || !tenant.equals(plan.tenantId())) return List.of();
        return steps.values().stream().filter(step -> step.planId().equals(planId))
                .sorted(java.util.Comparator.comparingInt(PlanStepData::stepNo)).toList();
    }

    @Override
    public synchronized void savePlan(PlanData plan) {
        PlanData stored = plan.tenantId() == null
                ? new PlanData(plan.id(), TenantContext.get(), plan.title(), plan.goal(), plan.agentId(), plan.modelId(),
                        plan.approvalRequired(), plan.maxConcurrency(), plan.status(), plan.createdAt(), plan.updatedAt())
                : plan;
        plans.put(stored.id(), stored);
    }

    @Override
    public synchronized void saveStep(PlanStepData step) {
        steps.put(step.id(), step);
    }

    @Override
    public synchronized void updateDraft(PlanData plan, List<PlanStepData> editedSteps) {
        PlanData current = plans.get(plan.id());
        if (current == null || !TenantContext.get().equals(current.tenantId()) || current.status() != PlanStatus.DRAFT)
            throw new IllegalStateException("plan is no longer a draft");
        plans.put(plan.id(), plan);
        for (PlanStepData step : editedSteps) steps.put(step.id(), step);
    }

    @Override
    public synchronized void deletePlan(String id) {
        String tenant = TenantContext.get();
        PlanData plan = plans.get(id);
        if (plan == null || !tenant.equals(plan.tenantId())) return;
        plans.remove(id);
        steps.values().removeIf(step -> step.planId().equals(id));
    }
}
