import { useEffect, useState } from "react";
import { Check, Plus, Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { PageEmpty } from "@/components/PageEmpty";
import { PageHeader } from "@/components/PageHeader";
import { ResourceGrid } from "@/components/ResourceGrid";
import { StatusBadge } from "@/components/StatusBadge";
import { api, type ToolSummary } from "@/utils/api";
import { ConfirmDialog } from "@/components/ConfirmDialog";

const emptyForm = { name: "", description: "", parameters: '{"type":"object"}', result: "", approvalRequired: false };

export default function ToolsView() {
  const [items, setItems] = useState<ToolSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [showForm, setShowForm] = useState(false);
  const [editingName, setEditingName] = useState<string | null>(null);
  const [error, setError] = useState("");
  const [deleteTarget, setDeleteTarget] = useState<ToolSummary | null>(null);
  const [form, setForm] = useState(emptyForm);

  useEffect(() => {
    refresh();
  }, []);

  async function refresh() {
    setLoading(true);
    try {
      setItems(await api.tools());
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : String(requestError));
    } finally {
      setLoading(false);
    }
  }

  async function save() {
    let parameters: unknown;
    try {
      parameters = JSON.parse(form.parameters);
      if (!parameters || typeof parameters !== "object" || Array.isArray(parameters)) {
        throw new Error("JSON Schema must be an object");
      }
    } catch (parseError) {
      setError(`JSON Schema 无效：${parseError instanceof Error ? parseError.message : String(parseError)}`);
      return;
    }
    setError("");
    try {
      if (editingName) await api.updateTool(editingName, { ...form, parameters });
      else await api.createTool({ ...form, parameters });
      setShowForm(false);
      setEditingName(null);
      setForm(emptyForm);
      await refresh();
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : String(requestError));
    }
  }

  function edit(item: ToolSummary) {
    setEditingName(item.name);
    setError("");
    setForm({
      name: item.name,
      description: item.description || "",
      parameters: JSON.stringify(item.parameters || { type: "object" }, null, 2),
      result: item.result || "",
      approvalRequired: Boolean(item.approvalRequired),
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
        title="Tools"
        actions={
          <Button
            onClick={() => {
              setForm(emptyForm);
              setEditingName(null);
              setShowForm(true);
            }}
          >
            <Plus />
            New Tool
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
            <Label htmlFor="tool-name">Name</Label>
            <Input id="tool-name" value={form.name} onChange={(event) => setForm({ ...form, name: event.target.value })} />
            {editingName ? <div className="text-xs text-muted-foreground">工具名称创建后不可修改</div> : null}
          </div>
          <div className="space-y-1">
            <Label htmlFor="tool-description">Description</Label>
            <Input
              id="tool-description"
              value={form.description}
              onChange={(event) => setForm({ ...form, description: event.target.value })}
            />
          </div>
          <div className="space-y-1 md:col-span-2">
            <Label htmlFor="tool-parameters">JSON Schema</Label>
            <Textarea
              id="tool-parameters"
              className="resize-none font-mono"
              rows={4}
              value={form.parameters}
              onChange={(event) => setForm({ ...form, parameters: event.target.value })}
            />
          </div>
          <div className="space-y-1">
            <Label htmlFor="tool-result">Fixed Result</Label>
            <Input id="tool-result" value={form.result} onChange={(event) => setForm({ ...form, result: event.target.value })} />
          </div>
          <label className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              checked={form.approvalRequired}
              onChange={(event) => setForm({ ...form, approvalRequired: event.target.checked })}
            />
            Requires approval
          </label>
          <div className="flex gap-2 md:col-span-2">
            <Button type="submit">
              <Check />
              Save
            </Button>
            <Button type="button" variant="outline" onClick={() => { setShowForm(false); setEditingName(null); setError(""); }}>
              Cancel
            </Button>
          </div>
        </form>
      ) : null}

      {loading ? (
        <div className="py-12 text-center text-sm text-muted-foreground">Loading...</div>
      ) : items.length === 0 ? (
        <PageEmpty title="No tools" description="Add custom tools or connect MCP servers" />
      ) : (
        <ResourceGrid>
          {items.map((item) => (
            <div key={item.name} className="rounded-lg border bg-card p-4">
              <div className="flex items-center justify-between gap-3">
                <div className="font-medium">{item.name}</div>
                <StatusBadge status={item.enabled !== false ? "ENABLED" : "DISABLED"} />
              </div>
              <p className="mt-1 line-clamp-2 text-sm text-muted-foreground">{item.description || "No description"}</p>
              <div className="mt-3 flex gap-2">
                <Button size="sm" variant="outline" onClick={() => void action(() => api.updateTool(item.name, { enabled: item.enabled === false }))}>
                  {item.enabled === false ? "Enable" : "Disable"}
                </Button>
                <Button size="sm" variant="outline" onClick={() => void action(() => api.updateTool(item.name, { approvalRequired: !item.approvalRequired }))}>
                  {item.approvalRequired ? "No approval" : "Require approval"}
                </Button>
                <Button size="sm" variant="outline" disabled={!item.removable || item.source !== "custom"} onClick={() => edit(item)}>Edit</Button>
                <Button
                  size="sm"
                  variant="ghost"
                  disabled={!item.removable}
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
        title="删除这个工具？"
        description={deleteTarget ? `自定义工具 ${deleteTarget.name} 将从当前工作区移除。` : undefined}
        confirmLabel="删除工具"
        destructive
        onOpenChange={(open) => !open && setDeleteTarget(null)}
        onConfirm={async () => {
          if (deleteTarget) await api.deleteTool(deleteTarget.name);
          setDeleteTarget(null);
          await refresh();
        }}
      />
    </div>
  );
}
