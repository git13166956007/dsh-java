package io.github.git13166956007.aster.agent;

/** Well-defined Agent execution states with legal transitions. */
public enum AgentState {
    /** Initial state before any model call. */
    IDLE,

    /** Model request has been sent; waiting for response. */
    MODEL_CALLING,

    /** Model response received; executing tool calls. */
    TOOL_EXECUTING,

    /** A tool requires human approval; execution is paused. */
    WAITING_APPROVAL,

    /** A steering message has been received mid-execution. */
    STEERING,

    /** Run completed successfully. */
    COMPLETED,

    /** Run was explicitly cancelled. */
    CANCELLED,

    /** Run failed with an error. */
    FAILED;

    /** Returns whether the state is a terminal (non-recoverable) state. */
    public boolean terminal() {
        return this == COMPLETED || this == CANCELLED || this == FAILED;
    }

    /** Returns whether the state allows resuming after a pause. */
    public boolean resumable() {
        return this == WAITING_APPROVAL;
    }
}
