package io.github.git13166956007.aster.agent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One turn in an Agent execution: model request → response → tool calls.
 * Multiple attempts may be recorded within a turn if a model call fails and retries.
 * Steps within a turn correspond to individual tool executions.
 */
public final class AgentTurn {
    private final String turnId;
    private final int turnNumber;
    private final List<TurnAttempt> attempts = new ArrayList<>();
    private final List<TurnStep> steps = new ArrayList<>();
    private TurnStatus status = TurnStatus.PENDING;
    private Instant startedAt;
    private Instant completedAt;

    public enum TurnStatus { PENDING, MODEL_CALLING, TOOL_EXECUTING, COMPLETED, FAILED }

    public AgentTurn(int turnNumber) {
        this.turnId = UUID.randomUUID().toString();
        this.turnNumber = turnNumber;
        this.startedAt = Instant.now();
    }

    public String turnId() { return turnId; }
    public int turnNumber() { return turnNumber; }
    public TurnStatus status() { return status; }
    public List<TurnAttempt> attempts() { return List.copyOf(attempts); }
    public List<TurnStep> steps() { return List.copyOf(steps); }
    public Instant startedAt() { return startedAt; }
    public Instant completedAt() { return completedAt; }

    public TurnAttempt beginAttempt(int attemptNumber) {
        status = TurnStatus.MODEL_CALLING;
        TurnAttempt attempt = new TurnAttempt(turnId, attemptNumber);
        attempts.add(attempt);
        return attempt;
    }

    public void modelResponseReceived() { status = TurnStatus.TOOL_EXECUTING; }

    public TurnStep addStep(ToolCall toolCall) {
        TurnStep step = new TurnStep(turnId, steps.size() + 1, toolCall);
        steps.add(step);
        return step;
    }

    public void complete() {
        status = TurnStatus.COMPLETED;
        completedAt = Instant.now();
    }

    public void fail() {
        status = TurnStatus.FAILED;
        completedAt = Instant.now();
    }

    /** A single model call attempt within a turn. */
    public static final class TurnAttempt {
        private final String attemptId;
        private final int number;
        private final Instant startedAt;
        private Instant completedAt;
        private String modelId;
        private long promptTokens;
        private long completionTokens;
        private boolean success;

        TurnAttempt(String turnId, int number) {
            this.attemptId = turnId + ":attempt:" + number;
            this.number = number;
            this.startedAt = Instant.now();
        }

        public String attemptId() { return attemptId; }
        public int number() { return number; }
        public Instant startedAt() { return startedAt; }
        public String modelId() { return modelId; }

        public void recordModelUsage(String mid, long pt, long ct) {
            this.modelId = mid; this.promptTokens = pt; this.completionTokens = ct;
        }

        public void succeed() { this.success = true; this.completedAt = Instant.now(); }
        public void fail() { this.success = false; this.completedAt = Instant.now(); }
    }

    /** A single tool execution step within a turn. */
    public static final class TurnStep {
        private final String stepId;
        private final int number;
        private final ToolCall toolCall;
        private String result;
        private boolean success;
        private Instant startedAt;
        private Instant completedAt;

        TurnStep(String turnId, int number, ToolCall toolCall) {
            this.stepId = turnId + ":step:" + number;
            this.number = number;
            this.toolCall = toolCall;
            this.startedAt = Instant.now();
        }

        public String stepId() { return stepId; }
        public int number() { return number; }
        public ToolCall toolCall() { return toolCall; }
        public String result() { return result; }

        public void complete(String r) {
            this.result = r; this.success = true; this.completedAt = Instant.now();
        }
        public void failResult(String r) {
            this.result = r; this.success = false; this.completedAt = Instant.now();
        }
    }
}
