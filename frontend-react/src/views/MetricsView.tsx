import { useCallback, useEffect, useState } from "react";
import { RefreshCw } from "lucide-react";
import { Link } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { dateTime } from "@/components/RunPresentation";
import { api, type ModelSummary, type ModelUsage, type RunSummary } from "@/utils/api";

type UsageRow = { model: ModelSummary; usage?: ModelUsage; error?: string };
const number = (value: number) => new Intl.NumberFormat("zh-CN").format(value);
const money = (value: number) => `$${value.toFixed(value > 0 && value < 0.01 ? 6 : 4)}`;

export default function MetricsView() {
  const [runs, setRuns] = useState<RunSummary[]>([]);
  const [rows, setRows] = useState<UsageRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const load = useCallback(async () => {
    setError("");
    try {
      const [runItems, models] = await Promise.all([api.runs(), api.models()]);
      setRuns(runItems);
      setRows(await Promise.all(models.map(async (model) => {
        try { return { model, usage: await api.modelUsage(model.id) }; }
        catch { return { model, error: "用量加载失败" }; }
      })));
    } catch (e) { setError(e instanceof Error ? e.message : "无法加载统计数据"); }
    finally { setLoading(false); }
  }, []);
  useEffect(() => { void load(); }, [load]);
  const count = (status: string) => runs.filter((run) => run.status?.toUpperCase() === status).length;
  const unknownPrice = rows.some(({ model, usage, error }) => error || (usage && usage.requestCount > 0 && (model.inputPricePerMillionTokens == null || model.outputPricePerMillionTokens == null)));
  const cost = rows.reduce((sum, row) => sum + (row.usage?.estimatedCostUsd || 0), 0);
  const tokens = rows.reduce((sum, row) => sum + (row.usage?.totalTokens || 0), 0);
  const calls = rows.reduce((sum, row) => sum + (row.usage?.requestCount || 0), 0);
  return <div className="h-full overflow-y-auto"><div className="mx-auto max-w-6xl px-5 py-7 sm:px-8">
    <div className="mb-7 flex flex-wrap items-start justify-between gap-4"><div><h1 className="text-xl font-semibold tracking-tight">运行统计与成本</h1><p className="mt-1.5 text-sm text-muted-foreground">查看任务执行情况，以及各模型累计用量和估算费用。</p></div><Button variant="outline" size="sm" onClick={() => void load()}><RefreshCw className="size-4" />刷新</Button></div>
    {error && <div role="alert" className="mb-4 rounded-md border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}
    {loading ? <p className="py-12 text-center text-sm text-muted-foreground">正在加载统计数据…</p> : <>
      <section><div className="mb-3 flex items-end justify-between"><div><h2 className="font-semibold">运行情况</h2><p className="mt-1 text-xs text-muted-foreground">根据保存的运行状态统计，包含聊天、计划和子任务；异常中断的旧任务状态可能未更新。</p></div><Link className="text-sm text-primary hover:underline" to="/runs">查看运行记录</Link></div>
        <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">{[["全部运行", runs.length], ["进行中", count("RUNNING")], ["已完成", count("COMPLETED")], ["失败", count("FAILED")]].map(([label, value]) => <div key={label} className="rounded-lg border bg-card px-4 py-4"><div className="text-sm text-muted-foreground">{label}</div><div className="mt-2 text-2xl font-semibold tabular-nums">{number(Number(value))}</div></div>)}</div>
      </section>
      <section className="mt-8"><div><h2 className="font-semibold">模型用量与成本</h2><p className="mt-1 text-xs leading-5 text-muted-foreground">统计当前模型配置关联的累计用量；Token 可能由系统估算。费用按调用时的价格估算，过去未配置价格的用量可能未计费，不等于供应商账单；已删除模型不计入。</p></div>
        <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-3">{[["成功的模型请求", number(calls)], ["累计 Token", number(tokens)], ["已记录的估算费用", unknownPrice ? "部分数据未计价" : money(cost)]].map(([label, value]) => <div key={label} className="rounded-lg border bg-card px-4 py-4"><div className="text-sm text-muted-foreground">{label}</div><div className="mt-2 text-xl font-semibold tabular-nums">{value}</div></div>)}</div>
        {unknownPrice && <p className="mt-3 text-sm text-amber-700">部分已使用的模型未配置完整价格，无法准确计算总费用。请在<Link to="/models" className="underline underline-offset-2">模型设置</Link>中检查价格；历史费用不会自动重新计算。</p>}
        <div className="mt-4 overflow-x-auto rounded-lg border bg-card"><table className="w-full min-w-[720px] text-left text-sm"><thead className="border-b bg-muted/40 text-xs text-muted-foreground"><tr><th className="px-4 py-3 font-medium">模型</th><th className="px-4 py-3 font-medium">请求</th><th className="px-4 py-3 font-medium">输入 / 输出 Token</th><th className="px-4 py-3 font-medium">估算费用</th><th className="px-4 py-3 font-medium">最近使用</th></tr></thead><tbody className="divide-y">{rows.map(({ model, usage, error: usageError }) => <tr key={model.id}><td className="px-4 py-3"><div className="font-medium">{model.name || model.model}</div><div className="mt-0.5 text-xs text-muted-foreground">{model.model}</div></td><td className="px-4 py-3 tabular-nums">{usage ? number(usage.requestCount) : "—"}</td><td className="px-4 py-3 tabular-nums">{usage ? `${number(usage.promptTokens)} / ${number(usage.completionTokens)}` : "—"}</td><td className="px-4 py-3">{usageError || !usage ? "加载失败" : model.inputPricePerMillionTokens == null || model.outputPricePerMillionTokens == null ? "未配置价格" : money(usage.estimatedCostUsd)}</td><td className="px-4 py-3 text-muted-foreground">{dateTime(usage?.lastUsedAt)}</td></tr>)}{!rows.length && <tr><td colSpan={5} className="px-4 py-8 text-center text-muted-foreground">暂无模型配置。</td></tr>}</tbody></table></div>
      </section>
    </>}
  </div></div>;
}
