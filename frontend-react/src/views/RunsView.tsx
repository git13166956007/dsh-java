import { useCallback, useEffect, useState } from "react";
import { ArrowUpRight, ChevronDown, RefreshCw, Search, XCircle } from "lucide-react";
import { Link } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { RunStatus, dateTime, readable } from "@/components/RunPresentation";
import { api, type RunEventRecord, type RunSummary } from "@/utils/api";
import { formatElapsed, timestamp } from "@/utils/run-timing";
import { parseToolEvent } from "@/utils/tool-events";

const eventNames: Record<string, string> = {
  run_started: "开始运行", run_completed: "运行完成", run_failed: "运行失败", run_cancelled: "运行取消",
  reasoning_delta: "思考", model_delta: "回答", model_response: "模型响应", tool_call: "调用工具", tool_result: "工具结果",
  tool_approval_requested: "等待工具审批", tool_approval_granted: "已批准工具", tool_approval_denied: "已拒绝工具",
  approval_required: "等待审批", approval_requested: "等待审批", approval_resolved: "审批结果",
  sub_agent_started: "启动子智能体", sub_agent_completed: "子智能体完成", sub_agent_failed: "子智能体失败",
};

export default function RunsView() {
  const [items, setItems] = useState<RunSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [filter, setFilter] = useState("ALL");
  const [query, setQuery] = useState("");
  const [selected, setSelected] = useState<string | null>(null);
  const [events, setEvents] = useState<RunEventRecord[]>([]);
  const [eventsLoading, setEventsLoading] = useState(false);
  const [eventsError, setEventsError] = useState("");
  const [canceling, setCanceling] = useState<string | null>(null);

  const load = useCallback(async () => {
    setError("");
    try { setItems(await api.runs()); } catch (e) { setError(e instanceof Error ? e.message : "无法加载运行记录"); }
    finally { setLoading(false); }
  }, []);
  useEffect(() => { void load(); }, [load]);
  useEffect(() => {
    if (!selected) return;
    let active = true;
    setEventsLoading(true); setEventsError(""); setEvents([]);
    api.runEvents(selected).then((value) => { if (active) setEvents(value); })
      .catch((e) => { if (active) setEventsError(e instanceof Error ? e.message : "无法加载运行详情"); })
      .finally(() => { if (active) setEventsLoading(false); });
    return () => { active = false; };
  }, [selected]);

  async function cancel(id: string) {
    setCanceling(id); setError("");
    try { await api.cancelRun(id); await load(); }
    catch (e) { setError(e instanceof Error ? e.message : "取消失败"); }
    finally { setCanceling(null); }
  }
  const rows = items.filter((item) => (filter === "ALL" || item.status?.toUpperCase() === filter)
    && `${item.id} ${item.kind} ${item.error || ""} ${item.output || ""}`.toLowerCase().includes(query.toLowerCase()));
  const counts = (status: string) => items.filter((item) => item.status?.toUpperCase() === status).length;

  return <div className="h-full overflow-y-auto"><div className="mx-auto max-w-6xl px-5 py-7 sm:px-8">
    <div className="mb-7 flex flex-wrap items-start justify-between gap-4">
      <div><h1 className="text-xl font-semibold tracking-tight">运行记录</h1><p className="mt-1.5 text-sm text-muted-foreground">查看聊天、计划和智能体每次执行的状态与过程。</p></div>
      <Button variant="outline" size="sm" onClick={() => void load()}><RefreshCw className="size-4" />刷新</Button>
    </div>
    {error && <div role="alert" className="mb-4 rounded-md border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}
    <div className="mb-5 grid grid-cols-2 gap-3 sm:grid-cols-4">
      {[["全部记录", items.length], ["进行中", counts("RUNNING")], ["等待审批", counts("WAITING_APPROVAL")], ["失败", counts("FAILED")]].map(([label, count]) => <div key={label} className="rounded-lg border bg-card px-4 py-3"><div className="text-xs text-muted-foreground">{label}</div><div className="mt-1 text-xl font-semibold tabular-nums">{count}</div></div>)}
    </div>
    <div className="mb-3 flex flex-wrap items-center gap-2">
      <div className="relative min-w-48 flex-1"><Search className="absolute left-3 top-2.5 size-4 text-muted-foreground" /><input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="搜索内容或运行 ID" aria-label="搜索运行记录" className="h-9 w-full rounded-md border bg-background pl-9 pr-3 text-sm outline-none focus:ring-2 focus:ring-ring/30" /></div>
      <select value={filter} onChange={(e) => setFilter(e.target.value)} aria-label="按状态筛选" className="h-9 rounded-md border bg-background px-3 text-sm"><option value="ALL">全部状态</option><option value="RUNNING">进行中</option><option value="WAITING_APPROVAL">等待审批</option><option value="COMPLETED">已完成</option><option value="FAILED">失败</option><option value="CANCELLED">已取消</option></select>
    </div>
    {loading ? <p className="py-12 text-center text-sm text-muted-foreground">正在加载运行记录…</p> : rows.length === 0 ? <div className="rounded-lg border bg-card px-5 py-12 text-center"><p className="font-medium">{items.length ? "没有符合条件的记录" : "还没有运行记录"}</p><p className="mt-1 text-sm text-muted-foreground">{items.length ? "试试调整搜索内容或状态筛选。" : "开始一次聊天或执行计划后，记录会显示在这里。"}</p></div> : <div className="overflow-hidden rounded-lg border bg-card divide-y">
      {rows.map((item) => {
        const start = timestamp(item.startedAt); const end = timestamp(item.completedAt);
        const elapsed = start != null && end != null && end >= start ? formatElapsed(end - start) : null;
        const open = selected === item.id;
        return <div key={item.id} id={`run-${item.id}`}>
          <button type="button" onClick={() => setSelected(open ? null : item.id)} aria-expanded={open} className="flex w-full items-center gap-4 px-4 py-4 text-left hover:bg-muted/40 focus-visible:outline-2 focus-visible:outline-ring sm:px-5">
            <div className="min-w-0 flex-1"><div className="flex flex-wrap items-center gap-2"><span className="font-medium">{readable(item.kind)}</span><RunStatus value={item.status} /><span className="text-xs text-muted-foreground">{dateTime(item.startedAt)}{elapsed ? ` · 用时 ${elapsed}` : ""}</span></div>
              <p className="mt-1 truncate text-sm text-muted-foreground">{item.error || item.errorText || item.output || `运行 ID：${item.id}`}</p></div>
            <ChevronDown className={`size-4 shrink-0 text-muted-foreground transition-transform ${open ? "rotate-180" : ""}`} />
          </button>
          {open && <div className="border-t bg-muted/20 px-4 py-4 sm:px-5"><div className="flex flex-wrap items-center gap-3 text-xs text-muted-foreground"><span className="break-all">运行 ID：{item.id}</span>{item.modelId && <span>模型：{item.modelId}</span>}</div>
            <div className="mt-3 flex flex-wrap gap-2">{item.conversationId && <Button asChild size="sm" variant="outline"><Link to={`/?conversationId=${encodeURIComponent(item.conversationId)}`}>查看会话 <ArrowUpRight className="size-3.5" /></Link></Button>}{["RUNNING", "WAITING_APPROVAL"].includes(item.status?.toUpperCase()) && <Button size="sm" variant="outline" disabled={canceling === item.id} onClick={() => void cancel(item.id)}><XCircle className="size-4" />{canceling === item.id ? "正在取消…" : "取消运行"}</Button>}</div>
            {items.some((child) => child.parentRunId === item.id) && <div className="mt-5"><h3 className="text-sm font-medium">子运行</h3><div className="mt-2 flex flex-wrap gap-2">{items.filter((child) => child.parentRunId === item.id).map((child) => <button key={child.id} type="button" onClick={() => { setFilter("ALL"); setQuery(""); setSelected(child.id); window.setTimeout(() => document.getElementById(`run-${child.id}`)?.scrollIntoView({ block: "start", behavior: "smooth" }), 0); }} className="rounded-md border bg-background px-3 py-2 text-left text-xs hover:bg-muted">{readable(child.kind)} <span className="ml-2 text-muted-foreground">{readable(child.status)}</span></button>)}</div><p className="mt-1 text-xs text-muted-foreground">点击子运行查看其独立过程。</p></div>}
            <div className="mt-5"><h3 className="text-sm font-medium">执行过程</h3><p className="mt-1 text-xs text-muted-foreground">按发生顺序展示已记录的步骤，点击查看内容。</p>{eventsLoading ? <p className="mt-2 text-sm text-muted-foreground">正在加载…</p> : eventsError ? <p role="alert" className="mt-2 text-sm text-destructive">{eventsError}</p> : events.length ? <ol className="mt-3 space-y-2 border-l pl-4">{events.map((event, index) => {
              const tool = (event.type === "tool_call" || event.type === "tool_result") && event.payload ? parseToolEvent(event.payload) : null;
              const matchingResult = event.type === "tool_call" && tool?.id ? events.slice(index + 1).find((candidate) => candidate.type === "tool_result" && candidate.payload && parseToolEvent(candidate.payload).id === tool.id) : undefined;
              const eventStart = timestamp(event.createdAt); const eventEnd = timestamp(matchingResult?.createdAt || event.endAt);
              const duration = eventStart != null && eventEnd != null && eventEnd > eventStart ? formatElapsed(eventEnd - eventStart) : null;
              const content = tool ? tool.details : event.payload;
              return <li key={event.id} className="text-sm"><details className="rounded-md border bg-background"><summary className="flex cursor-pointer list-none flex-wrap items-center gap-2 px-3 py-2 hover:bg-muted/40"><span className="font-medium">{eventNames[event.type] || event.type}{tool ? `：${tool.name}` : ""}</span><span className="ml-auto text-xs text-muted-foreground">{dateTime(event.createdAt)}{duration ? ` · ${duration}` : ""}</span><ChevronDown className="size-3.5 text-muted-foreground" /></summary><div className="border-t px-3 py-2"><p className="whitespace-pre-wrap break-words text-muted-foreground">{content || "此步骤没有附加内容。"}</p>{tool?.id && <p className="mt-2 break-all text-xs text-muted-foreground">调用 ID：{tool.id}</p>}</div></details></li>;
            })}</ol> : <p className="mt-2 text-sm text-muted-foreground">暂无过程记录。</p>}</div>
          </div>}
        </div>;
      })}
    </div>}
  </div></div>;
}
