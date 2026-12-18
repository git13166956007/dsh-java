package io.github.git13166956007.aster.agent;

import io.github.git13166956007.aster.run.RunKind;

public record AgentRunContext(
        String parentRunId,
        RunKind kind,
        String conversationId,
        String planId,
        String stepId,
        String agentId,
        String scopeId,
        String requestedRunId,
        java.util.List<io.github.git13166956007.aster.attachment.ChatAttachment> attachments) {
    public AgentRunContext(String parentRunId, RunKind kind, String conversationId,
                           String planId, String stepId, String agentId, String scopeId, String requestedRunId) {
        this(parentRunId, kind, conversationId, planId, stepId, agentId, scopeId, requestedRunId, java.util.List.of());
    }
    public AgentRunContext(String parentRunId, RunKind kind, String conversationId,
                           String planId, String stepId, String agentId, String scopeId) {
        this(parentRunId, kind, conversationId, planId, stepId, agentId, scopeId, null);
    }
    public AgentRunContext(String parentRunId, RunKind kind, String conversationId,
                           String planId, String stepId, String agentId) {
        this(parentRunId, kind, conversationId, planId, stepId, agentId, null);
    }
    public AgentRunContext {
        if (kind == null) kind = RunKind.AGENT;
        attachments = attachments == null ? java.util.List.of() : java.util.List.copyOf(attachments);
    }

    public static AgentRunContext standalone() {
        return new AgentRunContext(null, RunKind.AGENT, null, null, null, null, null);
    }

    public static AgentRunContext chat(String conversationId, String agentId) {
        return new AgentRunContext(null, RunKind.CHAT, conversationId, null, null, agentId, null);
    }

    public static AgentRunContext child(String parentRunId, RunKind kind, String conversationId,
                                        String planId, String stepId, String agentId) {
        return new AgentRunContext(parentRunId, kind, conversationId, planId, stepId, agentId, null);
    }

    public AgentRunContext withScopeId(String nextScopeId) {
        return new AgentRunContext(parentRunId, kind, conversationId, planId, stepId, agentId, nextScopeId, requestedRunId, attachments);
    }

    public AgentRunContext withRequestedRunId(String runId) {
        return new AgentRunContext(parentRunId, kind, conversationId, planId, stepId, agentId, scopeId, runId, attachments);
    }

    public AgentRunContext withAttachments(java.util.List<io.github.git13166956007.aster.attachment.ChatAttachment> files) {
        return new AgentRunContext(parentRunId, kind, conversationId, planId, stepId, agentId, scopeId, requestedRunId, files);
    }
}
