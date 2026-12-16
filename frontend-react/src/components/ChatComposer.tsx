import { useMemo, useRef, useState } from "react";
import {
  AtSign,
  Bot,
  Brain,
  Check,
  ChevronsUpDown,
  Cpu,
  FileText,
  Library,
  LoaderCircle,
  Paperclip,
  Send,
  ShieldCheck,
  Slash,
  Wrench,
  X,
} from "lucide-react";
import {
  PromptInput,
  PromptInputBody,
  PromptInputButton,
  PromptInputCommand,
  PromptInputCommandEmpty,
  PromptInputCommandGroup,
  PromptInputCommandItem,
  PromptInputCommandList,
  PromptInputFooter,
  PromptInputHeader,
  PromptInputSubmit,
  PromptInputTextarea,
} from "@/components/ai-elements/prompt-input";
import { ModelSelector } from "@/components/ai-elements/model-selector";
import { Badge } from "@/components/ui/badge";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import {
  type AgentSummary,
  type AttachmentSummary,
  type ModelSummary,
  type SkillSummary,
  type ToolSummary,
} from "@/utils/api";

type ComposerStatus = "ready" | "submitted" | "streaming" | "error";

type Props = {
  value: string;
  onChange: (value: string) => void;
  onSubmit: () => void;
  onStop: () => void;
  status: ComposerStatus;
  models: ModelSummary[];
  modelId: string;
  onModelChange: (id: string) => void;
  agents: AgentSummary[];
  agentId: string;
  onAgentChange: (id: string) => void;
  tools: ToolSummary[];
  skills: SkillSummary[];
  permissionMode: string;
  onPermissionModeChange: (mode: string) => void;
  reasoningEffort: string;
  onReasoningEffortChange: (effort: string) => void;
  attachments: AttachmentSummary[];
  uploading: boolean;
  onUpload: (files: File[]) => void;
  onRemoveAttachment: (fileId: string) => void;
};

type MentionOption = {
  key: string;
  label: string;
  detail: string;
  kind: "model" | "agent" | "tool" | "skill";
  value: string;
  icon: typeof Cpu;
};

const permissionModes = [
  { value: "REQUEST_APPROVAL", label: "每次询问", hint: "每个工具调用前都确认" },
  { value: "RISKY_ONLY", label: "仅高风险", hint: "只确认可能修改数据或环境的工具" },
  { value: "FULL_ACCESS", label: "完全访问", hint: "自动执行允许的工具" },
] as const;

const reasoningEfforts = [
  { value: "default", label: "默认" },
  { value: "none", label: "无" },
  { value: "minimal", label: "极低" },
  { value: "low", label: "低" },
  { value: "medium", label: "中" },
  { value: "high", label: "高" },
  { value: "xhigh", label: "极高" },
  { value: "max", label: "最高" },
] as const;

function ReasoningSelector({ value, onChange }: { value: string; onChange: (value: string) => void }) {
  const selected = reasoningEfforts.find((effort) => effort.value === value) || reasoningEfforts[0];
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <button type="button" aria-label={`推理强度：${selected.label}`}
          className="flex h-8 items-center gap-1.5 rounded-lg px-2 text-xs text-slate-600 outline-none hover:bg-slate-100 focus-visible:ring-2 focus-visible:ring-ring">
          <Brain className="size-3.5 shrink-0 text-slate-400" />
          <span>推理：{selected.label}</span>
          <ChevronsUpDown className="size-3 shrink-0 text-slate-400" />
        </button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="start" className="w-56 p-1.5">
        <DropdownMenuLabel className="text-xs font-normal text-muted-foreground">
          推理强度（请按模型支持的档位选择）
        </DropdownMenuLabel>
        {reasoningEfforts.map((effort) => (
          <DropdownMenuItem key={effort.value} onSelect={() => onChange(effort.value)}>
            <span className="flex-1">{effort.label}{effort.value === "default" ? "" : `（${effort.value}）`}</span>
            {effort.value === selected.value ? <Check className="size-4" /> : null}
          </DropdownMenuItem>
        ))}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}

