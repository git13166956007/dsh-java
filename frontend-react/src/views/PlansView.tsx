import { useEffect, useState } from "react";
import { PageEmpty } from "@/components/PageEmpty";
import { PageHeader } from "@/components/PageHeader";
import { StatusBadge } from "@/components/StatusBadge";
import {
  Plan,
  PlanAction,
  PlanContent,
  PlanDescription,
  PlanHeader,
  PlanTitle,
  PlanTrigger,
} from "@/components/ai-elements/plan";
import { api, type PlanSummary } from "@/utils/api";

export default function PlansView() {
  const [items, setItems] = useState<PlanSummary[]>([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    api.plans().then(setItems).catch(() => {}).finally(() => setLoading(false));
  }, []);

  return (
    <div className="p-6">
      <PageHeader title="Plans" />
      {loading ? (
        <div className="py-12 text-center text-sm text-muted-foreground">Loading...</div>
      ) : items.length === 0 ? (
        <PageEmpty title="No plans" description="Plans appear after the agent creates one" />
      ) : (
        <div className="grid gap-3 xl:grid-cols-2">
          {items.map((item) => (
            <Plan key={item.id}>
              <PlanHeader>
                <div className="min-w-0 space-y-1">
                  <PlanTitle>{item.title || item.goal || item.id}</PlanTitle>
                  <PlanDescription>{item.goal || "No goal"}</PlanDescription>
                </div>
                <PlanAction className="flex items-center gap-1">
                  <StatusBadge status={item.status || "DRAFT"} />
                  <PlanTrigger />
                </PlanAction>
              </PlanHeader>
              <PlanContent>
                <div className="space-y-2 border-t pt-3">
                  {(item.steps || []).map((step, index) => (
                    <div key={`${item.id}-${index}`} className="flex gap-3 text-sm">
                      <span className="grid size-5 shrink-0 place-items-center rounded-full bg-muted text-[11px] text-muted-foreground">
                        {index + 1}
                      </span>
                      <span>{step.title || step.detail || `步骤 ${index + 1}`}</span>
                    </div>
                  ))}
                  {!item.steps?.length ? (
                    <p className="text-sm text-muted-foreground">这个计划还没有步骤。</p>
                  ) : null}
                </div>
              </PlanContent>
            </Plan>
          ))}
        </div>
      )}
    </div>
  );
}
