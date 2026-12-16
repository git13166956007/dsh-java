import {
  PromptInputSelect,
  PromptInputSelectContent,
  PromptInputSelectItem,
  PromptInputSelectTrigger,
  PromptInputSelectValue,
} from "@/components/ai-elements/prompt-input";
import { cn } from "@/lib/utils";
import type { ModelSummary } from "@/utils/api";

export type ModelSelectorProps = {
  models: ModelSummary[];
  modelId: string;
  onModelChange: (id: string) => void;
  className?: string;
};

/**
 * Model picker composed from PromptInputSelect.
 */
export function ModelSelector({
  models,
  modelId,
  onModelChange,
  className,
}: ModelSelectorProps) {
  return (
    <div className={cn("flex min-w-0 shrink items-center", className)}>
      <PromptInputSelect value={modelId} onValueChange={onModelChange}>
        <PromptInputSelectTrigger size="sm" aria-label="选择模型" className="data-[size=sm]:h-9 max-w-44 min-w-0 gap-1.5 rounded-full border border-border bg-background px-3 text-xs font-normal text-muted-foreground hover:bg-background hover:text-foreground">
          <PromptInputSelectValue placeholder="默认模型" />
        </PromptInputSelectTrigger>
        <PromptInputSelectContent align="start">
          {models.filter((model) => model.enabled !== false).map((model) => (
            <PromptInputSelectItem key={model.id} value={model.id}>
              {model.name || model.model}
            </PromptInputSelectItem>
          ))}
        </PromptInputSelectContent>
      </PromptInputSelect>
    </div>
  );
}
