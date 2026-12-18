import { test } from "node:test";
import { deepStrictEqual, equal } from "node:assert/strict";
import { parseToolEvent, pendingToolIndex } from "../src/utils/tool-events.ts";

test("matches results and approvals to the exact tool call ID", () => {
  const steps = [
    { id: "first", kind: "tool", label: "search", result: null },
    { id: "second", kind: "tool", label: "search", result: null },
  ];
  const call = parseToolEvent(JSON.stringify({ version: 1, toolCallId: "first", name: "search", arguments: { q: "x" } }));
  equal(call.id, "first");
  equal(pendingToolIndex(steps, call), 0);
  const result = parseToolEvent(JSON.stringify({ version: 1, toolCallId: "second", name: "search", result: "found" }));
  equal(result.details, "found");
  equal(pendingToolIndex(steps, result), 1);
  equal(pendingToolIndex(steps, { id: "unknown", name: "search" }), -1);
  deepStrictEqual(parseToolEvent("search {\"q\":1}"), { name: "search", details: "{\"q\":1}" });
});
