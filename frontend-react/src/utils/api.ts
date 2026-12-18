export type Json = Record<string, any>;

export class StreamInterruptedError extends Error {
  constructor() { super("连接中断，正在恢复运行进度"); this.name = "StreamInterruptedError"; }
}

export class HttpResponseError extends Error {
  readonly status: number;
  constructor(status: number, message: string) { super(message); this.name = "HttpResponseError"; this.status = status; }
}

export type ChatResponse = {
  message?: string;
  answer?: string;
  conversationId?: string;
  runId?: string;
  trace?: TraceEvent[];
  pendingApproval?: Json | null;
};

export type TraceEvent = {
  type?: string;
  name?: string;
  content?: string;
  reasoningContent?: string;
  arguments?: any;
  result?: any;
};

export type ConversationSummary = {
  id: string;
  title: string;
  messageCount: number;
  updatedAt: string;
};

export type ConversationTodo = {
  id: string;
  conversationId: string;
  listName: string;
  text: string;
  done: boolean;
  inProgress?: boolean;
  position: number;
};

export type ConversationMessage = {
  runId?: string | null;
  role: "user" | "assistant" | "tool" | string;
  content: string;
  reasoningContent?: string;
  toolCallId?: string;
  toolCalls?: Array<{
    id: string;
    name: string;
    arguments?: any;
  }>;
  attachments?: AttachmentSummary[];
};

export type ModelSummary = {
  id: string;
  name?: string;
  provider: string;
  model: string;
  enabled?: boolean;
  active?: boolean;
  apiKeyConfigured?: boolean;
  contextWindow?: number;
  failoverPolicy?: string;
  baseUrl?: string;
  supportsTools?: boolean;
  supportsStreaming?: boolean;
  supportsVision?: boolean;
  timeoutSeconds?: number;
  requestOptionsJson?: string | null;
  fallbackModelId?: string | null;
  temperature?: number | null;
  topP?: number | null;
  maxTokens?: number | null;
  frequencyPenalty?: number | null;
  presencePenalty?: number | null;
  inputPricePerMillionTokens?: number | null;
  outputPricePerMillionTokens?: number | null;
};

export type ModelUsage = { modelId: string; requestCount: number; promptTokens: number; completionTokens: number;
  totalTokens: number; estimatedCostUsd: number; lastUsedAt?: string | null };

export type ToolSummary = {
  name: string;
  description?: string;
  enabled?: boolean;
  source?: string;
  removable?: boolean;
  parameters?: any;
  approvalRequired?: boolean;
  result?: string;
};

export type McpSummary = {
  id: string;
  name: string;
  transport: string;
  endpoint?: string;
  command?: string;
  arguments?: string[];
  enabled?: boolean;
  status?: string;
  approvalRequired?: boolean;
  credentialRef?: string | null;
};

export type SkillSummary = {
  id: string;
  name: string;
  description?: string;
  enabled?: boolean;
  version?: string;
  content?: string;
};

export type MemorySummary = {
  id: string;
  content: string;
  memoryType: string;
  importance?: number;
};

export type AttachmentSummary = {
  fileId: string;
  name: string;
  size: number;
  contentType?: string;
};

export type WorkspaceSummary = {
  id: string;
  name: string;
  directory: string;
  active?: boolean;
  writeEnabled?: boolean;
  maxReadBytes?: number;
};

export type TeamSummary = {
  id: string;
  name: string;
  goal?: string;
  memberProfileIds?: string[];
  maxConcurrentTasks?: number;
};

export type RunSummary = {
  id: string;
  kind: string;
  status: string;
  error?: string | null;
  errorText?: string;
  conversationId?: string | null;
  parentRunId?: string | null;
  startedAt?: string;
  completedAt?: string | null;
  output?: string | null;
  planId?: string | null;
  modelId?: string | null;
};

export type RunEventEnvelope = {
  id: number;
  event: {
    id: number;
    runId: string;
    type: string;
    payload: string;
    createdAt?: string;
    endAt?: string | null;
  };
};

export type RunEventRecord = RunEventEnvelope["event"];

export type RunSnapshot = {
  runId: string;
  conversationId?: string | null;
  status: string;
  version: number;
  text: string;
  reasoning: string;
  steps: Array<{
    type: string;
    name?: string | null;
    content?: string | null;
    toolCallId?: string | null;
    createdAt?: string | null;
  }>;
  updatedAt?: string | null;
};

