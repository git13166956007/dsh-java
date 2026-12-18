package io.github.git13166956007.aster.attachment;

import io.github.git13166956007.aster.security.TenantContext;
import io.github.git13166956007.aster.tool.ToolExecutionContext;
import io.github.git13166956007.aster.tool.ToolRegistry;
import io.github.git13166956007.aster.workspace.InMemoryWorkspaceStore;
import io.github.git13166956007.aster.workspace.WorkspaceRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

class ArtifactToolProviderTest {
    @TempDir Path temp;
    private final ObjectMapper mapper = new ObjectMapper();
    private static final String CONVERSATION = "7b2df7a4-3035-4524-a3fa-b951f0388277";
    private static final byte[] PNG = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=");

    @Test
    void publishesStableCopyAndRejectsPathsOutsideWorkspace() throws Exception {
        Path root = Files.createDirectory(temp.resolve("workspace"));
        Path original = Files.write(root.resolve("picture.png"), PNG);
        Path outside = Files.write(temp.resolve("outside.png"), PNG);
        var attachments = new AttachmentService(temp.resolve("uploads"), mapper);
        var workspaces = new WorkspaceRegistry(new InMemoryWorkspaceStore(), root.toString(), 1000000, 1000000, true, 60, 1000000, Set.of());
        var tools = new ToolRegistry();
        new ArtifactToolProvider(workspaces, attachments, mapper).register(tools);
        var args = mapper.createObjectNode().put("path", "picture.png");
        assertThrows(IllegalArgumentException.class, () -> tools.execute("publish_artifact", args));
        ToolExecutionContext.set(new ToolExecutionContext.Context("run", CONVERSATION, "agent", "chat"));
        try {
            var result = mapper.readTree(tools.execute("publish_artifact", args));
            assertEquals("chat_artifact", result.path("type").asText());
            String id = result.path("attachment").path("fileId").asText();
            assertEquals(1, attachments.resolve(CONVERSATION, java.util.List.of(id)).size());
            Files.delete(original);
            assertArrayEquals(PNG, attachments.read(id));
            assertThrows(IllegalArgumentException.class, () -> tools.execute("publish_artifact", mapper.createObjectNode().put("path", outside.toString())));
            Path link = Files.createSymbolicLink(root.resolve("link.png"), outside);
            assertThrows(IllegalArgumentException.class, () -> tools.execute("publish_artifact", mapper.createObjectNode().put("path", link.toString())));
            TenantContext.set("other");
            assertThrows(IllegalStateException.class, () -> tools.execute("publish_artifact", args));
            assertThrows(IllegalArgumentException.class, () -> attachments.read(id));
        } finally {
            TenantContext.clear();
            ToolExecutionContext.clear();
        }
    }
}
