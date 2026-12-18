import { cn } from "@/lib/utils";

const labels: Record<string, string> = {
  CHAT: "聊天", AGENT: "智能体", PLAN: "计划", PLAN_STEP: "计划步骤", SUB_AGENT: "子智能体",
  DRAFT: "待确认", APPROVED: "待执行", PENDING: "等待中", RUNNING: "进行中",
  WAITING_APPROVAL: "等待审批", COMPLETED: "已完成", FAILED: "失败", CANCELLED: "已取消",
};

export function readable(value?: string | null) {
  if (!value) return "未知";
  return labels[value.toUpperCase()] || value;
}

export function RunStatus({ value }: { value?: string | null }) {
  const status = value?.toUpperCase() || "";
  return <span className={cn("inline-flex shrink-0 items-center gap-1.5 rounded-full px-2.5 py-1 text-xs font-medium",
    status === "COMPLETED" ? "bg-emerald-50 text-emerald-700" :
    status === "FAILED" ? "bg-red-50 text-red-700" :
    status === "RUNNING" ? "bg-blue-50 text-blue-700" :
    status === "WAITING_APPROVAL" || status === "DRAFT" ? "bg-amber-50 text-amber-700" : "bg-muted text-muted-foreground")}
  ><span className="size-1.5 rounded-full bg-current" />{readable(value)}</span>;
}

export function dateTime(value?: string | null) {
  if (!value) return "—";
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "—" : date.toLocaleString("zh-CN", { year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", second: "2-digit", hour12: false });
}
