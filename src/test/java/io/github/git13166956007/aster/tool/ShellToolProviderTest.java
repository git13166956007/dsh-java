package io.github.git13166956007.aster.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.git13166956007.aster.workspace.InMemoryWorkspaceStore;
import io.github.git13166956007.aster.workspace.WorkspaceRegistry;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class ShellToolProviderTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @TempDir
    Path root;

    @Test
    void registersShellExecWithApprovalAndRunsInsideTheWorkspace() throws Exception {
        Fixture fixture = fixture(true, 1024);
        ToolRegistry registry = fixture.registry();
        try (ShellToolProvider ignored = fixture.provider()) {
            JsonNode arguments = MAPPER.readTree("{\"command\":\"printf hello\"}");
            assertThrows(ToolApprovalRequiredException.class,
                    () -> registry.execute("shell_exec", arguments));

            JsonNode result = MAPPER.readTree(
                    registry.executeApproved("shell_exec", arguments, null));
            assertEquals(0, result.path("exitCode").asInt());
            assertEquals("hello", result.path("output").asText());
            assertFalse(result.path("timedOut").asBoolean());
            assertTrue(registry.requiresApproval("shell_exec"));
        }
    }

    @Test
    void rejectsWorkingDirectoriesOutsideTheWorkspaceAndReadOnlyWorkspaces() throws Exception {
        Fixture writableFixture = fixture(true, 1024);
        ToolRegistry writable = writableFixture.registry();
        try (ShellToolProvider ignored = writableFixture.provider()) {
            assertThrows(IllegalArgumentException.class, () -> writable.executeApproved("shell_exec",
                    MAPPER.readTree("{\"command\":\"pwd\",\"workingDir\":\"..\"}"), null));
        }

        Fixture readOnlyFixture = fixture(false, 1024);
        ToolRegistry readOnly = readOnlyFixture.registry();
        try (ShellToolProvider ignored = readOnlyFixture.provider()) {
            assertThrows(IllegalStateException.class, () -> readOnly.executeApproved("shell_exec",
                    MAPPER.readTree("{\"command\":\"pwd\"}"), null));
        }
    }

    @Test
    void boundsOutputAndTimeout() throws Exception {
        Fixture fixture = fixture(true, 4);
        ToolRegistry registry = fixture.registry();
        try (ShellToolProvider ignored = fixture.provider()) {
            JsonNode truncated = MAPPER.readTree(registry.executeApproved("shell_exec",
                    MAPPER.readTree("{\"command\":\"printf 123456789\"}"), null));
            assertEquals("1234", truncated.path("output").asText());
            assertTrue(truncated.path("truncated").asBoolean());

            JsonNode timedOut = MAPPER.readTree(registry.executeApproved("shell_exec",
                    MAPPER.readTree("{\"command\":\"sleep 5\",\"timeoutSeconds\":1}"), null));
            assertTrue(timedOut.path("timedOut").asBoolean());
            assertEquals(-1, timedOut.path("exitCode").asInt());
        }
    }

    private Fixture fixture(boolean writeEnabled, long maxOutputBytes) {
        ToolRegistry registry = new ToolRegistry();
        WorkspaceRegistry workspaces = new WorkspaceRegistry(new InMemoryWorkspaceStore(), root.toString(),
                1_000_000, 1_000_000, writeEnabled, 5, maxOutputBytes, Set.of());
        ShellToolProvider provider = new ShellToolProvider(workspaces, MAPPER);
        provider.register(registry);
        return new Fixture(registry, provider);
    }

    private record Fixture(ToolRegistry registry, ShellToolProvider provider) {
    }
}
