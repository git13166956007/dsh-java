export function parseToolEvent(payload: string): { id?: string; name: string; details: string } {
  try {
    const value = JSON.parse(payload);
    if (value && value.version === 1 && typeof value.name === "string") {
      return {
        id: typeof value.toolCallId === "string" ? value.toolCallId : undefined,
        name: value.name,
        details: typeof value.result === "string" ? value.result : JSON.stringify(value.arguments ?? {}),
      };
    }
  } catch {
    // Legacy or other producers can still send a name followed by details.
  }
  const separator = payload.indexOf(" ");
  if (separator < 0) return { name: payload || "tool", details: "" };
  return { name: payload.slice(0, separator) || "tool", details: payload.slice(separator + 1) };
}

export function pendingToolIndex(
  steps: Array<{ id: string; kind: string; label: string; result?: string | null }>,
  tool: { id?: string; name: string },
): number {
  return steps.findLastIndex((step) => step.kind === "tool" && step.result == null
    && (tool.id ? step.id === tool.id : step.label === tool.name));
}
