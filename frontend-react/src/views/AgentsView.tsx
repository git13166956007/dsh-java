import { useEffect, useState } from "react";
import { PageEmpty } from "@/components/PageEmpty";
import { PageHeader } from "@/components/PageHeader";
import { ResourceGrid } from "@/components/ResourceGrid";
import { Badge } from "@/components/ui/badge";
import { api, type AgentSummary } from "@/utils/api";

export default function AgentsView() {
  const [items, setItems] = useState<AgentSummary[]>([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    api.agents().then(setItems).catch(() => {}).finally(() => setLoading(false));
  }, []);

  return (
    <div className="p-6">
      <PageHeader title="Agents" />
      {loading ? (
        <div className="py-12 text-center text-sm text-muted-foreground">Loading...</div>
      ) : items.length === 0 ? (
        <PageEmpty title="No agents" description="Agent profiles are loaded from the runtime" />
      ) : (
        <ResourceGrid>
          {items.map((item) => (
            <div key={item.id} className="rounded-lg border bg-card p-4">
              <div className="flex items-center justify-between gap-3">
                <div className="font-medium">{item.name}</div>
                {item.mode ? <Badge variant="secondary">{item.mode}</Badge> : null}
              </div>
              <p className="mt-1 line-clamp-3 text-sm text-muted-foreground">
                {item.systemPrompt || "No system prompt"}
              </p>
            </div>
          ))}
        </ResourceGrid>
      )}
    </div>
  );
}
