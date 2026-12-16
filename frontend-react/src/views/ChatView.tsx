import { Fragment, useCallback, useEffect, useRef, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { Check, Copy, Sparkles, TerminalIcon } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
  Item,
  ItemActions,
  ItemContent,
  ItemDescription,
  ItemMedia,
  ItemTitle,
} from "@/components/ui/item";
import { ChatComposer } from "@/components/ChatComposer";
import { TodoChecklist } from "@/components/TodoChecklist";
import {
  Conversation,
  ConversationContent,
  ConversationScrollButton,
} from "@/components/ai-elements/conversation";
import {
  Message,
  MessageAction,
  MessageActions,
  MessageContent,
  MessageResponse,
} from "@/components/ai-elements/message";
import {
  ChainOfThought,
  ChainOfThoughtContent,
  ChainOfThoughtHeader,
  ChainOfThoughtStep,
} from "@/components/ai-elements/chain-of-thought";
import {
  api,
  type AgentSummary,
  type AttachmentSummary,
  type ConversationTodo,
  type ModelSummary,
  type RunEventRecord,
  type RunSummary,
  type SkillSummary,
  type ToolSummary,
} from "@/utils/api";
import { formatElapsed, matchReasoningTimings, matchRunTimings, matchToolTimings, timestamp } from "@/utils/run-timing";
import { Suggestion, Suggestions } from "@/components/ai-elements/suggestion";

type ChatStatus = "ready" | "submitted" | "streaming" | "error";

type ChatMessage = {
  id: string;
  role: "user" | "assistant";
  content: string;
  error?: boolean;
  steps?: ProcessStep[];
  startedAt?: number;
  completedAt?: number;
  runId?: string;
  running?: boolean;
};

type ProcessStep = {
  id: string;
  kind: "reasoning" | "progress" | "tool";
  label: string;
  description?: string;
  arguments?: any;
  result?: string | null;
  denied?: boolean;
  startedAt?: number;
  completedAt?: number;
  streaming?: boolean;
};

type PendingTurnText = {
  messageId: string;
  text: string;
  reasoningId: string | null;
  hadToolCall: boolean;
};

function completeToolStep(steps: ProcessStep[] | undefined, data: { name?: string; result?: string | null }): ProcessStep[] {
  const result = [...(steps || [])];
  const index = result.findLastIndex((step) => step.kind === "tool" && step.result == null
    && (data?.name == null || step.label === data.name));
  if (index >= 0) result[index] = { ...result[index], result: data?.result ?? "", completedAt: Date.now() };
  return result;
}

function stopReasoning(steps: ProcessStep[] | undefined): ProcessStep[] {
  const result = [...(steps || [])];
  const last = result[result.length - 1];
  if (last?.kind === "reasoning" && last.streaming) result[result.length - 1] = { ...last, streaming: false };
  return result;
}

function parseToolEvent(payload: string) {
  const separator = payload.indexOf(" ");
  if (separator < 0) return { name: payload || "tool", details: "" };
  return {
    name: payload.slice(0, separator) || "tool",
    details: payload.slice(separator + 1),
  };
}

function projectRunEvents(events: RunEventRecord[], messageId: string): ChatMessage {
  const steps: ProcessStep[] = [];
  let content = "";
  let pendingText = "";
  let pendingReasoning = "";
  let reasoningStartedAt: number | undefined;
  let reasoningCompletedAt: number | undefined;
  let turn = 0;
  let reasoningSequence = 0;
  let pendingApprovalCall: { id: string; name: string; arguments: unknown } | null = null;

  const settleReasoning = (complete = true) => {
    if (!pendingReasoning) return;
    reasoningSequence += 1;
    steps.push({
      id: `restored-reasoning-${reasoningSequence}`,
      kind: "reasoning",
      label: "推理内容",
      description: pendingReasoning,
      startedAt: reasoningStartedAt,
      completedAt: reasoningCompletedAt,
      streaming: !complete,
    });
    pendingReasoning = "";
    reasoningStartedAt = undefined;
    reasoningCompletedAt = undefined;
  };
  const settleProgress = () => {
    settleReasoning();
    if (!pendingText) return;
    turn += 1;
    steps.push({
      id: `restored-progress-${turn}`,
      kind: "progress",
      label: "模型说明",
      description: pendingText,
    });
    pendingText = "";
  };

  for (const event of events) {
    if (event.type === "reasoning_delta") {
      pendingReasoning += event.payload || "";
      const time = timestamp(event.createdAt);
      reasoningStartedAt ??= time;
      reasoningCompletedAt = time ?? reasoningCompletedAt;
    } else if (event.type === "model_delta") {
      settleReasoning();
      pendingText += event.payload || "";
    } else if (event.type === "model_response") {
      settleReasoning();
    } else if (event.type === "tool_call") {
      settleProgress();
      const tool = parseToolEvent(event.payload || "");
      let argumentsValue: unknown = tool.details;
      try {
        argumentsValue = JSON.parse(tool.details);
      } catch {
      }
      steps.push({
        id: `restored-tool-${event.id}`,
        kind: "tool",
        label: tool.name,
        arguments: argumentsValue,
        result: null,
        startedAt: timestamp(event.createdAt),
      });
    } else if (event.type === "tool_approval_required") {
      const tool = parseToolEvent(event.payload || "");
      let argumentsValue: unknown = tool.details;
      try {
        argumentsValue = JSON.parse(tool.details);
      } catch {
      }
      const pendingIndex = steps.findLastIndex((step) =>
        step.kind === "tool" && step.label === tool.name && step.result == null,
      );
      const pendingStep = pendingIndex >= 0 ? steps[pendingIndex] : null;
      if (pendingIndex >= 0) steps.splice(pendingIndex, 1);
      pendingApprovalCall = {
        id: pendingStep?.id || `approval-${event.id}`,
        name: tool.name,
        arguments: pendingStep?.arguments ?? argumentsValue,
      };
    } else if (event.type === "tool_result") {
      const tool = parseToolEvent(event.payload || "");
      const matching = [...steps].reverse().find((step) =>
        step.kind === "tool" && step.label === tool.name && step.result == null,
      );
      if (matching) {
        matching.result = tool.details;
        matching.completedAt = timestamp(event.createdAt);
      }
      pendingApprovalCall = null;
    } else if (event.type === "tool_approval_granted" && pendingApprovalCall) {
      steps.push({
        id: pendingApprovalCall.id,
        kind: "tool",
        label: pendingApprovalCall.name,
        arguments: pendingApprovalCall.arguments,
        result: null,
        startedAt: timestamp(event.createdAt),
      });
      pendingApprovalCall = null;
    } else if (event.type === "tool_approval_denied" && pendingApprovalCall) {
      steps.push({
        id: pendingApprovalCall.id,
        kind: "tool",
        label: pendingApprovalCall.name,
        arguments: pendingApprovalCall.arguments,
        result: "已拒绝",
        denied: true,
      });
      pendingApprovalCall = null;
    } else if (event.type === "run_completed") {
      settleReasoning();
      if (pendingText) content = pendingText;
      else if (!content && event.payload) content = event.payload;
      pendingText = "";
    }
  }
  settleReasoning(false);
  if (pendingText && !content) content = pendingText;

  return { id: messageId, role: "assistant", content, steps };
}

