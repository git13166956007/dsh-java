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

// Run IDs are attached to user messages at persistence time and carried to
// their assistant projection; identical answers must not be used as identity.
export function matchRunTimings<T extends { role: string; content: string; runId?: string }>(messages: T[], runs: RunSummary[]): Array<T & { runId?: string; startedAt?: number; completedAt?: number }> {
  const byId = new Map(runs.map((run) => [run.id, run]));
  return messages.map((message) => {
    if (message.role !== "assistant" || !message.runId) return message;
    const run = byId.get(message.runId);
    if (!run || run.kind?.toUpperCase() !== "CHAT" || run.parentRunId) return message;
    const startedAt = timestamp(run.startedAt);
    const completedAt = timestamp(run.completedAt);
    if (startedAt == null || completedAt == null || completedAt < startedAt) return message;
    return { ...message, startedAt, completedAt };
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
