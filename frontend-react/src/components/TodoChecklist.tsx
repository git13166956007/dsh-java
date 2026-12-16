import { CheckCircle2, ChevronDown, Circle, CircleDot, ListChecks, ListTodo } from "lucide-react";
import { Task, TaskContent, TaskTrigger } from "@/components/ai-elements/task";
import type { ConversationTodo } from "@/utils/api";

function TodoGroup({ items, completed }: { items: ConversationTodo[]; completed: boolean }) {
  const Icon = completed ? ListChecks : ListTodo;
  return (
    <Task defaultOpen>
      <TaskTrigger title={completed ? "已完成" : "待办"}>
        <button type="button" className="group flex items-center gap-2 text-sm text-muted-foreground hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring rounded-sm">
          <Icon className="size-4" aria-hidden="true" />
          <span>{items.length} 项{completed ? "已完成" : "待办"}</span>
          <ChevronDown className="size-4 transition-transform group-data-[state=closed]:-rotate-90" aria-hidden="true" />
        </button>
      </TaskTrigger>
      <TaskContent className="mt-2">
        {items.map((item) => {
          const StatusIcon = item.done ? CheckCircle2 : item.inProgress ? CircleDot : Circle;
          const status = item.done ? "已完成" : item.inProgress ? "进行中" : "待办";
          return (
            <div key={item.id} className="flex items-start gap-2 text-sm text-muted-foreground">
              <StatusIcon className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
              <span className="min-w-0 break-words">
                <span className="sr-only">{status}：</span>
                {item.listName && item.listName !== "main" ? <span className="text-xs">{item.listName} · </span> : null}
                {item.text}
              </span>
            </div>
          );
        })}
      </TaskContent>
    </Task>
  );
}

export function TodoChecklist({ items, error, onRetry }: {
  items: ConversationTodo[];
  error: boolean;
  onRetry: () => void;
}) {
  if (items.length === 0 && !error) return null;
  const pending = items.filter((item) => !item.done);
  const completed = items.filter((item) => item.done);
  return (
    <section aria-label="会话待办" className="w-full max-w-[95%] space-y-4">
      {pending.length ? <TodoGroup items={pending} completed={false} /> : null}
      {completed.length ? <TodoGroup items={completed} completed /> : null}
      {error ? <button type="button" onClick={onRetry} className="text-xs text-muted-foreground underline">待办更新失败，点击重试</button> : null}
    </section>
  );
}
