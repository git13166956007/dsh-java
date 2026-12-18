package io.github.git13166956007.aster.run;

public interface ChatTurnStore {
    ChatTurnData find(String conversationId, String requestId) throws Exception;

    java.util.List<ChatTurnData> list(String conversationId) throws Exception;

    ChatTurnData insert(ChatTurnData turn) throws Exception;

    void updateRootRun(String turnId, String rootRunId, String status) throws Exception;
}
