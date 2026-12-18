package io.github.git13166956007.aster.sdk;

import java.util.Map;

public record ChatRequest(
        String message,
        String apiKey,
        String conversationId,
        String modelId,
        String agentId,
        String mode,
        String permissionMode) {

    public static ChatRequest of(String message) {
        return new ChatRequest(message, null, null, null, null, null, null);
    }

    public ChatRequest withConversation(String conversationId) {
        return new ChatRequest(message, apiKey, conversationId, modelId, agentId, mode, permissionMode);
    }

    public ChatRequest withModel(String modelId) {
        return new ChatRequest(message, apiKey, conversationId, modelId, agentId, mode, permissionMode);
    }
}