let messageSequence = 0;

function nextMessageId(prefix: string) {
  messageSequence += 1;
  return `${prefix}-${Date.now()}-${messageSequence}`;
}

function formatToolValue(value: unknown) {
  if (typeof value === "string") return value;
  return JSON.stringify(value ?? {});
}

function CopyMessageAction({ content }: { content: string }) {
  const [state, setState] = useState<"idle" | "copied" | "error">("idle");
  useEffect(() => {
    if (state === "idle") return;
    const timer = window.setTimeout(() => setState("idle"), 2000);
    return () => window.clearTimeout(timer);
  }, [state]);
  const label = state === "copied" ? "已复制" : state === "error" ? "复制失败" : "复制回答";
  return (
    <MessageActions>
      <MessageAction tooltip={label} label={label} onClick={() => {
        if (!navigator.clipboard) { setState("error"); return; }
        void navigator.clipboard.writeText(content).then(() => setState("copied"), () => setState("error"));
      }}>
        {state === "copied" ? <Check /> : <Copy />}
      </MessageAction>
    </MessageActions>
  );
}

export function ApprovalCard({ toolName, argumentsValue, onRespond }: {
  toolName: string;
  argumentsValue: unknown;
  onRespond: (approved: boolean) => void;
}) {
  return (
    <Item variant="outline" className="mb-4 mr-auto w-full gap-4 rounded-2xl">
      <div className="flex min-w-36 flex-1 items-start gap-4">
        <ItemMedia className="pt-0.5">
          <TerminalIcon className="size-4" />
        </ItemMedia>
        <ItemContent className="min-w-0">
          <ItemTitle className="block w-full break-words">
            运行 <code className="break-all">{toolName}</code> 吗？
          </ItemTitle>
          <ItemDescription className="line-clamp-none whitespace-pre-wrap break-all font-mono">
            {formatToolValue(argumentsValue)}
          </ItemDescription>
        </ItemContent>
      </div>
      <ItemActions className="ml-auto shrink-0">
        <Button size="sm" variant="outline" className="rounded-full shadow-none" onClick={() => onRespond(false)}>
          拒绝
        </Button>
        <Button size="sm" className="rounded-full bg-foreground text-background hover:bg-foreground/90" onClick={() => onRespond(true)}>
          允许执行
        </Button>
      </ItemActions>
    </Item>
  );
}

function ToolCallCard({ step, active = false, now }: { step: ProcessStep; active?: boolean; now?: number }) {
  const status = step.denied ? "已拒绝" : active ? "正在调用" : step.result == null ? "等待结果" : "已调用";
  const end = step.completedAt ?? (active ? now : undefined);
  const elapsed = step.startedAt != null && end != null && end >= step.startedAt
    ? formatElapsed(end - step.startedAt) : null;

  return (
    <Item variant="outline" className="my-2 mr-auto w-full items-start gap-4 rounded-2xl">
      <ItemMedia>
        <TerminalIcon className="size-4" />
      </ItemMedia>
      <ItemContent className="min-w-0">
        <ItemTitle className="block w-full break-words">
          {status} <code className="break-all">{step.label}</code>
        </ItemTitle>
        {elapsed ? <span className="text-xs text-muted-foreground">执行耗时 {elapsed}</span> : null}
        <ItemDescription className="line-clamp-none whitespace-pre-wrap break-all font-mono">
          {formatToolValue(step.arguments)}
        </ItemDescription>
        {step.result != null && !step.denied ? (
          <details className="text-sm text-muted-foreground">
            <summary className="cursor-pointer select-none">查看结果</summary>
            <pre className="mt-2 max-h-60 overflow-auto whitespace-pre-wrap break-all font-mono text-xs">{formatToolValue(step.result)}</pre>
          </details>
        ) : null}
      </ItemContent>
    </Item>
  );
}

