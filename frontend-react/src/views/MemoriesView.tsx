import { useEffect, useState } from "react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { PageEmpty } from "@/components/PageEmpty";
import { PageHeader } from "@/components/PageHeader";
import { ResourceGrid } from "@/components/ResourceGrid";
import { api, type MemorySummary } from "@/utils/api";

export default function MemoriesView() {
  const [namespace, setNamespace] = useState("conversation");
  const [subjectKey, setSubjectKey] = useState("");
  const [items, setItems] = useState<MemorySummary[]>([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    refresh();
  }, []);

  async function refresh() {
    setLoading(true);
    try {
      setItems(await api.memories(namespace, subjectKey));
    } catch {
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="p-6">
      <PageHeader title="Memories" />
      <div className="mb-4 flex flex-wrap gap-2">
        <Input className="w-48" value={namespace} onChange={(event) => setNamespace(event.target.value)} placeholder="namespace" />
        <Input className="w-48" value={subjectKey} onChange={(event) => setSubjectKey(event.target.value)} placeholder="subjectKey" />
        <Button variant="outline" onClick={refresh}>
          Refresh
        </Button>
      </div>
      {loading ? (
        <div className="py-12 text-center text-sm text-muted-foreground">Loading...</div>
      ) : items.length === 0 ? (
        <PageEmpty title="No memories" description="Memories are extracted from conversations when enabled" />
      ) : (
        <ResourceGrid>
          {items.map((item) => (
            <div key={item.id} className="rounded-lg border bg-card p-4">
              <p className="text-sm">{item.content}</p>
              <div className="mt-2 text-xs text-muted-foreground">
                {item.memoryType} · importance {item.importance}
              </div>
            </div>
          ))}
        </ResourceGrid>
      )}
    </div>
  );
}
