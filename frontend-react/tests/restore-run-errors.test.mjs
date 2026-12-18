import { test } from "node:test";
import { deepStrictEqual } from "node:assert/strict";
import { restoreRunErrors } from "../src/utils/restore-run-errors.ts";

const run = (id, status, time, extra = {}) => ({ id, kind: "CHAT", status, startedAt: `2026-01-01T00:00:0${time}Z`, ...extra });
const user = (id) => ({ id, role: "user", content: id });
const assistant = (id, content) => ({ id, role: "assistant", content });

test("restores each failure using its persisted run ID", () => {
  const messages = [{ ...user("first"), runId: "a" }, { ...user("second"), runId: "b" }, { ...user("third"), runId: "ok" }, assistant("answer", "done")];
  const runs = [run("ok", "COMPLETED", 3, { output: "done" }), run("b", "FAILED", 2), run("a", "FAILED", 1, { error: "model unavailable" })];
  deepStrictEqual(restoreRunErrors(messages, runs).map((message) => message.content),
    ["first", "model unavailable", "second", "流式请求失败", "third", "done"]);
});

test("does not associate errors when run history is incomplete or answers disagree", () => {
  const messages = [user("first"), user("second"), assistant("answer", "done")];
  deepStrictEqual(restoreRunErrors(messages, [run("a", "FAILED", 1)]), messages);
  deepStrictEqual(restoreRunErrors(messages, [run("a", "FAILED", 1), run("b", "COMPLETED", 2, { output: "different" })]), messages);
  deepStrictEqual(restoreRunErrors(messages, [run("a", "FAILED", 1), run("b", "COMPLETED", 1, { output: "done" })]), messages);
});

test("ignores subagent runs and keeps failed-turn process messages before the error", () => {
  const messages = [{ ...user("first"), runId: "a" }, assistant("process", "partial")];
  const runs = [run("child", "FAILED", 2, { parentRunId: "a" }), run("a", "FAILED", 1, { error: "failed" })];
  deepStrictEqual(restoreRunErrors(messages, runs).map((message) => message.content), ["first", "partial", "failed"]);
});

test("uses stable run association even when old history has missing runs", () => {
  const messages = [user("old"), { ...user("new"), runId: "new-run" }];
  const runs = [run("new-run", "FAILED", 2, { error: "interrupted" })];
  deepStrictEqual(restoreRunErrors(messages, runs).map((message) => message.content),
    ["old", "new", "interrupted"]);
});
