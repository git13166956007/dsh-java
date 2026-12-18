import type { RunSummary } from "./api";

type Message = { id: string; role: "user" | "assistant"; content: string; error?: boolean; runId?: string };

// Only associate an error when the persisted user message has a stable run ID.
export function restoreRunErrors<T extends Message>(messages: T[], runs: RunSummary[]): Array<T | Message> {
  const chatRuns = runs.filter((run) => run.kind?.toUpperCase() === "CHAT" && !run.parentRunId)
    .sort((a, b) => String(a.startedAt || "").localeCompare(String(b.startedAt || "")));
  const userIndexes = messages.flatMap((message, index) => message.role === "user" ? [index] : []);

  const result: Array<T | Message> = [];
  let turn = -1;
  for (let i = 0; i < messages.length; i += 1) {
    const message = messages[i];
    if (message.role === "user") turn += 1;
    result.push(message);
    if (turn >= 0 && (i === messages.length - 1 || messages[i + 1].role === "user")) {
      const runId = messages[userIndexes[turn]]?.runId;
      const run = runId ? chatRuns.find((candidate) => candidate.id === runId) : undefined;
      if (run?.status?.toUpperCase() === "FAILED") {
        result.push({ id: `run-error-${run.id}`, role: "assistant", content: run.error || run.errorText || "流式请求失败", error: true });
      }
    }
  }
  return result;
}
