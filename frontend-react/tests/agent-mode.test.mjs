import { test } from "node:test";
import { equal } from "node:assert/strict";
import { agentMode } from "../src/utils/agent-mode.ts";

test("uses each agent's configured mode and falls back to chat for unknown modes", () => {
  equal(agentMode("CHAT"), "chat");
  equal(agentMode("PLANNING"), "planning");
  equal(agentMode("execution"), "execution");
  equal(agentMode(undefined), "chat");
  equal(agentMode("unexpected"), "chat");
});