export type PlanSummary = {
  id: string;
  title?: string;
  goal?: string;
  status?: string;
  createdAt?: string;
  updatedAt?: string;
  steps?: Array<{ id?: string; stepNo?: number; title?: string; detail?: string; instruction?: string;
    status?: string; result?: string | null; dependsOn?: number[] }>;
};

export type AgentSummary = {
  id: string;
  name: string;
  mode?: string;
  systemPrompt?: string;
};

async function request<T>(path: string, options: RequestInit = {}): Promise<T> {
  const response = await fetch(path, {
    headers: { "Content-Type": "application/json" },
    ...options,
  });
  if (!response.ok) {
    const text = await response.text().catch(() => "");
    let message = text || `HTTP ${response.status}`;
    try {
      const payload = JSON.parse(text);
      message = String(payload.message || payload.error || message);
    } catch { /* Non-JSON error responses remain readable. */ }
    throw new HttpResponseError(response.status, message);
  }
  const text = await response.text();
  return (text.trim() ? JSON.parse(text) : undefined) as T;
}

function jsonBody(body: unknown): RequestInit {
  return { method: "POST", body: JSON.stringify(body) };
}

async function consumeEventStream(
  response: Response,
  onEvent: (event: string, data: any) => void,
  idleTimeoutMs = 0,
): Promise<boolean> {
  if (!response.ok || !response.body) {
    const text = await response.text().catch(() => "");
    throw new HttpResponseError(response.status, text || `HTTP ${response.status}`);
  }
  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  let finished = false;
  const dispatch = (block: string) => {
    let eventName = "message";
    const dataLines: string[] = [];
    for (const line of block.split(/\r?\n/)) {
      if (line.startsWith("event:")) eventName = line.slice(6).trim();
      if (line.startsWith("data:")) dataLines.push(line.slice(5));
    }
    if (dataLines.length === 0) return;
    const raw = dataLines.join("\n");
    let data: any = raw;
    try {
      data = JSON.parse(raw);
    } catch {
    }
    onEvent(eventName, data);
    if (eventName === "done" || eventName === "error") finished = true;
  };

  while (!finished) {
    let chunk: ReadableStreamReadResult<Uint8Array>;
    let watchdog: ReturnType<typeof window.setTimeout> | undefined;
    try {
      chunk = idleTimeoutMs > 0
        ? await Promise.race([
            reader.read(),
            new Promise<ReadableStreamReadResult<Uint8Array>>((_, reject) => {
              watchdog = window.setTimeout(() => reject(new StreamInterruptedError()), idleTimeoutMs);
            }),
          ])
        : await reader.read();
    }
    catch (error) {
      void reader.cancel().catch(() => {});
      if ((error as { name?: string })?.name === "AbortError") throw error;
      throw new StreamInterruptedError();
    } finally {
      if (watchdog !== undefined) window.clearTimeout(watchdog);
    }
    const { value, done } = chunk;
    buffer += decoder.decode(value || new Uint8Array(), { stream: !done });
    const blocks = buffer.split(/\r?\n\r?\n/);
    buffer = blocks.pop() || "";
    for (const block of blocks) dispatch(block);
    if (done) break;
  }
  buffer += decoder.decode();
  if (buffer.trim()) dispatch(buffer);
  return finished;
}

async function consumeEventStreamWithRetry(
  path: string | (() => string),
  init: RequestInit,
  onEvent: (event: string, data: any) => void,
) {
  for (let attempt = 0; !init.signal?.aborted; attempt += 1) {
    try {
      const response = await fetch(typeof path === "function" ? path() : path, init);
      const complete = await consumeEventStream(response, onEvent, 30000);
      if (complete) return;
    } catch (error) {
      if ((error as { name?: string })?.name === "AbortError") return;
      if (error instanceof HttpResponseError && error.status >= 400 && error.status < 500) throw error;
    }
    await new Promise((resolve) => window.setTimeout(resolve, Math.min(1000 * (attempt + 1), 5000)));
  }
}

