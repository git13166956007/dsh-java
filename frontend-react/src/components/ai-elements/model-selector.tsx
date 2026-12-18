import { Check, ChevronDown, Cpu } from "lucide-react";
import { DropdownMenu as MenuPrimitive } from "radix-ui";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuLabel,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { cn } from "@/lib/utils";
import type { ModelSummary } from "@/utils/api";

export type ModelSelectorProps = {
  models: ModelSummary[];
  modelId: string;
  onModelChange: (id: string) => void;
  className?: string;
};

export function ModelSelector({ models, modelId, onModelChange, className }: ModelSelectorProps) {
  const available = models.filter((model) => model.enabled !== false);
  const selected = available.find((model) => model.id === modelId);
  const selectedName = selected?.name || selected?.model || "选择模型";

  return (
    <div className={cn("flex min-w-0 shrink items-center", className)}>
      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <button type="button" aria-label={`选择模型：${selectedName}`}
            className="flex h-9 min-w-0 max-w-44 items-center gap-1.5 rounded-full border bg-background px-3 text-xs text-muted-foreground outline-none hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring">
            <span className="truncate">{selectedName}</span>
            <ChevronDown className="size-3.5 shrink-0" />
          </button>
        </DropdownMenuTrigger>
        <DropdownMenuContent side="top" align="start" sideOffset={8}
          className="w-[min(320px,calc(100vw-24px))] rounded-xl border-slate-200 bg-white p-1.5 shadow-[0_12px_36px_rgba(15,23,42,0.14)]">
          <DropdownMenuLabel className="px-2.5 pb-2 pt-1.5 text-xs font-medium text-slate-500">选择模型</DropdownMenuLabel>
          {available.length === 0 ? (
            <div className="px-2.5 pb-3 text-sm text-slate-500">暂无可用模型，请先在模型设置中添加。</div>
          ) : (
            <MenuPrimitive.RadioGroup value={modelId} onValueChange={onModelChange}>
              {available.map((model) => {
                const name = model.name || model.model;
                const details = [model.provider, model.model !== name ? model.model : ""].filter(Boolean).join(" · ");
                return (
                  <MenuPrimitive.RadioItem key={model.id} value={model.id} textValue={name}
                    className="group flex w-full cursor-default items-center gap-3 rounded-lg px-2.5 py-2.5 text-left outline-none select-none data-[highlighted]:bg-slate-100 data-[state=checked]:bg-slate-50 data-[state=checked]:data-[highlighted]:bg-slate-100">
                    <span className="grid size-9 shrink-0 place-items-center rounded-lg bg-slate-100 text-slate-600 group-data-[state=checked]:bg-[#e3f2ee] group-data-[state=checked]:text-[#257565]">
                      <Cpu className="size-4" />
                    </span>
                    <span className="min-w-0 flex-1">
                      <span className="block truncate text-[13px] font-medium text-slate-800">{name}</span>
                      {details && <span className="mt-0.5 block truncate text-xs text-slate-500">{details}</span>}
                    </span>
                    <MenuPrimitive.ItemIndicator><Check className="size-4 shrink-0 text-[#257565]" /></MenuPrimitive.ItemIndicator>
                  </MenuPrimitive.RadioItem>
                );
              })}
            </MenuPrimitive.RadioGroup>
          )}
        </DropdownMenuContent>
      </DropdownMenu>
    </div>
  );
}
