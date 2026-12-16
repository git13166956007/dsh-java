import { useEffect, useState } from "react";
import { PageEmpty } from "@/components/PageEmpty";
import { PageHeader } from "@/components/PageHeader";
import { ResourceGrid } from "@/components/ResourceGrid";
import { api } from "@/utils/api";

export default function MetricsView() {
  const [metrics, setMetrics] = useState<Record<string, unknown>>({});
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    api.metrics().then(setMetrics).catch(() => {}).finally(() => setLoading(false));
  }, []);

  return (
    <div className="p-6">
      <PageHeader title="Metrics" />
      {loading ? (
        <div className="py-12 text-center text-sm text-muted-foreground">Loading...</div>
      ) : Object.keys(metrics).length === 0 ? (
        <PageEmpty title="No metrics" description="Metrics will appear once the runtime receives traffic" />
      ) : (
        <ResourceGrid>
          {Object.entries(metrics).map(([key, value]) => (
            <div key={key} className="rounded-lg border bg-card p-4">
              <div className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">{key}</div>
              <div className="mt-1 break-all font-mono text-xl font-semibold">
                {typeof value === "object" ? JSON.stringify(value) : String(value)}
              </div>
            </div>
          ))}
        </ResourceGrid>
      )}
    </div>
  );
}
