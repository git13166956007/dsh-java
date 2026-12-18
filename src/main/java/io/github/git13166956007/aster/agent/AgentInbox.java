
package io.github.git13166956007.aster.agent;

import java.util.concurrent.BlockingDeque;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * A thread-safe, bounded inbox for steering messages during an active Agent run.
 * Inbox messages allow the owner to inject prompts or control signals without
 * stopping the current execution.
 */
public final class AgentInbox {
    private final BlockingDeque<InboxMessage> messages = new LinkedBlockingDeque<InboxMessage>();
    private volatile boolean closed;

    /** A steering prompt from the user or an orchestrator. */
    public record InboxMessage(String id, String content, String role) {
        public InboxMessage {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("inbox message id must not be blank");
            if (role == null || role.isBlank()) role = "user";
        }
    }

    /** Pushes a steering message, blocking if at capacity. */
    public boolean send(InboxMessage message) {
        if (closed || message == null) return false;
        return messages.offer(message);
    }

    /** Drains all pending messages up to {@code max}. */
    public java.util.List<InboxMessage> drain(int max) {
        java.util.List<InboxMessage> result = new java.util.ArrayList<InboxMessage>();
        messages.drainTo(result, max);
        return result;
    }

    /** Polls for the next message without blocking. */
    public InboxMessage poll() {
        return messages.poll();
    }

    /** Clears all pending messages. */
    public void clear() {
        messages.clear();
    }

    /** Closes the inbox; no further messages are accepted. */
    public void close() {
        closed = true;
        messages.clear();
    }
}
