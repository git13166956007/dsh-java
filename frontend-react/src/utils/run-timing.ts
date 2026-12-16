import type { RunSummary } from "./api";

export function timestamp(value?: string | null): number | undefined {
  if (!value) return undefined;
  const time = Date.parse(value);
  return Number.isFinite(time) ? time : undefined;
}

export function formatElapsed(milliseconds: number): string {
  const seconds = Math.max(0, milliseconds) / 1000;
  if (seconds < 1) return `${Math.floor(seconds * 10) / 10} 秒`;
  const total = Math.floor(seconds);
  const hours = Math.floor(total / 3600);
  const minutes = Math.floor((total % 3600) / 60);
  const remainder = total % 60;
  if (hours > 0) return `${hours} 小时 ${minutes} 分 ${remainder} 秒`;
  if (minutes > 0) return `${minutes} 分 ${remainder} 秒`;
  return `${remainder} 秒`;
}

// Conversation messages have no run ID. Only associate unambiguous exact outputs;
// repeated answers and missing records must not acquire another run's duration.
export function matchRunTimings<T extends { role: string; content: string }>(messages: T[], runs: RunSummary[]): Array<T & { runId?: string; startedAt?: number; completedAt?: number }> {
  const candidates = runs.filter((run) =>
    run.kind?.toUpperCase() === "CHAT" && !run.parentRunId
    && run.status?.toUpperCase() === "COMPLETED" && Boolean(run.output));
  const resultCounts = new Map<string, number>();
  const messageCounts = new Map<string, number>();
  for (const run of candidates) resultCounts.set(run.output!, (resultCounts.get(run.output!) || 0) + 1);
  for (const message of messages) {
    if (message.role === "assistant" && message.content) {
      messageCounts.set(message.content, (messageCounts.get(message.content) || 0) + 1);
    }
  }
  const byOutput = new Map(candidates.map((run) => [run.output!, run]));
  return messages.map((message) => {
    if (message.role !== "assistant" || resultCounts.get(message.content) !== 1 || messageCounts.get(message.content) !== 1) return message;
    const run = byOutput.get(message.content)!;
    const startedAt = timestamp(run.startedAt);
    const completedAt = timestamp(run.completedAt);
    if (startedAt == null || completedAt == null || completedAt < startedAt) return message;
    return { ...message, runId: run.id, startedAt, completedAt };
  });
}

export function matchToolTimings<T extends { kind: string; label: string; startedAt?: number; completedAt?: number }>(steps: T[], recorded: T[]): T[] {
  const tools = steps.filter((step) => step.kind === "tool");
  const recordedTools = recorded.filter((step) => step.kind === "tool");
  if (tools.length !== recordedTools.length || tools.some((step, index) => step.label !== recordedTools[index].label)) return steps;
  let index = 0;
  return steps.map((step) => {
    if (step.kind !== "tool") return step;
    const timing = recordedTools[index++];
    if (timing.startedAt == null || timing.completedAt == null || timing.completedAt < timing.startedAt) return step;
    return { ...step, startedAt: timing.startedAt, completedAt: timing.completedAt };
  });
}

export function matchReasoningTimings<T extends { kind: string; description?: string; startedAt?: number; completedAt?: number }>(steps: T[], recorded: T[]): T[] {
  const reasoning = steps.filter((step) => step.kind === "reasoning");
  const recordedReasoning = recorded.filter((step) => step.kind === "reasoning");
  if (reasoning.length !== recordedReasoning.length || reasoning.some((step, index) => step.description !== recordedReasoning[index].description)) return steps;
  let index = 0;
  return steps.map((step) => {
    if (step.kind !== "reasoning") return step;
    const timing = recordedReasoning[index++];
    if (timing.startedAt == null || timing.completedAt == null || timing.completedAt < timing.startedAt) return step;
    return { ...step, startedAt: timing.startedAt, completedAt: timing.completedAt };
  });
}