const slashCommands = [
  ["plan", "制定执行计划", "请先分析当前任务，并制定一份可执行计划：\n\n"],
  ["review", "检查当前改动", "请检查当前工作区的改动，指出问题并给出修复建议。\n\n"],
  ["explain", "解释当前项目", "请解释当前项目的结构、入口和主要数据流。\n\n"],
] as const;

function PermissionSelector({ value, onChange }: { value: string; onChange: (value: string) => void }) {
  const selected = permissionModes.find((mode) => mode.value === value) || permissionModes[0];
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <button
          type="button"
          aria-label="工具权限"
          className="flex h-8 max-w-40 items-center gap-1.5 rounded-lg px-2 text-xs text-slate-600 outline-none hover:bg-slate-100 focus-visible:ring-2 focus-visible:ring-ring"
        >
          <ShieldCheck className="size-3.5 shrink-0 text-slate-400" />
          <span className="truncate">{selected.label}</span>
          <ChevronsUpDown className="ml-auto size-3 shrink-0 text-slate-400" />
        </button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="start" className="w-64 p-1.5">
        <DropdownMenuLabel className="text-xs font-normal text-muted-foreground">工具权限</DropdownMenuLabel>
        {permissionModes.map((mode) => (
          <DropdownMenuItem
            key={mode.value}
            className="items-start gap-2 py-2"
            onSelect={() => onChange(mode.value)}
          >
            <div className="min-w-0 flex-1">
              <div className="text-sm text-foreground">{mode.label}</div>
              <div className="mt-0.5 text-[11px] leading-4 text-muted-foreground">{mode.hint}</div>
            </div>
            {mode.value === selected.value ? <Check className="mt-0.5 size-4 shrink-0" /> : null}
          </DropdownMenuItem>
        ))}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}

function formatBytes(bytes: number) {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
}

