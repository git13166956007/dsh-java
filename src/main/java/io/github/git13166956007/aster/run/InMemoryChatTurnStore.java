package io.github.git13166956007.aster.run;

import io.github.git13166956007.aster.security.TenantContext;
import java.util.LinkedHashMap;
import java.util.Map;

public final class InMemoryChatTurnStore implements ChatTurnStore {
    private final Map<String, ChatTurnData> turns = new LinkedHashMap<String, ChatTurnData>();

    @Override
    public synchronized java.util.List<ChatTurnData> list(String conversationId) {
        return turns.values().stream().filter(turn -> TenantContext.get().equals(turn.tenantId())
                && conversationId.equals(turn.conversationId())).toList();
    }

    @Override
    public synchronized ChatTurnData find(String conversationId, String requestId) {
        for (ChatTurnData turn : turns.values()) {
            if (turn.tenantId().equals(TenantContext.get())
                    && turn.conversationId().equals(conversationId)
                    && turn.requestId().equals(requestId)) return turn;
        }
        return null;
    }

    @Override
    public synchronized ChatTurnData insert(ChatTurnData turn) {
        if (find(turn.conversationId(), turn.requestId()) != null) {
            throw new IllegalArgumentException("duplicate chat request: " + turn.requestId());
        }
        turns.put(turn.id(), turn);
        return turn;
    }

    @Override
    public synchronized void updateRootRun(String turnId, String rootRunId, String status) {
        ChatTurnData current = turns.get(turnId);
        if (current != null) turns.put(turnId, current.withRootRunId(rootRunId, status));
    }
}
