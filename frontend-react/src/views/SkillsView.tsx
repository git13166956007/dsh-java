import { useEffect, useState } from "react";
import { Check, Plus, RefreshCw, Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { PageEmpty } from "@/components/PageEmpty";
import { PageHeader } from "@/components/PageHeader";
import { Badge } from "@/components/ui/badge";
import { api, type SkillSummary } from "@/utils/api";
import { ConfirmDialog } from "@/components/ConfirmDialog";

const emptyForm = { id: "", name: "", version: "0.1.0", description: "", content: "", enabled: true };

export default function SkillsView() {
  const [items, setItems] = useState<SkillSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [showForm, setShowForm] = useState(false);
  const [editing, setEditing] = useState(false);
  const [form, setForm] = useState(emptyForm);
  const [error, setError] = useState("");
  const [deleteTarget, setDeleteTarget] = useState<SkillSummary | null>(null);

  useEffect(() => { void refresh(); }, []);

  async function refresh() {
    setLoading(true);
    setError("");
    try {
      setItems(await api.skills());
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : String(requestError));
    } finally {
      setLoading(false);
    }
  }

  async function save() {
    if (!form.id.trim() || !form.content.trim()) {
      setError("Skill ID 和内容不能为空");
      return;
    }
    setError("");
    try {
      await api.createSkill(form);
      setShowForm(false);
      setEditing(false);
      setForm(emptyForm);
      await refresh();
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : String(requestError));
    }
  }

  function edit(item: SkillSummary) {
    setForm({
      id: item.id,
      name: item.name || "",
      version: item.version || "0.1.0",
      description: item.description || "",
      content: item.content || "",
      enabled: item.enabled !== false,
    });
    setEditing(true);
    setError("");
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
        title="Skills"
        actions={
          <div className="flex gap-2">
            <Button variant="outline" onClick={() => void action(api.refreshSkills)}>
              <RefreshCw /> Reload
            </Button>
            <Button onClick={() => { setForm(emptyForm); setEditing(false); setError(""); setShowForm(true); }}>
              <Plus /> New Skill
            </Button>
          </div>
        }
      />
      {error ? <div className="mb-3 text-sm text-destructive">{error}</div> : null}

      {showForm ? (
        <form className="mb-6 grid gap-4 rounded-lg border bg-card p-5 md:grid-cols-2" onSubmit={(event) => { event.preventDefault(); void save(); }}>
          <div className="font-medium md:col-span-2">{editing ? "Edit Skill" : "New Skill"}</div>
          <div className="space-y-1">
            <Label htmlFor="skill-id">ID</Label>
            <Input id="skill-id" value={form.id} disabled={editing} onChange={(event) => setForm({ ...form, id: event.target.value })} placeholder="my-skill" />
          </div>
          <div className="space-y-1">
            <Label htmlFor="skill-name">Name</Label>
            <Input id="skill-name" value={form.name} onChange={(event) => setForm({ ...form, name: event.target.value })} />
          </div>
          <div className="space-y-1">
            <Label htmlFor="skill-version">Version</Label>
            <Input id="skill-version" value={form.version} onChange={(event) => setForm({ ...form, version: event.target.value })} />
          </div>
          <div className="space-y-1">
            <Label htmlFor="skill-description">Description</Label>
            <Input id="skill-description" value={form.description} onChange={(event) => setForm({ ...form, description: event.target.value })} />
          </div>
          <div className="space-y-1 md:col-span-2">
            <Label htmlFor="skill-content">Instructions</Label>
            <Textarea id="skill-content" rows={12} value={form.content} onChange={(event) => setForm({ ...form, content: event.target.value })} placeholder="Describe when and how the agent should use this skill..." />
          </div>
          <label className="flex items-center gap-2 text-sm">
            <input type="checkbox" checked={form.enabled} onChange={(event) => setForm({ ...form, enabled: event.target.checked })} /> Enabled
          </label>
          <div className="flex gap-2 md:col-span-2">
            <Button type="submit"><Check /> Save</Button>
            <Button type="button" variant="outline" onClick={() => { setShowForm(false); setError(""); }}>Cancel</Button>
          </div>
        </form>
      ) : null}

      {loading ? (
        <div className="py-12 text-center text-sm text-muted-foreground">Loading...</div>
      ) : items.length === 0 ? (
        <PageEmpty title="No skills" description="Create a skill or add SKILL.md files to the skills directory" />
      ) : (
        <div className="flex flex-col gap-2">
          {items.map((item) => (
            <div key={item.id} className="flex items-center gap-3 rounded-lg border bg-card px-4 py-3">
              <div className="min-w-0 flex-1">
                <div className="font-medium">{item.name || item.id}</div>
                <div className="truncate text-sm text-muted-foreground">{item.description || "No description"}</div>
              </div>
              <Badge>{item.enabled !== false ? "enabled" : "disabled"}</Badge>
              <Badge variant="outline">v{item.version}</Badge>
              <Button size="sm" variant="outline" onClick={() => void action(() => api.updateSkill(item.id, { enabled: item.enabled === false }))}>
                {item.enabled === false ? "Enable" : "Disable"}
              </Button>
              <Button size="sm" variant="outline" onClick={() => edit(item)}>Edit</Button>
              <Button size="icon-sm" variant="ghost" onClick={() => setDeleteTarget(item)}>
                <Trash2 />
              </Button>
            </div>
          ))}
        </div>
      )}
      <ConfirmDialog
        open={Boolean(deleteTarget)}
        title="移除这个 Skill？"
        description={deleteTarget ? `Skill ${deleteTarget.name || deleteTarget.id} 的文件和配置将被移除。` : undefined}
        confirmLabel="移除 Skill"
        destructive
        onOpenChange={(open) => !open && setDeleteTarget(null)}
        onConfirm={async () => {
          if (deleteTarget) await api.deleteSkill(deleteTarget.id);
          setDeleteTarget(null);
          await refresh();
        }}
      />
    </div>
  );
}
