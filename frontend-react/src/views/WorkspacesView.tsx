import { useEffect, useState } from "react";
import { PageEmpty } from "@/components/PageEmpty";
import { PageHeader } from "@/components/PageHeader";
import { ResourceGrid } from "@/components/ResourceGrid";
import { StatusBadge } from "@/components/StatusBadge";
import { api, type WorkspaceSummary } from "@/utils/api";

export default function WorkspacesView() {
  const [items, setItems] = useState<WorkspaceSummary[]>([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    api.workspaces().then(setItems).catch(() => {}).finally(() => setLoading(false));
  }, []);

  return (
    <div className="p-6">
      <PageHeader title="Workspaces" />
      {loading ? (
        <div className="py-12 text-center text-sm text-muted-foreground">Loading...</div>
      ) : items.length === 0 ? (
        <PageEmpty title="No workspaces" description="Add workspace profiles to enable file and shell tools" />
      ) : (
        <ResourceGrid>
          {items.map((item) => (
            <div key={item.id} className="rounded-lg border bg-card p-4">
              <div className="flex items-center justify-between gap-3">
                <div className="font-medium">{item.name}</div>
                {item.active ? <StatusBadge status="ACTIVE" /> : null}
              </div>
              <div className="mt-1 truncate font-mono text-xs text-muted-foreground">{item.directory}</div>
              <div className="mt-2 text-xs text-muted-foreground">
                Write: {item.writeEnabled ? "on" : "off"} · {item.maxReadBytes}B read
              </div>
            </div>
          ))}
        </ResourceGrid>
      )}
    </div>
  );
}
