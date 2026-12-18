import { test } from "node:test";
import { deepStrictEqual, equal } from "node:assert/strict";
import { formatElapsed, matchReasoningTimings, matchRunTimings, matchToolTimings, timestamp } from "../src/utils/run-timing.ts";

test("formats elapsed time without losing subsecond executions", () => {
  equal(formatElapsed(850), "0.8 秒");
  equal(formatElapsed(65_000), "1 分 5 秒");
  equal(formatElapsed(3_661_000), "1 小时 1 分 1 秒");
  equal(timestamp("not a date"), undefined);
});

test("restores reasoning output duration only for matching text", () => {
  const steps = [{ kind: "reasoning", description: "先检查天气" }];
  const recorded = [{ kind: "reasoning", description: "先检查天气", startedAt: 100, completedAt: 600 }];
  equal(matchReasoningTimings(steps, recorded)[0].completedAt, 600);
  deepStrictEqual(matchReasoningTimings(steps, [{ ...recorded[0], description: "其他内容" }]), steps);
});

test("restores chat timings using run IDs, including identical answers", () => {
  const messages = [
    { role: "user", content: "问题" },
    { role: "assistant", content: "唯一回答", runId: "one" },
    { role: "assistant", content: "重复回答", runId: "two" },
    { role: "assistant", content: "重复回答", runId: "three" },
    { role: "assistant", content: "无效时间", runId: "four" },
    { role: "assistant", content: "唯一回答" },
  ];
  const start = "2026-01-01T00:00:00Z";
  const end = "2026-01-01T00:00:05Z";
  const run = (id, output, extra = {}) => ({ id, output, kind: "CHAT", status: "COMPLETED", startedAt: start, completedAt: end, ...extra });
  const result = matchRunTimings(messages, [
    run("one", "唯一回答"), run("two", "重复回答"), run("three", "重复回答"),
    run("four", "无效时间", { completedAt: "bad" }), run("child", "唯一回答", { parentRunId: "one" }),
  ]);
  equal(result[1].runId, "one");
  equal(result[1].completedAt - result[1].startedAt, 5000);
  equal(result[2].completedAt - result[2].startedAt, 5000);
  equal(result[3].completedAt - result[3].startedAt, 5000);
  equal(result[4].completedAt, undefined);
  equal(result[5].runId, undefined);
});

test("restores tool durations only when the recorded sequence matches", () => {
  const steps = [{ kind: "reasoning", label: "思考" }, { kind: "tool", label: "weather" }, { kind: "tool", label: "search" }];
  const recorded = [{ kind: "tool", label: "weather", startedAt: 1, completedAt: 101 }, { kind: "tool", label: "search", startedAt: 200, completedAt: 350 }];
  const matched = matchToolTimings(steps, recorded);
  equal(matched[1].completedAt - matched[1].startedAt, 100);
  equal(matched[2].completedAt - matched[2].startedAt, 150);
  deepStrictEqual(matchToolTimings(steps, [...recorded].reverse()), steps);
  deepStrictEqual(matchToolTimings(steps, recorded.slice(0, 1)), steps);
});
