import { useEffect, useState } from "react";
import { Check, Plug, Plus, Trash2, Unplug } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { PageEmpty } from "@/components/PageEmpty";
import { PageHeader } from "@/components/PageHeader";
import { ResourceGrid } from "@/components/ResourceGrid";
import { StatusBadge } from "@/components/StatusBadge";
import { api, type McpSummary } from "@/utils/api";
import { ConfirmDialog } from "@/components/ConfirmDialog";

const emptyForm = {
  name: "",
  transport: "sse",
  endpoint: "",
  command: "",
  arguments: "",
  credentialRef: "",
  enabled: true,
  approvalRequired: true,
};

export default function McpView() {
  const [items, setItems] = useState<McpSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [showForm, setShowForm] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [error, setError] = useState("");
  const [deleteTarget, setDeleteTarget] = useState<McpSummary | null>(null);
  const [form, setForm] = useState(emptyForm);

  useEffect(() => {
    refresh();
  }, []);

  async function refresh() {
    setLoading(true);
    try {
      setItems(await api.mcpServers());
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : String(requestError));
    } finally {
      setLoading(false);
    }
  }

  async function save() {
    setError("");
    try {
      const body = {
        ...form,
        arguments: form.arguments.split(",").map((value) => value.trim()).filter(Boolean),
        endpoint: form.endpoint || null,
        command: form.command || null,
        credentialRef: form.credentialRef || null,
      };
      if (editingId) await api.updateMcp(editingId, body);
      else await api.createMcp(body);
      setShowForm(false);
      setEditingId(null);
      setForm(emptyForm);
      await refresh();
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : String(requestError));
    }
  }

  function edit(item: McpSummary) {
    setEditingId(item.id);
    setError("");
    setForm({
      name: item.name,
      transport: item.transport,
      endpoint: item.endpoint || "",
      command: item.command || "",
      arguments: (item.arguments || []).join(", "),
      credentialRef: item.credentialRef || "",
      enabled: item.enabled !== false,
      approvalRequired: item.approvalRequired !== false,
    });
    setShowForm(true);
  }

  async function action(task: () => Promise<unknown>) {
    setError("");
    try {
      await task();
      await refresh();
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : String(requestError));
    }
  }

  return (
    <div className="p-6">
      <PageHeader
        title="MCP Servers"
        actions={
          <Button
            onClick={() => {
              setForm(emptyForm);
              setEditingId(null);
              setShowForm(true);
            }}
          >
            <Plus />
            New Server
          </Button>
        }
      />
      {error ? <div className="mb-3 text-sm text-destructive">{error}</div> : null}

      {showForm ? (
        <form
          className="mb-6 grid gap-4 rounded-lg border bg-card p-5 md:grid-cols-2"
          onSubmit={(event) => {
            event.preventDefault();
            void save();
          }}
        >
          <div className="space-y-1">
            <Label htmlFor="mcp-name">Name</Label>
            <Input id="mcp-name" value={form.name} onChange={(event) => setForm({ ...form, name: event.target.value })} />
          </div>
          <div className="space-y-1">
            <Label>Transport</Label>
            <Select value={form.transport} onValueChange={(value) => setForm({ ...form, transport: value })}>
              <SelectTrigger className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="sse">SSE</SelectItem>
                <SelectItem value="stdio">Stdio</SelectItem>
                <SelectItem value="streamable_http">Streamable HTTP</SelectItem>
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label htmlFor="mcp-endpoint">Endpoint URL</Label>
            <Input id="mcp-endpoint" value={form.endpoint} onChange={(event) => setForm({ ...form, endpoint: event.target.value })} />
          </div>
          <div className="space-y-1">
            <Label htmlFor="mcp-command">Command</Label>
            <Input id="mcp-command" value={form.command} onChange={(event) => setForm({ ...form, command: event.target.value })} />
          </div>
          <div className="space-y-1">
            <Label htmlFor="mcp-arguments">Arguments (comma-separated)</Label>
            <Input id="mcp-arguments" value={form.arguments} onChange={(event) => setForm({ ...form, arguments: event.target.value })} />
          </div>
          <div className="space-y-1">
            <Label htmlFor="mcp-credential">Credential Ref</Label>
            <Input id="mcp-credential" value={form.credentialRef} onChange={(event) => setForm({ ...form, credentialRef: event.target.value })} />
          </div>
          <div className="flex gap-4 md:col-span-2">
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={form.enabled} onChange={(event) => setForm({ ...form, enabled: event.target.checked })} />
              Enabled
            </label>
            <label className="flex items-center gap-2 text-sm">
              <input
                type="checkbox"
                checked={form.approvalRequired}
                onChange={(event) => setForm({ ...form, approvalRequired: event.target.checked })}
              />
              Requires approval
            </label>
          </div>
          <div className="flex gap-2 md:col-span-2">
            <Button type="submit">
              <Check />
              Save
            </Button>
            <Button type="button" variant="outline" onClick={() => setShowForm(false)}>
              Cancel
            </Button>
          </div>
        </form>
      ) : null}

      {loading ? (
        <div className="py-12 text-center text-sm text-muted-foreground">Loading...</div>
      ) : items.length === 0 ? (
        <PageEmpty title="No MCP servers" description="Connect a server to add external tools" />
      ) : (
        <ResourceGrid>
          {items.map((item) => (
            <div key={item.id} className="rounded-lg border bg-card p-4">
              <div className="flex items-center justify-between gap-3">
                <div className="font-medium">{item.name}</div>
                <StatusBadge status={item.status || "DISCONNECTED"} />
              </div>
              <div className="mt-1 truncate font-mono text-xs text-muted-foreground">
                {item.endpoint || item.command || "-"}
              </div>
              <div className="mt-2 text-xs text-muted-foreground">
                {item.transport} · approval: {item.approvalRequired ? "yes" : "no"}
              </div>
              <div className="mt-3 flex gap-2">
                {item.status === "CONNECTED" ? (
                  <Button size="sm" variant="outline" onClick={() => void action(() => api.disconnectMcp(item.id))}>
                    <Unplug />
                    Disconnect
                  </Button>
                ) : (
                  <Button size="sm" onClick={() => void action(() => api.connectMcp(item.id))}>
                    <Plug />
                    Connect
                  </Button>
                )}
                <Button size="sm" variant="outline" onClick={() => edit(item)}>Edit</Button>
                <Button
                  size="sm"
                  variant="ghost"
                  onClick={() => {
                    setDeleteTarget(item);
                  }}
                >
                  <Trash2 />
                </Button>
              </div>
            </div>
          ))}
        </ResourceGrid>
      )}
      <ConfirmDialog
        open={Boolean(deleteTarget)}
        title="删除这个 MCP 服务？"
        description={deleteTarget ? `${deleteTarget.name} 及其连接配置将被移除。` : undefined}
        confirmLabel="删除服务"
        destructive
        onOpenChange={(open) => !open && setDeleteTarget(null)}
        onConfirm={async () => {
          if (deleteTarget) await api.deleteMcp(deleteTarget.id);
          setDeleteTarget(null);
          await refresh();
        }}
      />
    </div>
  );
}