function ProcessBlock({ message, loading }: { message: ChatMessage; loading: boolean }) {
  const [open, setOpen] = useState(loading);
  const [now, setNow] = useState(() => Date.now());
  const steps = message.steps || [];
  const hasContent = steps.length > 0;

  useEffect(() => {
    if (!loading) setOpen(false);
  }, [loading]);

  useEffect(() => {
    if (!loading || !message.startedAt) return;
    setNow(Date.now());
    const timer = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, [loading, message.startedAt]);

  const elapsed =
    message.startedAt == null
      ? null
      : formatElapsed((message.completedAt ?? now) - message.startedAt);

  return (
    <ChainOfThought open={open} onOpenChange={setOpen}>
      <ChainOfThoughtHeader>
        <span className="flex w-full items-center justify-between gap-3">
          <span>{loading ? "正在处理" : hasContent ? "执行过程" : "处理过程"}</span>
          {elapsed ? <span className="font-mono text-xs tabular-nums">总耗时 {elapsed}</span> : null}
        </span>
      </ChainOfThoughtHeader>
      <ChainOfThoughtContent>
        {loading && !hasContent ? (
          <ChainOfThoughtStep label="连接模型并生成回答" status="active" />
        ) : null}
        {steps.map((step, index) => {
          const active =
            loading &&
            index === steps.length - 1 &&
            (step.kind === "reasoning" ? step.streaming !== false : step.kind !== "tool" || step.result == null);
          if (step.kind !== "tool") {
            const reasoningEnd = active ? now : step.completedAt;
            const reasoningTime = step.kind === "reasoning" && step.startedAt != null && reasoningEnd != null
              ? ` · 推理输出耗时 ${formatElapsed(reasoningEnd - step.startedAt)}` : "";
            return (
              <ChainOfThoughtStep
                key={step.id}
                label={(step.kind === "reasoning"
                  ? active ? "正在推理" : "推理完成"
                  : step.label) + reasoningTime}
                status={active ? "active" : "complete"}
                defaultOpen={active}
              >
                <span className="block whitespace-pre-wrap">{step.description || ""}</span>
              </ChainOfThoughtStep>
            );
          }
          return <ToolCallCard key={step.id} step={step} active={active} now={now} />;
        })}
      </ChainOfThoughtContent>
    </ChainOfThought>
  );
}


function ReplayProcessBlock({ message }: { message: ChatMessage }) {
  const [timedSteps, setTimedSteps] = useState<ProcessStep[] | null>(null);
  const attemptedTiming = useRef(false);
  const steps = timedSteps ?? message.steps ?? [];
  const elapsed = message.startedAt != null && message.completedAt != null && message.completedAt >= message.startedAt
    ? formatElapsed(message.completedAt - message.startedAt) : null;
  if (steps.length === 0 && !elapsed) return null;
  return (
    <ChainOfThought defaultOpen={false} onOpenChange={(open) => {
      if (!open || !message.runId || attemptedTiming.current || !steps.some((step) => (step.kind === "tool" || step.kind === "reasoning") && step.startedAt == null)) return;
      attemptedTiming.current = true;
      void api.runEvents(message.runId).then((events) => {
        const recorded = projectRunEvents(events, message.id).steps || [];
        setTimedSteps(matchReasoningTimings(matchToolTimings(message.steps || [], recorded), recorded));
      }).catch(() => { attemptedTiming.current = false; });
    }}>
      <ChainOfThoughtHeader>
        <span className="flex w-full items-center justify-between gap-3">
          <span>执行过程</span>
          {elapsed ? <span className="font-mono text-xs tabular-nums">总耗时 {elapsed}</span> : null}
        </span>
      </ChainOfThoughtHeader>
      <ChainOfThoughtContent>
        {steps.map((step) =>
          step.kind !== "tool" ? (
            <ChainOfThoughtStep
              key={step.id}
              label={step.kind === "reasoning"
                ? `已完成推理${step.startedAt != null && step.completedAt != null ? ` · 推理输出耗时 ${formatElapsed(step.completedAt - step.startedAt)}` : ""}`
                : step.label}
              status="complete"
            >
              <span className="block whitespace-pre-wrap">{step.description || ""}</span>
            </ChainOfThoughtStep>
          ) : (
            <ToolCallCard key={step.id} step={step} />
          ),
        )}
      </ChainOfThoughtContent>
    </ChainOfThought>
  );
}

export default function ChatView() {
  const [draft, setDraft] = useState("");
  const [apiKey] = useState("");
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [conversationId, setConversationId] = useState<string | null>(null);
  const [status, setStatus] = useState<ChatStatus>("ready");
  const [error, setError] = useState("");
  const [approval, setApproval] = useState<{
    runId: string;
    messageId: string;
    toolName: string;
    arguments?: any;
  } | null>(null);
  const [models, setModels] = useState<ModelSummary[]>([]);
  const [agents, setAgents] = useState<AgentSummary[]>([]);
  const [tools, setTools] = useState<ToolSummary[]>([]);
  const [skills, setSkills] = useState<SkillSummary[]>([]);
  const [modelId, setModelId] = useState("");
  const [agentId, setAgentId] = useState("");
  const [permissionMode, setPermissionMode] = useState("REQUEST_APPROVAL");
  const [reasoningEfforts, setReasoningEfforts] = useState<Record<string, string>>({});
  const reasoningEffort = reasoningEfforts[modelId || "default"] || "default";
  const [attachments, setAttachments] = useState<AttachmentSummary[]>([]);
  const [todos, setTodos] = useState<ConversationTodo[]>([]);
  const [todoError, setTodoError] = useState(false);
  const todoScope = useRef<string | null>(null);
  const todoRequest = useRef(0);
  const [uploading, setUploading] = useState(false);
  const pendingTurnText = useRef<PendingTurnText | null>(null);
  const lastRunId = useRef<string | null>(null);
  const eventCursor = useRef(0);
  const activeRunSubscription = useRef<AbortController | null>(null);
  const activeRunId = useRef<string | null>(null);
  const localStreamActive = useRef(false);
  const lastAssistantMessageId = useRef<string | null>(null);
  const conversationGeneration = useRef(0);
  const activeStream = useRef<AbortController | null>(null);
  const replayedConversationId = useRef<string | null>(null);
  const [searchParams, setSearchParams] = useSearchParams();
  const selectedConversationId = searchParams.get("conversationId");

  const refreshTodos = useCallback(async (id: string) => {
    if (todoScope.current !== id) return;
    const request = ++todoRequest.current;
    try {
      const items = await api.conversationTodos(id);
      if (todoScope.current === id && request === todoRequest.current) {
        setTodos(items);
        setTodoError(false);
      }
    } catch {
      if (todoScope.current === id && request === todoRequest.current) setTodoError(true);
    }
  }, []);

  useEffect(() => {
    todoScope.current = conversationId;
    todoRequest.current += 1;
    setTodos([]);
    setTodoError(false);
    if (conversationId) void refreshTodos(conversationId);
    return () => {
      todoScope.current = null;
      todoRequest.current += 1;
    };
  }, [conversationId, refreshTodos]);

  useEffect(() => {
    if (!conversationId || (status !== "submitted" && status !== "streaming")) return;
    const timer = window.setInterval(() => void refreshTodos(conversationId), 2000);
    return () => window.clearInterval(timer);
  }, [conversationId, status, refreshTodos]);

  useEffect(() => {
    api.models().then((items) => {
      setModels(items);
      const active = items.find((item) => item.active && item.enabled !== false) || items[0];
      if (active) setModelId((current) => current || active.id);
    }).catch(() => {});
    api.agents().then((items) => {
      setAgents(items);
      if (items[0]) setAgentId((current) => current || items[0].id);
    }).catch(() => {});
    api.tools().then(setTools).catch(() => {});
    api.skills().then(setSkills).catch(() => {});
  }, []);

  async function recoverActiveRun(conversationId: string, signal: AbortSignal, knownRuns?: RunSummary[]) {
    if (localStreamActive.current) return;
    const runs = knownRuns ?? await api.runs(conversationId);
    const latest = runs
      .filter((run) => run.conversationId === conversationId)
      .filter((run) => !["COMPLETED", "FAILED", "CANCELLED"].includes(run.status))
      .sort((a, b) => String(b.startedAt || "").localeCompare(String(a.startedAt || "")))[0];
    if (!latest || signal.aborted) return;
    activeRunId.current = latest.id;

    let events = await api.runEvents(latest.id);
    eventCursor.current = events.reduce((max, event) => Math.max(max, event.id), 0);
    const messageId = `run-${latest.id}`;
    let currentStatus = latest.status;

    const renderRun = () => {
      const projection = projectRunEvents(events, messageId);
      const terminal = events.some((event) =>
        event.type === "run_completed" || event.type === "run_failed" || event.type === "run_cancelled");
      const waiting = currentStatus === "WAITING_APPROVAL" && !terminal;
      const lastStop = [...events].reverse().find((event) =>
        terminal ? ["run_completed", "run_failed", "run_cancelled"].includes(event.type)
          : waiting && event.type === "tool_approval_required");
      const rendered: ChatMessage = {
        ...projection,
        startedAt: timestamp(latest.startedAt),
        running: !terminal && !waiting,
        completedAt: timestamp(lastStop?.createdAt),
      };
      setMessages((items) => {
        let lastUserIndex = -1;
        for (let index = items.length - 1; index >= 0; index -= 1) {
          if (items[index].role === "user") {
            lastUserIndex = index;
            break;
          }
        }
        const prefix = lastUserIndex >= 0 ? items.slice(0, lastUserIndex + 1) : items;
        return [...prefix, rendered];
      });
      lastAssistantMessageId.current = messageId;
    };
    renderRun();

    if (latest.status === "WAITING_APPROVAL") {
      const pending = await api.pendingApproval(latest.id);
      setApproval({
        runId: latest.id,
        messageId: lastAssistantMessageId.current || nextMessageId("assistant"),
        toolName: pending.toolName,
        arguments: pending.arguments,
      });
      setMessages((items) => items.map((message) =>
        message.running ? { ...message, running: false, completedAt: Date.now() } : message,
      ));
      setStatus("ready");
    } else {
      setStatus("streaming");
    }

    void api.subscribeRunEvents(latest.id, () => eventCursor.current, (envelope) => {
      if (envelope.id <= eventCursor.current) return;
      eventCursor.current = envelope.id;
      const type = envelope.event.type;
      events = [...events, envelope.event];
      if (type === "tool_result" && /^todo_(add|start|done|list)\b/.test(envelope.event.payload || "")) {
        void refreshTodos(conversationId);
      }
      if (type === "tool_approval_required") currentStatus = "WAITING_APPROVAL";
      if (type === "tool_approval_granted" || type === "tool_approval_denied" || type === "run_resumed") currentStatus = "RUNNING";
      renderRun();
      if (type === "tool_approval_granted" || type === "run_resumed") setStatus("streaming");
      if (type === "run_completed" || type === "run_cancelled") setStatus("ready");
      if (type === "run_failed") {
        setStatus("error");
        setError(envelope.event.payload || "运行失败");
      }
    }, signal).catch(() => {});
  }

  useEffect(() => {
    const selectedId = selectedConversationId;
    // The URL is updated when a new conversation starts; it is still the same
    // local stream and must not be aborted as if the user changed conversations.
    if (selectedId && replayedConversationId.current === selectedId) return;
    conversationGeneration.current += 1;
    activeStream.current?.abort();
    activeStream.current = null;
    activeRunSubscription.current?.abort();
    activeRunId.current = null;
    eventCursor.current = 0;
    if (!selectedId) {
      replayedConversationId.current = null;
      setConversationId(null);
      setMessages([]);
      setApproval(null);
      setAttachments([]);
      setError("");
      setStatus("ready");
      return;
    }
    let cancelled = false;
    const recoveryController = new AbortController();
    activeRunSubscription.current = recoveryController;
    setStatus("submitted");
    setConversationId(selectedId);

    api.conversationMessages(selectedId)
      .then(async (items) => {
        if (cancelled) return;
        const replayed: ChatMessage[] = [];
        let currentAssistant: ChatMessage | null = null;
        let toolSteps = new Map<string, ProcessStep>();

        function flushAssistant() {
          if (!currentAssistant) return;
          const meaningful = Boolean(currentAssistant.content) || (currentAssistant.steps || []).length > 0;
          if (meaningful) replayed.push(currentAssistant);
          currentAssistant = null;
          toolSteps = new Map<string, ProcessStep>();
        }

        function assistantMessage() {
          if (!currentAssistant) {
            currentAssistant = {
              id: `${selectedId}-assistant-${replayed.length}`,
              role: "assistant",
              content: "",
              steps: [],
            };
          }
          return currentAssistant;
        }

        for (const item of items || []) {
          const role = String(item.role || "").toLowerCase();
          if (role === "tool") {
            const assistant = assistantMessage();
            const id = item.toolCallId || `tool-result-${replayed.length}-${assistant.steps?.length || 0}`;
            const existing = toolSteps.get(id);
            if (existing) {
              existing.result = item.content;
            } else {
              const fallback: ProcessStep = {
                id,
                kind: "tool",
                label: (item.toolCalls || [])[0]?.name || item.toolCallId || "tool",
                result: item.content,
                arguments: (item.toolCalls || [])[0]?.arguments,
              };
              toolSteps.set(id, fallback);
              assistant.steps = [...(assistant.steps || []), fallback];
            }
            continue;
          }
          if (role === "user") {
            flushAssistant();
            replayed.push({
              id: `${selectedId}-user-${replayed.length}`,
              role: "user",
              content: item.content || "",
            });
            continue;
          }
          if (role === "assistant" && (item.content || item.reasoningContent || item.toolCalls?.length)) {
            const assistant = assistantMessage();
            const stepIndex = assistant.steps?.length || 0;
            if (item.reasoningContent) {
              assistant.steps = [
                ...(assistant.steps || []),
                {
                  id: `reasoning-${replayed.length}-${stepIndex}`,
                  kind: "reasoning",
                  label: "推理内容",
                  description: item.reasoningContent,
                },
              ];
            }
            const calls = item.toolCalls || [];
            const content = item.content === "null" ? "" : item.content || "";
            if (calls.length > 0) {
              if (content) {
                assistant.steps = [
                  ...(assistant.steps || []),
                  {
                    id: `progress-${replayed.length}-${stepIndex}`,
                    kind: "progress",
                    label: "模型说明",
                    description: content,
                  },
                ];
              }
              for (const call of calls) {
                const step: ProcessStep = {
                  id: call.id,
                  kind: "tool",
                  label: call.name || "tool",
                  arguments: call.arguments,
                  result: null,
                };
                toolSteps.set(call.id, step);
                assistant.steps = [...(assistant.steps || []), step];
              }
            } else if (content) {
              assistant.content = content;
            }
          }
        }
        flushAssistant();
        const runs = await api.runs(selectedId).catch(() => []);
        if (cancelled) return;
        setMessages(matchRunTimings(replayed, runs));
        lastAssistantMessageId.current = [...replayed].reverse()
          .find((message) => message.role === "assistant")?.id || null;
        replayedConversationId.current = selectedId;
        setStatus("ready");
        void recoverActiveRun(selectedId, recoveryController.signal, runs);
      })
      .catch((requestError) => {
        if (!cancelled) {
          setError(
            requestError instanceof Error ? requestError.message : String(requestError),
          );
          setStatus("ready");
        }
      });

    return () => {
      cancelled = true;
      recoveryController.abort();
    };
  }, [selectedConversationId]);

  async function send(text: string) {
    const value = text.trim();
    if (!value || status === "submitted" || status === "streaming") return;
    let targetConversationId = conversationId;
    if (!targetConversationId) {
      targetConversationId = crypto.randomUUID();
      setConversationId(targetConversationId);
      replayedConversationId.current = targetConversationId;
      setSearchParams({ conversationId: targetConversationId }, { replace: true });
    }
    localStreamActive.current = true;
    const streamGeneration = conversationGeneration.current;
    const streamController = new AbortController();
    activeStream.current = streamController;
    setStatus("submitted");
    setError("");
    setDraft("");
    const assistantMessageId = nextMessageId("assistant");
    setMessages((items) => [
      ...items,
      { id: nextMessageId("user"), role: "user", content: value },
      {
        id: assistantMessageId,
        role: "assistant",
        content: "",
        steps: [],
        startedAt: Date.now(),
        running: true,
      },
    ]);

    const patch = (updater: (message: ChatMessage) => ChatMessage) => {
      setMessages((items) => {
        const next = [...items];
        const index = next.length - 1;
        next[index] = updater(next[index]);
        return next;
      });
    };
    pendingTurnText.current = {
      messageId: assistantMessageId,
      text: "",
      reasoningId: null,
      hadToolCall: false,
    };
    const patchPendingTurnText = (updater: (turn: PendingTurnText) => PendingTurnText) => {
      const current = pendingTurnText.current;
      if (!current || current.messageId !== assistantMessageId) return;
      pendingTurnText.current = updater(current);
    };
    const settlePendingTurnText = (turn: PendingTurnText, asProcess: boolean) => {
      if (!turn.text) return;
      patch((message) => {
        if (!asProcess) return { ...message, content: turn.text };
        return {
          ...message,
          steps: [
            ...(message.steps || []),
            {
              id: `progress-${turn.messageId}-${Date.now()}`,
              kind: "progress",
              label: "模型说明",
              description: turn.text,
            },
          ],
        };
      });
    };

    try {
      await api.chatStream(
        value,
        {
          apiKey: apiKey || undefined,
          conversationId: targetConversationId || undefined,
          modelId: modelId || undefined,
          agentId: agentId || undefined,
          permissionMode,
          reasoningEffort: reasoningEffort === "default" ? undefined : reasoningEffort,
        },
        (event, data) => {
          if (conversationGeneration.current !== streamGeneration) return;
          if (event === "reasoning_delta") {
            patchPendingTurnText((turn) => ({ ...turn, reasoningId: null }));
            patch((message) => {
              const delta = String(data);
              const current = message.steps || [];
              const last = current[current.length - 1];
              if (last && last.kind === "reasoning" && last.streaming !== false) {
                return {
                  ...message,
                  steps: [
                    ...current.slice(0, -1),
                    { ...last, description: (last.description || "") + delta, completedAt: Date.now() },
                  ],
                };
              }
              return {
                ...message,
                steps: [
                  ...current,
                  {
                    id: `reasoning-${current.length}-${Date.now()}`,
                    kind: "reasoning",
                    label: "推理内容",
                    description: delta,
                    startedAt: Date.now(),
                    completedAt: Date.now(),
                    streaming: true,
                  },
                ],
              };
            });
            return;
          }
          if (event === "delta") {
            patch((message) => ({ ...message, steps: stopReasoning(message.steps) }));
            patchPendingTurnText((turn) => ({ ...turn, text: turn.text + String(data) }));
            setStatus("streaming");
            return;
          }
          if (event === "tool_call") {
            const pending = pendingTurnText.current;
            if (pending) {
              pending.hadToolCall = true;
              settlePendingTurnText(pending, true);
              pendingTurnText.current = { ...pending, text: "", reasoningId: null, hadToolCall: true };
            }
            patch((message) => ({
              ...message,
              steps: [
                ...(message.steps || []),
                {
                  id: String(data?.id || data?.name || Date.now()),
                  kind: "tool",
                  label: data?.name || "tool",
                  arguments: data?.arguments,
                  result: null,
                  startedAt: Date.now(),
                },
              ],
            }));
            return;
          }
          if (event === "tool_result") {
            patch((message) => ({ ...message, steps: completeToolStep(message.steps, data) }));
            if (/^todo_(add|start|done|list)$/.test(data?.name || "") && targetConversationId) {
              void refreshTodos(targetConversationId);
            }
            return;
          }
          if (event === "done") {
            const pending = pendingTurnText.current;
            if (pending) {
              if (!pending.hadToolCall && !data?.pendingApproval) {
                settlePendingTurnText(pending, false);
              } else if (pending.text) {
                settlePendingTurnText(pending, true);
              }
              pendingTurnText.current = null;
            }
            if (data?.pendingApproval) {
              patch((message) => ({
                ...message,
                steps: (() => {
                  const steps = [...(message.steps || [])];
                  const index = steps.findLastIndex((step) =>
                    step.kind === "tool"
                    && step.label === data.pendingApproval.toolName
                    && step.result == null);
                  if (index >= 0) steps.splice(index, 1);
                  return steps;
                })(),
                completedAt: Date.now(),
                running: false,
              }));
              setApproval({
                runId: data.runId,
                messageId: assistantMessageId,
                toolName: data.pendingApproval.toolName,
                arguments: data.pendingApproval.arguments,
              });
              lastRunId.current = data.runId || lastRunId.current;
              activeRunId.current = data.runId || activeRunId.current;
              setStatus("ready");
              return;
            }
            patch((message) => ({
              ...message,
              content: data?.answer || message.content,
              completedAt: Date.now(),
              running: false,
            }));
            const completedConversationId = data?.conversationId || targetConversationId;
            setConversationId(completedConversationId);
            if (completedConversationId) {
              // The completed message already has its live timing and steps. Do not replace it
              // with history when the URL gains this conversation id.
              replayedConversationId.current = completedConversationId;
              setSearchParams({ conversationId: completedConversationId }, { replace: true });
              window.dispatchEvent(new Event("dsh:conversation-updated"));
            }
            lastRunId.current = data?.runId || lastRunId.current;
            activeRunId.current = data.runId || activeRunId.current;
            setStatus("ready");
            return;
          }
          if (event === "error") {
            throw new Error(typeof data === "string" ? data : data?.message || "流式请求失败");
          }
        },
        streamController.signal,
      );
      if (conversationGeneration.current !== streamGeneration) return;
      setMessages((items) => {
        const next = [...items];
        for (let index = next.length - 1; index >= 0; index -= 1) {
          if (next[index].role === "assistant" && next[index].running) {
            next[index] = {
              ...next[index],
              completedAt: next[index].completedAt ?? Date.now(),
              running: false,
            };
            break;
          }
        }
        return next;
      });
      setStatus("ready");
    } catch (requestError) {
      if (conversationGeneration.current !== streamGeneration) return;
      const message =
        requestError instanceof Error ? requestError.message : String(requestError);
      setError(message);
      setMessages((items) => {
        const next = [...items];
        for (let index = next.length - 1; index >= 0; index -= 1) {
          if (next[index].role === "assistant" && next[index].running) {
            next[index] = {
              ...next[index],
              completedAt: next[index].completedAt ?? Date.now(),
              running: false,
            };
            break;
          }
        }
        return next;
      });
      setMessages((items) => [
        ...items,
        { id: nextMessageId("error"), role: "assistant", content: message, error: true },
      ]);
      setStatus("error");
    } finally {
      if (conversationGeneration.current === streamGeneration) localStreamActive.current = false;
    }
  }

  async function respondApproval(approved: boolean) {
    if (!approval) return;
    const currentApproval = approval;
    const streamGeneration = conversationGeneration.current;
    const patchMessage = (updater: (message: ChatMessage) => ChatMessage) => {
      setMessages((items) => items.map((message) =>
        message.id === currentApproval.messageId ? updater(message) : message,
      ));
    };
    let reasoningStepId: string | null = null;
    pendingTurnText.current = {
      messageId: currentApproval.messageId,
      text: "",
      reasoningId: null,
      hadToolCall: false,
    };
    const patchPendingTurnText = (updater: (turn: PendingTurnText) => PendingTurnText) => {
      const current = pendingTurnText.current;
      if (!current || current.messageId !== currentApproval.messageId) return;
      pendingTurnText.current = updater(current);
    };
    const settlePendingTurnText = (turn: PendingTurnText, asProcess: boolean) => {
      if (!turn.text) return;
      patchMessage((message) => {
        if (!asProcess) return { ...message, content: turn.text };
        return {
          ...message,
          steps: [
            ...(message.steps || []),
            {
              id: `progress-${turn.messageId}-${Date.now()}`,
              kind: "progress",
              label: "模型说明",
              description: turn.text,
            },
          ],
        };
      });
    };
    setStatus("submitted");
    localStreamActive.current = true;
    const streamController = new AbortController();
    activeStream.current = streamController;
    setError("");
    setApproval(null);
    patchMessage((message) => ({
      ...message,
      steps: [
        ...(message.steps || []),
        {
          id: `approval-${currentApproval.runId}`,
          kind: "tool",
          label: currentApproval.toolName,
          arguments: currentApproval.arguments,
          result: approved ? null : "已拒绝",
          denied: !approved,
          startedAt: approved ? Date.now() : undefined,
        },
      ],
      running: true,
      completedAt: undefined,
    }));
    try {
      await api.approveRunStream(
        currentApproval.runId,
        approved,
        apiKey || undefined,
        (event, data) => {
          if (conversationGeneration.current !== streamGeneration) return;
          if (event === "reasoning_delta") {
            patchPendingTurnText((turn) => ({ ...turn, reasoningId: null }));
            const delta = String(data);
            patchMessage((message) => {
              const current = message.steps || [];
              if (reasoningStepId) {
                return {
                  ...message,
                  steps: current.map((step) =>
                    step.id === reasoningStepId
                      ? { ...step, description: (step.description || "") + delta, completedAt: Date.now() }
                      : step,
                  ),
                };
              }
              const id = `reasoning-${current.length}-${Date.now()}`;
              reasoningStepId = id;
              return {
                ...message,
                steps: [
                  ...current,
                  { id, kind: "reasoning", label: "推理内容", description: delta, startedAt: Date.now(), completedAt: Date.now(), streaming: true },
                ],
              };
            });
            return;
          }
          if (event === "delta") {
            const delta = String(data);
            patchMessage((message) => ({ ...message, steps: stopReasoning(message.steps) }));
            patchPendingTurnText((turn) => ({ ...turn, text: turn.text + delta }));
            reasoningStepId = null;
            setStatus("streaming");
            return;
          }
          if (event === "tool_call") {
            const pending = pendingTurnText.current;
            if (pending) {
              pending.hadToolCall = true;
              settlePendingTurnText(pending, true);
              pendingTurnText.current = { ...pending, text: "", reasoningId: null, hadToolCall: true };
            }
            reasoningStepId = null;
            patchMessage((message) => ({
              ...message,
              steps: [
                ...(message.steps || []),
                {
                  id: String(data?.id || data?.name || Date.now()),
                  kind: "tool",
                  label: data?.name || "tool",
                  arguments: data?.arguments,
                  result: null,
                  startedAt: Date.now(),
                },
              ],
            }));
            return;
          }
          if (event === "tool_result") {
            patchMessage((message) => ({ ...message, steps: completeToolStep(message.steps, data) }));
            if (/^todo_(add|start|done|list)$/.test(data?.name || "") && conversationId) {
              void refreshTodos(conversationId);
            }
            return;
          }
          if (event === "approval_required") {
            setApproval({
              runId: currentApproval.runId,
              messageId: currentApproval.messageId,
              toolName: data?.toolName || "tool",
              arguments: data?.arguments,
            });
            return;
          }
          if (event === "done") {
            const pending = pendingTurnText.current;
            if (pending) {
              if (!pending.hadToolCall && !data?.pendingApproval) {
                settlePendingTurnText(pending, false);
              } else if (pending.text) {
                settlePendingTurnText(pending, true);
              }
              pendingTurnText.current = null;
            }
            patchMessage((message) => ({
              ...message,
              steps: data?.pendingApproval
                ? (() => {
                    const steps = [...(message.steps || [])];
                    const index = steps.findLastIndex((step) =>
                      step.kind === "tool"
                      && step.label === (data.pendingApproval.toolName || "tool")
                      && step.result == null);
                    if (index >= 0) steps.splice(index, 1);
                    return steps;
                  })()
                : message.steps,
              content: data?.answer || message.content,
              completedAt: Date.now(),
              running: false,
            }));
            if (data?.pendingApproval) {
              setApproval({
                runId: data.runId || currentApproval.runId,
                messageId: currentApproval.messageId,
                toolName: data.pendingApproval.toolName || "tool",
                arguments: data.pendingApproval.arguments,
              });
            } else {
              setApproval(null);
              window.dispatchEvent(new Event("dsh:conversation-updated"));
            }
            setStatus("ready");
            return;
          }
          if (event === "error") {
            throw new Error(typeof data === "string" ? data : data?.message || "审批恢复失败");
          }
        },
        streamController.signal,
      );
      if (conversationGeneration.current !== streamGeneration) return;
      setStatus("ready");
    } catch (requestError) {
      if (conversationGeneration.current !== streamGeneration) return;
      const message = requestError instanceof Error ? requestError.message : String(requestError);
      setError(message);
      patchMessage((item) => ({
        ...item,
        completedAt: item.completedAt ?? Date.now(),
        running: false,
      }));
      setStatus("error");
    } finally {
      if (conversationGeneration.current === streamGeneration) localStreamActive.current = false;
    }
  }

  async function uploadFiles(files: File[]) {
    if (!files.length) return;
    setUploading(true);
    setError("");
    try {
      let targetId = conversationId;
      if (!targetId) {
        targetId = crypto.randomUUID();
        setConversationId(targetId);
        replayedConversationId.current = targetId;
        setSearchParams({ conversationId: targetId }, { replace: true });
      }
      for (const file of files) {
        const uploaded = await api.uploadAttachment(targetId, file);
        setAttachments((items) => [...items, uploaded]);
      }
      window.dispatchEvent(new Event("dsh:conversation-updated"));
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : String(requestError));
    } finally {
      setUploading(false);
    }
  }

  async function stopCurrentRun() {
    activeStream.current?.abort();
    activeStream.current = null;
    const runId = lastRunId.current || activeRunId.current;
    if (runId) {
      try {
        await api.cancelRun(runId);
      } catch {
        // The stream may already have completed between the click and the cancellation request.
      }
    }
    localStreamActive.current = false;
    setStatus("ready");
    setMessages((items) => items.map((message) =>
      message.running ? { ...message, running: false, completedAt: Date.now() } : message,
    ));
  }

  const lastUserIndex = messages.findLastIndex((message) => message.role === "user");
  const showingCurrentTodos = Boolean(conversationId && conversationId === selectedConversationId);
  const todoChecklist = <TodoChecklist items={showingCurrentTodos ? todos : []} error={showingCurrentTodos && todoError} onRetry={() => {
    if (conversationId) void refreshTodos(conversationId);
  }} />;

  return (
    <div className="relative flex size-full flex-col divide-y overflow-hidden">
      <Conversation>
        <ConversationContent className="mx-auto w-full max-w-3xl">
          {messages.length === 0 ? (
            <div className="flex min-h-64 flex-1 flex-col items-center justify-center gap-4 py-16 text-center">
              <Sparkles className="size-10 text-muted-foreground/50" />
              <div>
                <div className="font-medium">dsh-java Agent Runtime</div>
                <p className="mt-1 text-sm text-muted-foreground">
                  从一句话开始，或输入 / 使用快捷指令
                </p>
              </div>
              <Suggestions className="justify-center">
                {["帮我分析当前项目", "帮我制定执行计划", "帮我检查一段代码"].map((suggestion) => (
                  <Suggestion key={suggestion} suggestion={suggestion} onClick={setDraft} />
                ))}
              </Suggestions>
            </div>
          ) : (
            messages.map((item, index) => {
              const isLoading = item.role === "assistant" && Boolean(item.running);
              return (
                <Fragment key={item.id}>
                <Message from={item.role}>
                  <div className="space-y-3">
                    {item.role === "assistant" ? (
                      isLoading ? (
                        <ProcessBlock message={item} loading={isLoading} />
                      ) : (
                        <ReplayProcessBlock message={item} />
                      )
                    ) : null}
                    {item.content ? (
                      <MessageContent className={item.error ? "text-destructive" : undefined}>
                        <MessageResponse>{item.content}</MessageResponse>
                      </MessageContent>
                    ) : null}
                    {item.role === "assistant" && item.content && !item.error && !isLoading
                      ? <CopyMessageAction content={item.content} /> : null}
                  </div>
                </Message>
                {index === lastUserIndex ? todoChecklist : null}
                </Fragment>
              );
            })
          )}
          {lastUserIndex < 0 ? todoChecklist : null}
          {approval ? (
            <ApprovalCard toolName={approval.toolName} argumentsValue={approval.arguments} onRespond={respondApproval} />
          ) : null}
        </ConversationContent>
        <ConversationScrollButton />
      </Conversation>

      <ChatComposer
        value={draft}
        onChange={setDraft}
        onSubmit={() => void send(draft)}
        onStop={() => void stopCurrentRun()}
        status={status}
        models={models}
        modelId={modelId}
        onModelChange={setModelId}
        agents={agents}
        agentId={agentId}
        onAgentChange={setAgentId}
        tools={tools}
        skills={skills}
        permissionMode={permissionMode}
        onPermissionModeChange={setPermissionMode}
        reasoningEffort={reasoningEffort}
        onReasoningEffortChange={(effort) => setReasoningEfforts((current) => ({ ...current, [modelId || "default"]: effort }))}
        attachments={attachments}
        uploading={uploading}
        onUpload={(files) => void uploadFiles(files)}
        onRemoveAttachment={(fileId) => setAttachments((items) => items.filter((item) => item.fileId !== fileId))}
      />
      {error ? (
        <div className="pointer-events-none absolute bottom-1 left-1/2 z-10 -translate-x-1/2 text-xs text-red-600">
          {error}
        </div>
      ) : null}
    </div>
  );
}
