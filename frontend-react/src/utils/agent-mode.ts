/** The mode names accepted by the chat API. */
export type AgentMode = "chat" | "planning" | "execution";

export function agentMode(value?: string | null): AgentMode {
  switch (value?.toLowerCase()) {
    case "planning": return "planning";
    case "execution": return "execution";
    default: return "chat";
  }
}
