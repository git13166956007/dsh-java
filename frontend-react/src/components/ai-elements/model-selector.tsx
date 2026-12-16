import { Bot, Cpu } from "lucide-react";
import {
  PromptInputSelect,
  PromptInputSelectContent,
  PromptInputSelectItem,
  PromptInputSelectTrigger,
  PromptInputSelectValue,
} from "@/components/ai-elements/prompt-input";
import { cn } from "@/lib/utils";
import type { AgentSummary, ModelSummary } from "@/utils/api";

export type ModelSelectorProps = {
  models: ModelSummary[];
  modelId: string;
  onModelChange: (id: string) => void;
  agents?: AgentSummary[];
  agentId?: string;
  onAgentChange?: (id: string) => void;
  className?: string;
};

/**
 * Minimal model picker composed from PromptInputSelect. Agent selection uses the same
 * primitive so both controls share the AI Elements menu behavior.
 */
export function ModelSelector({
  models,
  modelId,
  onModelChange,
  agents = [],
  agentId = "",
  onAgentChange,
  className,
}: ModelSelectorProps) {
  return (
    <div className={cn("flex items-center gap-1", className)}>
      <PromptInputSelect value={modelId} onValueChange={onModelChange}>
        <PromptInputSelectTrigger aria-label="选择模型" className="h-8 max-w-44 gap-1.5 px-2 text-xs">
          <Cpu className="size-3.5 shrink-0" />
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
      {agents.length > 0 && onAgentChange ? (
        <PromptInputSelect value={agentId} onValueChange={onAgentChange}>
          <PromptInputSelectTrigger aria-label="选择 Agent" className="h-8 max-w-40 gap-1.5 px-2 text-xs">
            <Bot className="size-3.5 shrink-0" />
            <PromptInputSelectValue placeholder="默认 Agent" />
          </PromptInputSelectTrigger>
          <PromptInputSelectContent align="start">
            {agents.map((agent) => (
              <PromptInputSelectItem key={agent.id} value={agent.id}>
                {agent.name}
              </PromptInputSelectItem>
            ))}
          </PromptInputSelectContent>
        </PromptInputSelect>
      ) : null}
    </div>
  );
}
