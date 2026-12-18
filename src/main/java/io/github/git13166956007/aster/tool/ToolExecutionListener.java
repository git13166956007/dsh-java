package io.github.git13166956007.aster.tool;

import io.github.git13166956007.aster.security.Principal;
import tools.jackson.databind.JsonNode;

/** Receives security-relevant tool execution outcomes. */
public interface ToolExecutionListener {
    void onAllowed(Principal principal, String toolName, JsonNode arguments);

    void onDenied(Principal principal, String toolName, JsonNode arguments, String reason);

    void onApprovalRequired(Principal principal, String toolName, JsonNode arguments);

    void onFailed(Principal principal, String toolName, JsonNode arguments, String reason);
}
