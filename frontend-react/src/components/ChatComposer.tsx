import { useMemo, useRef, useState } from "react";
import {
  AtSign,
  ArrowUp,
  Bot,
  Check,
  ChevronDown,
  Cpu,
  FileText,
  Library,
  LoaderCircle,
  Paperclip,
  Plus,
  ShieldCheck,
  Slash,
  Wrench,
  X,
} from "lucide-react";
import {
  PromptInput,
  PromptInputActionMenu,
  PromptInputActionMenuContent,
  PromptInputActionMenuItem,
  PromptInputActionMenuTrigger,
  PromptInputBody,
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
import type { AgentMode } from "@/utils/agent-mode";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuSub,
  DropdownMenuSubContent,
  DropdownMenuSubTrigger,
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
  mode: AgentMode;
  onModeChange: (mode: AgentMode) => void;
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

const agentModes: Array<{ value: AgentMode; label: string; hint: string }> = [
  { value: "chat", label: "Ask", hint: "回答问题；需要时可调用工具" },
  { value: "planning", label: "Plan", hint: "只读分析并制定方案" },
  { value: "execution", label: "Build", hint: "执行任务，工具操作遵循权限设置" },
];

function ModeSelector({ value, onChange, disabled }: { value: AgentMode; onChange: (value: AgentMode) => void; disabled: boolean }) {
  const selected = agentModes.find((mode) => mode.value === value) || agentModes[0];
  return <DropdownMenu>
    <DropdownMenuTrigger asChild><button type="button" disabled={disabled} aria-label={`工作模式：${selected.label}`}
      className="flex h-9 shrink-0 items-center gap-1.5 rounded-full border bg-background px-3 text-xs text-muted-foreground outline-none hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-60">
      {selected.label}<ChevronDown className="size-3.5" />
    </button></DropdownMenuTrigger>
    <DropdownMenuContent side="top" align="start" className="w-64 rounded-xl p-1.5">
      <DropdownMenuLabel className="text-xs font-normal text-muted-foreground">工作模式</DropdownMenuLabel>
      {agentModes.map((mode) => <DropdownMenuItem key={mode.value} className="items-start gap-2 py-2" onSelect={() => onChange(mode.value)}>
        <div className="min-w-0 flex-1"><div>{mode.label}</div><div className="mt-0.5 text-xs text-muted-foreground">{mode.hint}</div></div>
        {mode.value === value && <Check className="mt-0.5 size-4" />}
      </DropdownMenuItem>)}
    </DropdownMenuContent>
  </DropdownMenu>;
}

function ReasoningSelector({ value, onChange }: { value: string; onChange: (value: string) => void }) {
  const selected = reasoningEfforts.find((effort) => effort.value === value) || reasoningEfforts[0];
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <button type="button" aria-label={`推理强度：${selected.label}`}
          className="flex h-9 shrink-0 items-center gap-1.5 rounded-full border bg-background px-3 text-xs text-muted-foreground outline-none hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring">
          <span>推理 {selected.label}</span>
          <ChevronDown className="size-3.5 shrink-0" />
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
  mode,
  onModeChange,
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
  const slashDraft = useRef<string | null>(null);
  const [mention, setMention] = useState<{ query: string; start: number; end: number } | null>(null);
  const busy = status === "submitted" || status === "streaming";
  const selectedModel = models.find((item) => item.id === modelId);
  const visionUnavailable = attachments.some((file) => file.contentType?.startsWith("image/"))
    && selectedModel?.supportsVision === false;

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

  function applySlash(insert: string, key?: string) {
    if (busy && key === "plan") return;
    if (key === "plan") onModeChange("planning");
    onChange(`${insert}${slashDraft.current || ""}`);
    slashDraft.current = null;
    requestAnimationFrame(() => textareaRef.current?.focus());
  }

  function submit() {
    if (busy || uploading || visionUnavailable || (!value.trim() && !attachments.length)) return;
    onSubmit();
  }

  function handleKeyDown(event: React.KeyboardEvent<HTMLTextAreaElement>) {
    if (event.nativeEvent.isComposing || event.nativeEvent.keyCode === 229) return;
    if (event.key === "Escape") {
      if (slashQuery != null && slashDraft.current != null) {
        onChange(slashDraft.current);
        slashDraft.current = null;
        return;
      }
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
        if (command) applySlash(command[2], command[0]);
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
                  <PromptInputCommandItem key={key} value={`${key}-${label}`} onSelect={() => applySlash(insert, key)}>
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
        onDroppedFiles={(files) => { if (!uploading && !busy) onUpload(files); }}
        className="[&_[data-slot=input-group]]:rounded-[1.5rem] [&_[data-slot=input-group]]:border-transparent [&_[data-slot=input-group]]:bg-[#f0f0f0] [&_[data-slot=input-group]]:shadow-none [&_[data-slot=input-group]]:has-[[data-slot=input-group-control]:focus-visible]:border-border [&_[data-slot=input-group]]:has-[[data-slot=input-group-control]:focus-visible]:ring-2 [&_[data-slot=input-group]]:has-[[data-slot=input-group-control]:focus-visible]:ring-ring/20"
        onSubmit={() => {
          if (mention && mentionOptions[0]) {
            chooseMention(mentionOptions[0]);
            return;
          }
          submit();
        }}
      >
        {attachments.length > 0 ? (
          <PromptInputHeader className="gap-1.5 px-4 pt-4">
            {attachments.map((file) => (
              <Badge key={file.fileId} variant="secondary" className="gap-1.5 font-normal">
                {file.contentType?.startsWith("image/") ? <img src={`/api/v1/attachments/${encodeURIComponent(file.fileId)}`} alt="" className="size-7 rounded object-cover" /> : <FileText />}
                <span className="max-w-48 truncate">{file.name}</span>
                <span>{formatBytes(file.size)}</span>
                <button type="button" aria-label={`移除 ${file.name}`} onClick={() => onRemoveAttachment(file.fileId)}>
                  <X />
                </button>
              </Badge>
            ))}
            {visionUnavailable && <span role="alert" className="w-full text-xs text-amber-700">当前模型未启用视觉能力，请选择支持图片的模型。</span>}
          </PromptInputHeader>
        ) : null}
        <PromptInputBody>
          <PromptInputTextarea
            ref={textareaRef}
            value={value}
            rows={2}
            className="min-h-20 px-5 pt-4 pb-2 text-sm placeholder:text-muted-foreground"
            placeholder="描述你想完成的任务…"
            onChange={(event) => {
              if (!event.target.value.startsWith("/")) slashDraft.current = null;
              onChange(event.target.value);
              updateMention(event.target.value, event.target.selectionStart);
            }}
            onClick={(event) => updateMention(value, event.currentTarget.selectionStart)}
            onKeyDown={handleKeyDown}
            onPaste={(event) => {
              const files = Array.from(event.clipboardData.files);
              if (files.length) { event.preventDefault(); if (!uploading && !busy) onUpload(files); }
            }}
          />
        </PromptInputBody>
        <PromptInputFooter className="flex-wrap gap-2 px-3 pb-3 pt-1">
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
          <PromptInputActionMenu>
            <PromptInputActionMenuTrigger
              aria-label={permissionMode === "FULL_ACCESS" ? "添加内容与设置，当前权限为完全访问" : "添加内容与设置"}
              title={permissionMode === "FULL_ACCESS" ? "添加内容与设置（完全访问）" : "添加内容与设置"}
              className="relative size-9 shrink-0 rounded-full border border-border bg-background p-0 text-muted-foreground hover:bg-background hover:text-foreground">
              {uploading ? <LoaderCircle className="size-4 animate-spin" /> : <Plus className="size-4" />}
              {permissionMode === "FULL_ACCESS" ? <span aria-hidden="true" className="absolute right-0 top-0 size-2.5 rounded-full bg-amber-500 ring-2 ring-background" /> : null}
            </PromptInputActionMenuTrigger>
            <PromptInputActionMenuContent side="top" align="start" className="w-60 rounded-xl p-1.5">
              <PromptInputActionMenuItem disabled={uploading || busy} onSelect={() => fileRef.current?.click()}>
                <Paperclip />上传图片或文本
              </PromptInputActionMenuItem>
              <PromptInputActionMenuItem onSelect={() => { slashDraft.current = value; onChange("/"); requestAnimationFrame(() => textareaRef.current?.focus()); }}>
                <Slash />快捷指令 <span className="ml-auto text-xs text-muted-foreground">/</span>
              </PromptInputActionMenuItem>
              <PromptInputActionMenuItem onSelect={() => {
                const next = `${value}${value && !/\s$/.test(value) ? " " : ""}@`;
                onChange(next);
                setMention({ query: "", start: next.length - 1, end: next.length });
                requestAnimationFrame(() => textareaRef.current?.focus());
              }}>
                <AtSign />引用内容 <span className="ml-auto text-xs text-muted-foreground">@</span>
              </PromptInputActionMenuItem>
              <DropdownMenuSeparator />
              {agents.length > 0 ? (
                <DropdownMenuSub>
                  <DropdownMenuSubTrigger><Bot /><span className="flex-1">Agent</span><span className="max-w-24 truncate text-xs text-muted-foreground">{agents.find((agent) => agent.id === agentId)?.name || "默认"}</span></DropdownMenuSubTrigger>
                  <DropdownMenuSubContent className="max-h-64 overflow-y-auto rounded-xl p-1.5">
                    {agents.map((agent) => (
                      <DropdownMenuItem key={agent.id} onSelect={() => onAgentChange(agent.id)}>
                        <span className="min-w-0 flex-1 truncate">{agent.name}</span>
                        {agent.id === agentId ? <Check className="size-4" /> : null}
                      </DropdownMenuItem>
                    ))}
                  </DropdownMenuSubContent>
                </DropdownMenuSub>
              ) : null}
              <DropdownMenuSub>
                <DropdownMenuSubTrigger><ShieldCheck /><span className="flex-1">工具权限</span><span className="text-xs text-muted-foreground">{permissionModes.find((mode) => mode.value === permissionMode)?.label || "每次询问"}</span></DropdownMenuSubTrigger>
                <DropdownMenuSubContent className="w-64 rounded-xl p-1.5">
                  {permissionModes.map((mode) => (
                    <DropdownMenuItem key={mode.value} className="items-start gap-2 py-2" onSelect={() => onPermissionModeChange(mode.value)}>
                      <div className="min-w-0 flex-1"><div>{mode.label}</div><div className="mt-0.5 text-xs text-muted-foreground">{mode.hint}</div></div>
                      {mode.value === permissionMode ? <Check className="mt-0.5 size-4 shrink-0" /> : null}
                    </DropdownMenuItem>
                  ))}
                </DropdownMenuSubContent>
              </DropdownMenuSub>
            </PromptInputActionMenuContent>
          </PromptInputActionMenu>

          <ModeSelector value={mode} onChange={onModeChange} disabled={busy} />

          {permissionMode === "FULL_ACCESS" ? <span className="hidden text-xs text-amber-700 sm:inline">完全访问</span> : null}

          <div className="ml-auto flex min-w-0 items-center gap-2">
            <ModelSelector models={models} modelId={modelId} onModelChange={onModelChange} />
            <ReasoningSelector value={reasoningEffort} onChange={onReasoningEffortChange} />
            <PromptInputSubmit
              status={status}
              aria-label={busy ? "停止生成" : "发送消息"}
              title={busy ? "停止生成" : "发送消息"}
              className="size-9 shrink-0 rounded-full bg-foreground text-background hover:bg-foreground/90 disabled:bg-[#808080] disabled:text-white disabled:opacity-100"
              disabled={!busy && (uploading || visionUnavailable || (!value.trim() && !attachments.length))}
              onStop={onStop}
            >
              {busy ? null : <ArrowUp className="size-4" />}
            </PromptInputSubmit>
          </div>
        </PromptInputFooter>
      </PromptInput>
    </div>
  );
}
