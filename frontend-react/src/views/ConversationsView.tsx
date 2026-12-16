import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { PageEmpty } from "@/components/PageEmpty";
import { PageHeader } from "@/components/PageHeader";
import { ResourceGrid } from "@/components/ResourceGrid";
import { api, type ConversationSummary } from "@/utils/api";

export default function ConversationsView() {
  const navigate = useNavigate();
  const [items, setItems] = useState<ConversationSummary[]>([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    api.conversations().then(setItems).catch(() => {}).finally(() => setLoading(false));
  }, []);

  async function remove(id: string) {
    await api.deleteConversation(id);
    setItems((current) => current.filter((item) => item.id !== id));
  }

  return (
    <div className="p-6">
      <PageHeader title="Conversations" />
      {loading ? (
        <div className="py-12 text-center text-sm text-muted-foreground">Loading...</div>
      ) : items.length === 0 ? (
        <PageEmpty title="No conversations" description="Start a chat to create one" />
      ) : (
        <ResourceGrid>
          {items.map((item) => (
            <div key={item.id} className="rounded-lg border bg-card p-4">
              <div className="flex items-start justify-between gap-3">
                <button
                  className="text-left font-medium text-primary hover:underline"
                  onClick={() => navigate(`/?conversationId=${encodeURIComponent(item.id)}`)}
                >
                  {item.title}
                </button>
                <Button variant="ghost" size="icon-sm" onClick={() => remove(item.id)}>
                  <Trash2 />
                </Button>
              </div>
              <div className="mt-1 text-sm text-muted-foreground">{item.messageCount} messages</div>
              <div className="mt-1 truncate font-mono text-xs text-muted-foreground">{item.id}</div>
            </div>
          ))}
        </ResourceGrid>
      )}
    </div>
  );
}
