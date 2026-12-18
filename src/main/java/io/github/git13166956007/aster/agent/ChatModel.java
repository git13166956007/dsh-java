package io.github.git13166956007.aster.agent;

import io.github.git13166956007.aster.tool.ToolDefinition;
import io.github.git13166956007.aster.model.ModelTokenizer;
import java.util.List;

public interface ChatModel {
    ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> tools) throws Exception;

    default ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> tools,
                                   String apiKey) throws Exception {
        return complete(messages, tools);
    }

    default ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> tools,
                                   String apiKey, String modelId) throws Exception {
        return complete(messages, tools, apiKey);
    }

    default ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> tools,
                                   String apiKey, String modelId, String reasoningEffort) throws Exception {
        if (reasoningEffort != null) throw new IllegalArgumentException("this model provider does not support per-request reasoning effort");
        return complete(messages, tools, apiKey, modelId);
    }

    default ModelResponse stream(List<ChatMessage> messages, List<ToolDefinition> tools,
                                 String apiKey, ModelStreamListener listener) throws Exception {
        return complete(messages, tools, apiKey);
    }

    default ModelResponse stream(List<ChatMessage> messages, List<ToolDefinition> tools,
                                 String apiKey, String modelId, ModelStreamListener listener) throws Exception {
        return stream(messages, tools, apiKey, listener);
    }

    default ModelResponse stream(List<ChatMessage> messages, List<ToolDefinition> tools,
                                 String apiKey, String modelId, String reasoningEffort,
                                 ModelStreamListener listener) throws Exception {
        if (reasoningEffort != null) throw new IllegalArgumentException("this model provider does not support per-request reasoning effort");
        return stream(messages, tools, apiKey, modelId, listener);
    }

    default ModelTokenizer tokenizer(String modelId) {
        return ModelTokenizer.approximate();
    }

    default int contextWindow(String modelId) {
        return 0;
    }
}
