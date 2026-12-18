import { useCallback, useEffect, useState } from "react";
import { ChevronDown, Pencil, RefreshCw } from "lucide-react";
import { Link } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { RunStatus, dateTime } from "@/components/RunPresentation";
import { api, type PlanSummary } from "@/utils/api";

type Draft = { title: string; goal: string; steps: Array<{ id: string; title: string; instruction: string }> };
const field = "w-full rounded-md border bg-background px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-ring/30";

export default function PlansView() {
  const [items, setItems] = useState<PlanSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [open, setOpen] = useState<string | null>(null);
  const [editing, setEditing] = useState<string | null>(null);
  const [draft, setDraft] = useState<Draft | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const load = useCallback(async () => {
    setError("");
    try { setItems((await api.plans()).sort((a, b) => String(b.updatedAt || "").localeCompare(String(a.updatedAt || "")))); } catch (e) { setError(e instanceof Error ? e.message : "无法加载计划"); }
    finally { setLoading(false); }
  }, []);
  useEffect(() => { void load(); }, [load]);
  async function perform(id: string, action: "approve" | "execute" | "cancel" | "edit") {
    setBusy(id); setError("");
    try {
      if (action === "edit" && draft) await api.editPlan(id, draft);
      if (action === "approve") await api.approvePlan(id);
      if (action === "execute") await api.executePlan(id);
      if (action === "cancel") await api.cancelPlan(id);
      if (action === "edit") { setEditing(null); setDraft(null); }
      await load();
    } catch (e) { setError(e instanceof Error ? e.message : "操作失败，请重试"); }
    finally { setBusy(null); }
  }
  function edit(item: PlanSummary) {
    setOpen(item.id); setEditing(item.id);
    setDraft({ title: item.title || "", goal: item.goal || "", steps: (item.steps || []).map((step) => ({ id: step.id || "", title: step.title || "", instruction: step.instruction || "" })) });
  }
  return <div className="h-full overflow-y-auto"><div className="mx-auto max-w-5xl px-5 py-7 sm:px-8">
    <div className="mb-7 flex flex-wrap items-start justify-between gap-4"><div><h1 className="text-xl font-semibold tracking-tight">计划</h1><p className="mt-1.5 text-sm text-muted-foreground">查看任务目标、步骤与执行进度。草稿可以修改，确认后再执行。</p></div><Button variant="outline" size="sm" onClick={() => void load()}><RefreshCw className="size-4" />刷新</Button></div>
    {error && <div role="alert" className="mb-4 rounded-md border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}
    {loading ? <p className="py-12 text-center text-sm text-muted-foreground">正在加载计划…</p> : !items.length ? <div className="rounded-lg border bg-card py-12 text-center"><p className="font-medium">还没有计划</p><p className="mt-1 text-sm text-muted-foreground">创建计划后，可以在这里检查和执行。</p></div> : <div className="space-y-3">{items.map((item) => {
      const status = item.status?.toUpperCase(); const isOpen = open === item.id; const isEditing = editing === item.id && draft;
      const done = (item.steps || []).filter((step) => step.status?.toUpperCase() === "COMPLETED").length;
      return <article key={item.id} className="overflow-hidden rounded-lg border bg-card">
        <button type="button" className="flex w-full items-start gap-3 px-5 py-4 text-left hover:bg-muted/30" aria-expanded={isOpen} onClick={() => { if (!isEditing) setOpen(isOpen ? null : item.id); }}><div className="min-w-0 flex-1"><div className="flex flex-wrap items-center gap-2"><span className="font-semibold">{item.title || "未命名计划"}</span><RunStatus value={item.status} /></div><p className="mt-1 line-clamp-2 text-sm text-muted-foreground">{item.goal || "没有填写目标"}</p><p className="mt-2 text-xs text-muted-foreground">{done} / {item.steps?.length || 0} 步已完成　更新于 {dateTime(item.updatedAt)}</p></div><ChevronDown className={`mt-1 size-4 shrink-0 text-muted-foreground transition-transform ${isOpen ? "rotate-180" : ""}`} /></button>
        {isOpen && <div className="border-t px-5 py-4">
          {isEditing ? <div className="space-y-4"><label className="block text-sm font-medium">计划名称<input className={`${field} mt-1.5`} value={draft.title} onChange={(e) => setDraft({ ...draft, title: e.target.value })} /></label><label className="block text-sm font-medium">目标<textarea className={`${field} mt-1.5 min-h-20`} value={draft.goal} onChange={(e) => setDraft({ ...draft, goal: e.target.value })} /></label><div className="text-sm font-medium">步骤</div>{draft.steps.map((step, index) => <div key={step.id} className="space-y-2 rounded-md border p-3"><label className="block text-xs text-muted-foreground">步骤 {index + 1} 名称<input className={`${field} mt-1`} value={step.title} onChange={(e) => setDraft({ ...draft, steps: draft.steps.map((x, i) => i === index ? { ...x, title: e.target.value } : x) })} /></label><label className="block text-xs text-muted-foreground">执行要求<textarea className={`${field} mt-1 min-h-20`} value={step.instruction} onChange={(e) => setDraft({ ...draft, steps: draft.steps.map((x, i) => i === index ? { ...x, instruction: e.target.value } : x) })} /></label></div>)}<p className="text-xs text-muted-foreground">当前可修改名称、目标和现有步骤内容；步骤顺序与依赖关系保持不变。</p><div className="flex gap-2"><Button size="sm" disabled={busy === item.id || !draft.title.trim() || !draft.goal.trim() || draft.steps.some((s) => !s.title.trim() || !s.instruction.trim())} onClick={() => void perform(item.id, "edit")}>保存修改</Button><Button size="sm" variant="outline" disabled={busy === item.id} onClick={() => { setEditing(null); setDraft(null); }}>取消</Button></div></div> : <>
            <div className="flex flex-wrap gap-2">{status === "DRAFT" && <><Button size="sm" variant="outline" onClick={() => edit(item)}><Pencil className="size-3.5" />编辑草稿</Button><Button size="sm" disabled={busy === item.id} onClick={() => void perform(item.id, "approve")}>确认计划</Button></>}{status === "APPROVED" && <Button size="sm" disabled={busy === item.id} onClick={() => void perform(item.id, "execute")}>开始执行</Button>}{["DRAFT", "APPROVED", "RUNNING", "WAITING_APPROVAL"].includes(status || "") && <Button size="sm" variant="outline" disabled={busy === item.id} onClick={() => void perform(item.id, "cancel")}>取消计划</Button>}{status === "WAITING_APPROVAL" && <Link to="/runs" className="self-center text-sm text-primary hover:underline">查看等待审批的运行</Link>}</div>
            <h3 className="mt-5 text-sm font-semibold">执行步骤</h3><ol className="mt-3 space-y-4">{(item.steps || []).map((step, index) => <li key={step.id || index} className="flex gap-3"><span className="grid size-6 shrink-0 place-items-center rounded-full border bg-background text-xs text-muted-foreground">{step.stepNo || index + 1}</span><div className="min-w-0 flex-1"><div className="flex flex-wrap items-center gap-2"><span className="text-sm font-medium">{step.title || `步骤 ${index + 1}`}</span><RunStatus value={step.status} /></div>{step.instruction && <p className="mt-1 whitespace-pre-wrap break-words text-sm text-muted-foreground">{step.instruction}</p>}{!!step.dependsOn?.length && <p className="mt-1 text-xs text-muted-foreground">等待步骤 {step.dependsOn.join("、")} 完成</p>}{step.result && <div className="mt-2 whitespace-pre-wrap break-words rounded-md bg-muted p-3 text-sm">{step.result}</div>}</div></li>)}</ol>{!item.steps?.length && <p className="mt-3 text-sm text-muted-foreground">这个计划还没有步骤。</p>}
          </>}
        </div>}
      </article>;
    })}</div>}
  </div></div>;
}
