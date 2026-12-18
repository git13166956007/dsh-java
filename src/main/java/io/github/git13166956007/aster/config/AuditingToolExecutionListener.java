package io.github.git13166956007.aster.config;

import io.github.git13166956007.aster.security.AuditLogger;
import io.github.git13166956007.aster.security.Principal;
import io.github.git13166956007.aster.tool.ToolExecutionListener;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.JsonNodeFactory;

/** Persists tool calls with secret-safe argument summaries. */
final class AuditingToolExecutionListener implements ToolExecutionListener {
    private final AuditLogger auditLogger;
    private final ObjectMapper objectMapper;

    AuditingToolExecutionListener(AuditLogger auditLogger, ObjectMapper objectMapper) {
        this.auditLogger = auditLogger;
        this.objectMapper = objectMapper == null ? new ObjectMapper() : objectMapper;
    }

    @Override
    public void onAllowed(Principal principal, String toolName, JsonNode arguments) {
        auditLogger.logAllowed(principal, "TOOL_EXECUTE", "tool", toolName, summary(arguments));
    }

    @Override
    public void onDenied(Principal principal, String toolName, JsonNode arguments, String reason) {
        auditLogger.logDenied(principal, "TOOL_EXECUTE", "tool", toolName,
                reason + " " + summary(arguments));
    }

    @Override
    public void onApprovalRequired(Principal principal, String toolName, JsonNode arguments) {
        auditLogger.log(principal, "TOOL_APPROVAL_REQUIRED", "tool", toolName, "PENDING", summary(arguments));
    }

    @Override
    public void onFailed(Principal principal, String toolName, JsonNode arguments, String reason) {
        auditLogger.log(principal, "TOOL_EXECUTE", "tool", toolName, "FAILED",
                (reason == null ? "execution failed" : reason) + " " + summary(arguments));
    }

    private String summary(JsonNode arguments) {
        ObjectNode result = objectMapper.createObjectNode();
        if (arguments != null && arguments.isObject()) {
            arguments.properties().forEach(entry -> result.set(entry.getKey(), scalar(entry.getValue())));
        }
        return objectMapper.writeValueAsString(result);
    }

    private JsonNode scalar(JsonNode value) {
        if (value == null || value.isNull()) return JsonNodeFactory.instance.nullNode();
        if (isSecretField(value)) return JsonNodeFactory.instance.textNode("[REDACTED]");
        if (value.isValueNode()) return value.deepCopy();
        if (value.isArray() && !value.isEmpty()) return scalar(value.get(0));
        return JsonNodeFactory.instance.textNode("[COMPLEX]");
    }

    private boolean isSecretField(JsonNode value) {
        return value != null && value.isTextual() && value.asString("").matches("(?i).*(bearer |api[_-]?key|secret|password).*");
    }
}
