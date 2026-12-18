package io.github.git13166956007.aster.agent;

import tools.jackson.databind.JsonNode;

public record PendingToolApproval(String toolCallId, String toolName, JsonNode arguments, String delegatedRunId) {
    public PendingToolApproval(String toolCallId, String toolName, JsonNode arguments) {
        this(toolCallId, toolName, arguments, null);
    }
}
