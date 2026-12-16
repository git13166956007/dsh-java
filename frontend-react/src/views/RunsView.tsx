import { useEffect, useState } from "react";
import { XCircle } from "lucide-react";
import { Button } from "@/components/ui/button";
import { PageEmpty } from "@/components/PageEmpty";
import { PageHeader } from "@/components/PageHeader";
import { ResourceGrid } from "@/components/ResourceGrid";
import { StatusBadge } from "@/components/StatusBadge";
import { api, type RunSummary } from "@/utils/api";

export default function RunsView() {
  const [items, setItems] = useState<RunSummary[]>([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    api.runs().then(setItems).catch(() => {}).finally(() => setLoading(false));
  }, []);

  async function cancel(id: string) {
    await api.cancelRun(id);
    setItems((current) => current.map((item) => (item.id === id ? { ...item, status: "CANCELLED" } : item)));
  }

  return (
    <div className="p-6">
      <PageHeader title="Runs" />
      {loading ? (
        <div className="py-12 text-center text-sm text-muted-foreground">Loading...</div>
      ) : items.length === 0 ? (
        <PageEmpty title="No runs" description="Runs are created when you chat or execute plans" />
      ) : (
        <ResourceGrid>
          {items.map((item) => (
            <div key={item.id} className="rounded-lg border bg-card p-4">
              <div className="flex items-center justify-between gap-3">
                <div className="font-medium">{item.kind}</div>
                <StatusBadge status={item.status} />
              </div>
              <div className="mt-1 truncate font-mono text-xs text-muted-foreground">{item.id}</div>
              {item.errorText ? <div className="mt-2 text-sm text-destructive">{item.errorText}</div> : null}
              {["RUNNING", "WAITING_APPROVAL"].includes(item.status) ? (
                <Button className="mt-3" size="sm" variant="outline" onClick={() => cancel(item.id)}>
                  <XCircle />
                  Cancel
                </Button>
              ) : null}
            </div>
          ))}
        </ResourceGrid>
      )}
    </div>
  );
}
