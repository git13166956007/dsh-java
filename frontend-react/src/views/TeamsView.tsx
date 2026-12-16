import { useEffect, useState } from "react";
import { PageEmpty } from "@/components/PageEmpty";
import { PageHeader } from "@/components/PageHeader";
import { ResourceGrid } from "@/components/ResourceGrid";
import { api, type TeamSummary } from "@/utils/api";

export default function TeamsView() {
  const [items, setItems] = useState<TeamSummary[]>([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    api.teams().then(setItems).catch(() => {}).finally(() => setLoading(false));
  }, []);

  return (
    <div className="p-6">
      <PageHeader title="Teams" />
      {loading ? (
        <div className="py-12 text-center text-sm text-muted-foreground">Loading...</div>
      ) : items.length === 0 ? (
        <PageEmpty title="No teams" description="Create teams for multi-agent collaboration" />
      ) : (
        <ResourceGrid>
          {items.map((item) => (
            <div key={item.id} className="rounded-lg border bg-card p-4">
              <div className="font-medium">{item.name}</div>
              <p className="mt-1 line-clamp-2 text-sm text-muted-foreground">{item.goal}</p>
              <div className="mt-2 text-xs text-muted-foreground">
                {item.memberProfileIds?.length || 0} members · max {item.maxConcurrentTasks} concurrent
              </div>
            </div>
          ))}
        </ResourceGrid>
      )}
    </div>
  );
}
