package io.github.git13166956007.aster.run;

import io.github.git13166956007.aster.security.TenantContext;
import java.time.Instant;
import java.util.UUID;

public final class ChatTurnManager {
    private final ChatTurnStore store;

    public ChatTurnManager(ChatTurnStore store) {
        this.store = store;
    }

    public java.util.List<ChatTurnData> list(String conversationId) throws Exception {
        return store.list(conversationId);
    }

    public ClaimResult claim(String conversationId, String requestId, String requestHash, String requestedRunId) {
        if (conversationId == null || requestId == null || requestId.isBlank()) {
            throw new IllegalArgumentException("conversationId and requestId are required");
        }
        try {
            ChatTurnData existing = store.find(conversationId, requestId);
            if (existing != null) {
                if (!existing.requestHash().equals(requestHash)) {
                    throw new RequestConflictException("request id was already used with different content: " + requestId);
                }
                return new ClaimResult(existing, true);
            }
            Instant now = Instant.now();
            ChatTurnData created = new ChatTurnData(UUID.randomUUID().toString(), TenantContext.get(),
                    conversationId, requestId, requestHash, "RUNNING", requestedRunId, now, now);
            try {
                store.insert(created);
                return new ClaimResult(created, false);
            } catch (Exception duplicate) {
                ChatTurnData raced = store.find(conversationId, requestId);
                if (raced == null) throw duplicate;
                if (!raced.requestHash().equals(requestHash)) {
                    throw new RequestConflictException("request id was already used with different content: " + requestId);
                }
                return new ClaimResult(raced, true);
            }
        } catch (RequestConflictException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalStateException("failed to claim chat turn", exception);
        }
    }

    public void updateRootRun(String turnId, String rootRunId, String status) {
        if (turnId == null) return;
        try {
            store.updateRootRun(turnId, rootRunId, status);
        } catch (Exception exception) {
            throw new IllegalStateException("failed to update chat turn", exception);
        }
    }

    public record ClaimResult(ChatTurnData turn, boolean duplicate) {
    }

    public static final class RequestConflictException extends RuntimeException {
        public RequestConflictException(String message) {
            super(message);
        }
    }
}
