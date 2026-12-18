package io.github.git13166956007.aster.attachment;

import io.github.git13166956007.aster.tool.ToolDefinition;
import io.github.git13166956007.aster.tool.ToolExecutionContext;
import io.github.git13166956007.aster.tool.ToolRegistry;
import io.github.git13166956007.aster.workspace.WorkspaceProfile;
import io.github.git13166956007.aster.workspace.WorkspaceRegistry;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/** Publishes a workspace file as a tenant- and conversation-scoped chat artifact. */
public final class ArtifactToolProvider {
    private static final int MAX_BYTES = 10 * 1024 * 1024;
    private final WorkspaceRegistry workspaces;
    private final AttachmentService attachments;
    private final ObjectMapper mapper;

    public ArtifactToolProvider(WorkspaceRegistry workspaces, AttachmentService attachments, ObjectMapper mapper) {
        this.workspaces = workspaces;
        this.attachments = attachments;
        this.mapper = mapper;
    }

    public void register(ToolRegistry registry) {
        ObjectNode schema = mapper.createObjectNode();
        schema.put("type", "object");
        schema.putObject("properties").putObject("path").put("type", "string")
                .put("description", "Path to a PNG, JPEG, GIF, WebP or UTF-8 text file inside the active workspace.");
        schema.putArray("required").add("path");
        registry.registerExternal(new ToolDefinition("publish_artifact", "Publish a generated workspace file to the current chat for preview and download. Use this after creating an image or text file; the chat displays it automatically.", schema), this::publish, "artifact", false);
    }

    private String publish(JsonNode args) throws Exception {
        var context = ToolExecutionContext.current();
        if (context == null || context.conversationId() == null || context.conversationId().isBlank())
            throw new IllegalArgumentException("发布产物需要当前聊天会话");
        String value = args.path("path").asText("");
        if (value.isBlank()) throw new IllegalArgumentException("缺少文件路径");
        WorkspaceProfile profile = workspaces.list().stream().filter(WorkspaceProfile::enabled)
                .filter(WorkspaceProfile::active).findFirst()
                .orElseThrow(() -> new IllegalStateException("没有可用的工作区"));
        Path root = Path.of(profile.directory()).toRealPath();
        Path supplied = Path.of(value);
        Path path = (supplied.isAbsolute() ? supplied : root.resolve(supplied)).toRealPath();
        if (!path.startsWith(root) || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new IllegalArgumentException("只能发布当前工作区内的普通文件");
        if (Files.size(path) > MAX_BYTES) throw new IllegalArgumentException("文件不能超过 10 MB");
        byte[] bytes;
        try (var input = Files.newInputStream(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            bytes = input.readNBytes(MAX_BYTES + 1);
        }
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("文件不能超过 10 MB");
        ChatAttachment file = attachments.save(context.conversationId(), path.getFileName().toString(), null, bytes);
        ObjectNode result = mapper.createObjectNode();
        result.put("type", "chat_artifact");
        result.set("attachment", mapper.valueToTree(file));
        return mapper.writeValueAsString(result);
    }
}
