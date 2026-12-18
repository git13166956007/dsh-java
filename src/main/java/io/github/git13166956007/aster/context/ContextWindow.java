package io.github.git13166956007.aster.context;

import io.github.git13166956007.aster.agent.ChatMessage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record ContextWindow(List<ChatMessage> messages, int estimatedTokens, int maxTokens, boolean truncated) {
    public ContextWindow {
        messages = Collections.unmodifiableList(new ArrayList<ChatMessage>(messages));
    }
}