export const api = {
  health: () => request<{ pluginCount?: number }>("/api/v1/health"),
  metrics: () => request<Record<string, any>>("/api/v1/metrics"),

  chat: (message: string, options: Json = {}) =>
    request<ChatResponse>("/api/v1/chat", jsonBody({ message, ...options })),

  chatStream: async (
    message: string,
    options: Json,
    onEvent: (event: string, data: any) => void,
    signal?: AbortSignal,
  ) => {
    let response: Response;
    try { response = await fetch("/api/v1/chat/stream", {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "text/event-stream" },
      body: JSON.stringify({ message, ...options }),
      signal,
    }); } catch (error) {
      if ((error as { name?: string })?.name === "AbortError") throw error;
      throw new StreamInterruptedError();
    }
    if (!await consumeEventStream(response, onEvent)) throw new StreamInterruptedError();
  },
  approveRun: (id: string, approved: boolean, apiKey?: string) =>
    request<ChatResponse>(`/api/v1/runs/${id}/approval`, jsonBody({ approved, apiKey })),
  approveRunStream: async (
    id: string,
    approved: boolean,
    apiKey: string | undefined,
    onEvent: (event: string, data: any) => void,
    signal?: AbortSignal,
  ) => {
    let response: Response;
    try { response = await fetch(`/api/v1/runs/${id}/approval/stream`, {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "text/event-stream" },
      body: JSON.stringify({ approved, apiKey }),
      signal,
    }); } catch (error) {
      if ((error as { name?: string })?.name === "AbortError") throw error;
      throw new StreamInterruptedError();
    }
    if (!await consumeEventStream(response, onEvent)) throw new StreamInterruptedError();
  },

  uploadAttachment: async (conversationId: string, file: File) => {
    const form = new FormData();
    form.append("file", file);
    const response = await fetch(`/api/v1/conversations/${conversationId}/attachments`, {
      method: "POST",
      body: form,
    });
    if (!response.ok) {
      const text = await response.text().catch(() => "");
      let message = text || `HTTP ${response.status}`;
      try { const payload = JSON.parse(text); message = payload.message || payload.error || message; } catch { /* text response */ }
      throw new Error(message);
    }
    return response.json() as Promise<AttachmentSummary>;
  },

  conversations: () => request<ConversationSummary[]>("/api/v1/conversations"),
  conversationMessages: (id: string) =>
    request<ConversationMessage[]>(`/api/v1/conversations/${id}/messages`),
  deleteConversation: (id: string) =>
    request<unknown>(`/api/v1/conversations/${id}`, { method: "DELETE" }),

  models: () => request<ModelSummary[]>("/api/v1/models"),
  modelUsage: (id: string) => request<ModelUsage>(`/api/v1/models/${encodeURIComponent(id)}/usage`),
  createModel: (body: Json) => request<ModelSummary>("/api/v1/models", jsonBody(body)),
  updateModel: (id: string, body: Json) =>
    request<ModelSummary>(`/api/v1/models/${id}`, {
      method: "PATCH",
      body: JSON.stringify(body),
    }),
  deleteModel: (id: string) =>
    request<unknown>(`/api/v1/models/${id}`, { method: "DELETE" }),
  activateModel: (id: string) =>
    request<unknown>(`/api/v1/models/${id}/activate`, { method: "POST" }),
  testModel: (id: string, apiKey: string) =>
    request<{ ok?: boolean; content?: string; message?: string }>(
      `/api/v1/models/${id}/test`,
      jsonBody({ apiKey, prompt: "Hello" }),
    ),

  tools: () => request<ToolSummary[]>("/api/v1/tools"),
  createTool: (body: Json) => request<ToolSummary>("/api/v1/tools", jsonBody(body)),
  updateTool: (name: string, body: Json) =>
    request<ToolSummary>(`/api/v1/tools/${encodeURIComponent(name)}`, {
      method: "PATCH",
      body: JSON.stringify(body),
    }),
  deleteTool: (name: string) =>
    request<unknown>(`/api/v1/tools/${encodeURIComponent(name)}`, { method: "DELETE" }),

  mcpServers: () => request<McpSummary[]>("/api/v1/mcp/servers"),
  createMcp: (body: Json) => request<McpSummary>("/api/v1/mcp/servers", jsonBody(body)),
  updateMcp: (id: string, body: Json) =>
    request<McpSummary>(`/api/v1/mcp/servers/${id}`, {
      method: "PATCH",
      body: JSON.stringify(body),
    }),
  deleteMcp: (id: string) =>
    request<unknown>(`/api/v1/mcp/servers/${id}`, { method: "DELETE" }),
  connectMcp: (id: string) =>
    request<unknown>(`/api/v1/mcp/servers/${id}/connect`, { method: "POST" }),
  disconnectMcp: (id: string) =>
    request<unknown>(`/api/v1/mcp/servers/${id}/disconnect`, { method: "POST" }),

  skills: () => request<SkillSummary[]>("/api/v1/skills"),
  createSkill: (body: Json) => request<SkillSummary>("/api/v1/skills", jsonBody(body)),
  updateSkill: (id: string, body: Json) =>
    request<SkillSummary>(`/api/v1/skills/${encodeURIComponent(id)}`, {
      method: "PATCH",
      body: JSON.stringify(body),
    }),
  deleteSkill: (id: string) =>
    request<unknown>(`/api/v1/skills/${encodeURIComponent(id)}`, { method: "DELETE" }),
  refreshSkills: () => request<unknown>("/api/v1/skills/refresh", { method: "POST" }),

  memories: (namespace: string, subjectKey: string) =>
    request<MemorySummary[]>(
      `/api/v1/memories?namespace=${encodeURIComponent(namespace)}&subjectKey=${encodeURIComponent(subjectKey)}`,
    ),

  workspaces: () => request<WorkspaceSummary[]>("/api/v1/workspaces"),
  teams: () => request<TeamSummary[]>("/api/v1/teams"),
  runs: (conversationId?: string) => request<RunSummary[]>(
    conversationId ? `/api/v1/runs?conversationId=${encodeURIComponent(conversationId)}` : "/api/v1/runs",
  ),
  run: (id: string) => request<RunSummary>(`/api/v1/runs/${id}`),
  conversationTodos: (conversationId: string) =>
    request<ConversationTodo[]>(`/api/v1/conversations/${encodeURIComponent(conversationId)}/todos`),
  pendingApproval: (id: string) =>
    request<{ toolCallId?: string; toolName: string; arguments?: any }>(`/api/v1/runs/${id}/approval/pending`),
  runEvents: (id: string) => request<RunEventRecord[]>("/api/v1/runs/" + id + "/events"),
  runSnapshot: (id: string) => request<RunSnapshot>(`/api/v1/runs/${id}/snapshot`),
  subscribeRunEvents: (
    id: string,
    cursor: () => number,
    onEvent: (event: RunEventEnvelope) => void,
    signal: AbortSignal,
    onSnapshot: (snapshot: { events: RunEventRecord[]; version: number; status: string }) => void,
  ) =>
    (async () => {
      let lastCursor = cursor();
      const base = `/api/v1/runs/${id}/events/stream`;
      await consumeEventStreamWithRetry(
        () => `${base}?after=${cursor()}`,
        {
          headers: { Accept: "text/event-stream" },
          signal,
        },
        (event, data) => {
          if (event === "run_snapshot") {
            const snapshot = data as { events: RunEventRecord[]; version: number; status: string };
            lastCursor = snapshot.version;
            onSnapshot(snapshot);
          }
          if (event === "run_event") {
            const envelope = data as RunEventEnvelope;
            if ((envelope.id ?? 0) <= lastCursor) return;
            lastCursor = envelope.id ?? lastCursor;
            onEvent(envelope);
          }
          if (event === "reset") throw new HttpResponseError(410, "运行记录已归档，需要重新加载");
          if (event === "done" || event === "error") return;
        },
      );
    })(),
  cancelRun: (id: string) =>
    request<unknown>(`/api/v1/runs/${id}/cancel`, { method: "POST" }),

  plans: () => request<PlanSummary[]>("/api/v1/plans"),
  approvePlan: (id: string) => request<PlanSummary>(`/api/v1/plans/${id}/approve`, { method: "POST" }),
  executePlan: (id: string) => request<PlanSummary>(`/api/v1/plans/${id}/execute`, { method: "POST" }),
  cancelPlan: (id: string) => request<PlanSummary>(`/api/v1/plans/${id}/cancel`, { method: "POST" }),
  editPlan: (id: string, body: Json) => request<PlanSummary>(`/api/v1/plans/${id}`, { method: "PATCH", body: JSON.stringify(body) }),
  agents: () => request<AgentSummary[]>("/api/v1/agents"),
};