export function ChatComposer({
  value,
  onChange,
  onSubmit,
  onStop,
  status,
  models,
  modelId,
  onModelChange,
  agents,
  agentId,
  onAgentChange,
  tools,
  skills,
  permissionMode,
  onPermissionModeChange,
  reasoningEffort,
  onReasoningEffortChange,
  attachments,
  uploading,
  onUpload,
  onRemoveAttachment,
}: Props) {
  const textareaRef = useRef<HTMLTextAreaElement>(null);
  const fileRef = useRef<HTMLInputElement>(null);
  const [mention, setMention] = useState<{ query: string; start: number; end: number } | null>(null);
  const busy = status === "submitted" || status === "streaming";

  const slashQuery =
    value.startsWith("/") && !/\s/.test(value) ? value.slice(1).toLowerCase() : null;

  const mentionOptions = useMemo<MentionOption[]>(() => {
    if (!mention) return [];
    const query = mention.query.toLowerCase();
    return [
      ...models.map((item) => ({
        key: `model-${item.id}`,
        label: item.name || item.model,
        detail: "模型",
        kind: "model" as const,
        value: item.id,
        icon: Cpu,
      })),
      ...agents.map((item) => ({
        key: `agent-${item.id}`,
        label: item.name,
        detail: item.mode || "Agent",
        kind: "agent" as const,
        value: item.id,
        icon: Bot,
      })),
      ...tools.map((item) => ({
        key: `tool-${item.name}`,
        label: item.name,
        detail: item.description || "工具",
        kind: "tool" as const,
        value: item.name,
        icon: Wrench,
      })),
      ...skills.map((item) => ({
        key: `skill-${item.id}`,
        label: item.name || item.id,
        detail: item.description || "Skill",
        kind: "skill" as const,
        value: item.id,
        icon: Library,
      })),
    ].filter((item) => `${item.label} ${item.value} ${item.detail}`.toLowerCase().includes(query)).slice(0, 12);
  }, [agents, mention, models, skills, tools]);

  function updateMention(nextValue: string, cursor: number) {
    const match = /(?:^|\s)@([^\s@]*)$/.exec(nextValue.slice(0, cursor));
    if (!match) {
      setMention(null);
      return;
    }
    const at = match.index + match[0].lastIndexOf("@");
    setMention({ query: match[1], start: at, end: cursor });
  }

  function chooseMention(option: MentionOption) {
    if (!mention) return;
    const before = value.slice(0, mention.start);
    const after = value.slice(mention.end);
    if (option.kind === "model") {
      onModelChange(option.value);
      onChange(`${before}${after}`);
    } else if (option.kind === "agent") {
      onAgentChange(option.value);
      onChange(`${before}${after}`);
    } else {
      onChange(`${before}@${option.kind}:${option.value} ${after}`);
    }
    setMention(null);
    requestAnimationFrame(() => textareaRef.current?.focus());
  }

  function applySlash(insert: string) {
    onChange(insert);
    requestAnimationFrame(() => textareaRef.current?.focus());
  }

  function submit() {
    if (busy || !value.trim()) return;
    onSubmit();
  }

  function handleKeyDown(event: React.KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === "Escape") {
      setMention(null);
      onChange(mention ? value.replace(/@[^\s@]*$/, "") : value);
      return;
    }
    if (event.key === "Enter" && !event.shiftKey) {
      event.preventDefault();
      if (mention && mentionOptions[0]) chooseMention(mentionOptions[0]);
      else if (slashQuery != null) {
        const command = slashCommands.find(([key, label]) =>
          `${key} ${label}`.toLowerCase().includes(slashQuery));
        if (command) applySlash(command[2]);
      }
      else submit();
    }
  }

  return (
    <div className="relative mx-auto w-full max-w-[820px] px-4 pb-4">
      {slashQuery != null ? (
        <PromptInputCommand className="absolute bottom-[calc(100%-4px)] left-4 right-4 z-20 max-h-80 border shadow-lg">
          <PromptInputCommandList>
            <PromptInputCommandGroup heading="快捷指令">
              {slashCommands
                .filter(([key, label]) => `${key} ${label}`.toLowerCase().includes(slashQuery))
                .map(([key, label, insert]) => (
                  <PromptInputCommandItem key={key} value={`${key}-${label}`} onSelect={() => applySlash(insert)}>
                    <span className="text-muted-foreground">/{key}</span>
                    {label}
                  </PromptInputCommandItem>
                ))}
            </PromptInputCommandGroup>
            {skills.filter((item) => `${item.name} ${item.description}`.toLowerCase().includes(slashQuery)).length ? (
              <PromptInputCommandGroup heading="Skills">
                {skills.filter((item) => `${item.name} ${item.description}`.toLowerCase().includes(slashQuery)).map((item) => (
                  <PromptInputCommandItem
                    key={`skill-${item.id}`}
                    value={`skill-${item.id}-${item.name}`}
                    onSelect={() => applySlash(`请使用技能 @skill:${item.id} 完成任务：\n\n`)}
                  >
                    <Library />
                    {item.name}
                  </PromptInputCommandItem>
                ))}
              </PromptInputCommandGroup>
            ) : null}
            {tools.filter((item) => `${item.name} ${item.description}`.toLowerCase().includes(slashQuery)).length ? (
              <PromptInputCommandGroup heading="工具">
                {tools.filter((item) => `${item.name} ${item.description}`.toLowerCase().includes(slashQuery)).map((item) => (
                  <PromptInputCommandItem
                    key={`tool-${item.name}`}
                    value={`tool-${item.name}`}
                    onSelect={() => applySlash(`请使用工具 @tool:${item.name} 完成任务：\n\n`)}
                  >
                    <Wrench />
                    {item.name}
                  </PromptInputCommandItem>
                ))}
              </PromptInputCommandGroup>
            ) : null}
            <PromptInputCommandEmpty>没有匹配项</PromptInputCommandEmpty>
          </PromptInputCommandList>
        </PromptInputCommand>
      ) : null}

      {mention ? (
        <PromptInputCommand className="absolute bottom-[calc(100%-4px)] left-4 right-4 z-20 max-h-80 border shadow-lg">
          <PromptInputCommandList>
            <PromptInputCommandGroup heading="引用内容">
              {mentionOptions.map((option) => {
                const Icon = option.icon;
                return (
                  <PromptInputCommandItem
                    key={option.key}
                    value={`${option.label}-${option.detail}`}
                    onSelect={() => chooseMention(option)}
                  >
                    <Icon />
                    <span>{option.label}</span>
                    <span className="ml-auto text-xs text-muted-foreground">{option.detail}</span>
                  </PromptInputCommandItem>
                );
              })}
            </PromptInputCommandGroup>
            <PromptInputCommandEmpty>没有匹配项</PromptInputCommandEmpty>
          </PromptInputCommandList>
        </PromptInputCommand>
      ) : null}

      <PromptInput
        onSubmit={() => {
          if (mention && mentionOptions[0]) {
            chooseMention(mentionOptions[0]);
            return;
          }
          submit();
        }}
      >
        {attachments.length > 0 ? (
          <PromptInputHeader>
            {attachments.map((file) => (
              <Badge key={file.fileId} variant="secondary" className="gap-1.5 font-normal">
                <FileText />
                <span className="max-w-48 truncate">{file.name}</span>
                <span>{formatBytes(file.size)}</span>
                <button type="button" aria-label={`移除 ${file.name}`} onClick={() => onRemoveAttachment(file.fileId)}>
                  <X />
                </button>
              </Badge>
            ))}
          </PromptInputHeader>
        ) : null}
        <PromptInputBody>
          <PromptInputTextarea
            ref={textareaRef}
            value={value}
            rows={3}
            className="min-h-20"
            placeholder="描述你想完成的任务…  输入 / 使用指令，@ 引用模型、工具或 Skill"
            onChange={(event) => {
              onChange(event.target.value);
              updateMention(event.target.value, event.target.selectionStart);
            }}
            onClick={(event) => updateMention(value, event.currentTarget.selectionStart)}
            onKeyDown={handleKeyDown}
          />
        </PromptInputBody>
        <PromptInputFooter className="flex-wrap">
          <input
            ref={fileRef}
            className="hidden"
            type="file"
            multiple
            onChange={(event) => {
              const files = Array.from(event.target.files || []);
              if (files.length) onUpload(files);
              event.target.value = "";
            }}
          />
          <PromptInputButton
            title="上传附件"
            type="button"
            disabled={uploading}
            onClick={() => fileRef.current?.click()}
          >
            {uploading ? <LoaderCircle className="size-4 animate-spin" /> : <Paperclip className="size-4" />}
          </PromptInputButton>
          <PromptInputButton
            title="快捷指令"
            type="button"
            onClick={() => { onChange("/"); requestAnimationFrame(() => textareaRef.current?.focus()); }}
          >
            <Slash className="size-4" />
          </PromptInputButton>
          <PromptInputButton
            title="引用内容"
            type="button"
            onClick={() => {
              const next = `${value}@`;
              onChange(next);
              setMention({ query: "", start: value.length, end: next.length });
              requestAnimationFrame(() => textareaRef.current?.focus());
            }}
          >
            <AtSign className="size-4" />
          </PromptInputButton>

          <ModelSelector
            models={models}
            modelId={modelId}
            onModelChange={onModelChange}
            agents={agents}
            agentId={agentId}
            onAgentChange={onAgentChange}
            className="ml-1"
          />
          <ReasoningSelector value={reasoningEffort} onChange={onReasoningEffortChange} />
          <PermissionSelector value={permissionMode} onChange={onPermissionModeChange} />
          <div className="ml-auto flex items-center gap-2">
            <span className="hidden text-[11px] text-slate-400 sm:block">Enter 发送 · Shift+Enter 换行</span>
            <PromptInputSubmit
              status={status}
              disabled={!value.trim() && !busy}
              onStop={onStop}
            >
              {busy ? null : <Send className="size-4" />}
            </PromptInputSubmit>
          </div>
        </PromptInputFooter>
      </PromptInput>
    </div>
  );
}
