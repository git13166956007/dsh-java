package io.github.git13166956007.aster.agent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import io.github.git13166956007.aster.attachment.ChatAttachment;

public final class ChatMessage {
    public enum Role {
        SYSTEM("system"), USER("user"), ASSISTANT("assistant"), TOOL("tool");

        private final String value;

        Role(String value) {
            this.value = value;
        }

        public String value() {
            return value;
        }
    }

    private final Role role;
    private final String content;
    private final String reasoningContent;
    private final String toolCallId;
    private final List<ToolCall> toolCalls;
    private final List<ChatAttachment> attachments;
    private final List<String> imageDataUrls;

    private ChatMessage(Role role, String content, String reasoningContent, String toolCallId,
                        List<ToolCall> toolCalls) {
        this(role, content, reasoningContent, toolCallId, toolCalls, List.of(), List.of());
    }

    private ChatMessage(Role role, String content, String reasoningContent, String toolCallId,
                        List<ToolCall> toolCalls, List<ChatAttachment> attachments, List<String> imageDataUrls) {
        this.role = role;
        this.content = content;
        this.reasoningContent = reasoningContent;
        this.toolCallId = toolCallId;
        this.toolCalls = Collections.unmodifiableList(new ArrayList<ToolCall>(toolCalls));
        this.attachments = List.copyOf(attachments);
        this.imageDataUrls = List.copyOf(imageDataUrls);
    }

    public static ChatMessage system(String content) {
        return new ChatMessage(Role.SYSTEM, content, null, null, Collections.<ToolCall>emptyList());
    }

    public static ChatMessage user(String content) {
        return new ChatMessage(Role.USER, content, null, null, Collections.<ToolCall>emptyList());
    }

    public static ChatMessage user(String content, List<ChatAttachment> attachments) {
        return new ChatMessage(Role.USER, content, null, null, List.of(),
                attachments == null ? List.of() : attachments, List.of());
    }

    /** Materialized content is used only for the provider request, never for persistence. */
    public ChatMessage withModelContent(String resolvedText, List<String> images) {
        return new ChatMessage(role, resolvedText, reasoningContent, toolCallId, toolCalls, attachments, images);
    }

    public List<ChatAttachment> attachments() { return attachments; }
    public List<String> imageDataUrls() { return imageDataUrls; }

    public static ChatMessage assistant(String content, List<ToolCall> toolCalls) {
        return assistant(content, toolCalls, null);
    }

    public static ChatMessage assistant(String content, List<ToolCall> toolCalls, String reasoningContent) {
        return new ChatMessage(Role.ASSISTANT, content, reasoningContent, null, toolCalls);
    }

    public static ChatMessage tool(String toolCallId, String content) {
        return new ChatMessage(Role.TOOL, content, null, toolCallId, Collections.<ToolCall>emptyList());
    }

    public Role role() {
        return role;
    }

    public String content() {
        return content;
    }

    public String reasoningContent() {
        return reasoningContent;
    }

    public String toolCallId() {
        return toolCallId;
    }

    public List<ToolCall> toolCalls() {
        return toolCalls;
    }

    /**
     * Drops incomplete tool-call groups and orphan tool messages before a model request.
     * A provider must receive one tool message for every assistant tool call.
     */
    public static List<ChatMessage> normalizeForModel(List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) return List.of();
        List<ChatMessage> normalized = new ArrayList<ChatMessage>();
        for (int index = 0; index < messages.size();) {
            ChatMessage message = messages.get(index);
            if (message == null) {
                index++;
                continue;
            }
            if (message.role() == Role.TOOL) {
                index++;
                continue;
            }
            if (message.role() != Role.ASSISTANT || message.toolCalls().isEmpty()) {
                normalized.add(message);
                index++;
                continue;
            }

            int end = index + 1;
            Set<String> expected = new HashSet<String>();
            boolean valid = true;
            for (ToolCall call : message.toolCalls()) {
                if (call == null || call.id() == null || call.id().isBlank() || !expected.add(call.id())) {
                    valid = false;
                }
            }
            Set<String> received = new HashSet<String>();
            while (end < messages.size() && messages.get(end) != null
                    && messages.get(end).role() == Role.TOOL) {
                ChatMessage tool = messages.get(end);
                if (tool.toolCallId() == null || !expected.contains(tool.toolCallId())
                        || !received.add(tool.toolCallId())) {
                    valid = false;
                }
                end++;
            }
            if (received.size() != expected.size()) valid = false;
            if (valid) {
                normalized.add(message);
                normalized.addAll(messages.subList(index + 1, end));
            }
            index = end;
        }
        return Collections.unmodifiableList(normalized);
    }
}
