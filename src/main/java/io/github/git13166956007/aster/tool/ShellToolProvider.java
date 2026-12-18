package io.github.git13166956007.aster.tool;

import io.github.git13166956007.aster.workspace.WorkspaceProfile;
import io.github.git13166956007.aster.workspace.WorkspaceRegistry;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Executes shell commands in the active workspace. Commands are shell-expanded
 * (`sh -c`) but cannot leave the workspace as their working directory. Execution
 * requires tool approval and is bounded by the workspace timeout and output limits.
 */
public final class ShellToolProvider implements AutoCloseable {
    private static final String SOURCE = "shell";
    private static final int MAX_COMMAND_LENGTH = 65_536;
    private final WorkspaceRegistry workspaces;
    private final ObjectMapper objectMapper;
    private final ExecutorService readers = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "aster-shell-reader");
        thread.setDaemon(true);
        return thread;
    });

    public ShellToolProvider(WorkspaceRegistry workspaces, ObjectMapper objectMapper) {
        this.workspaces = Objects.requireNonNull(workspaces, "workspaces");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
    }

    public void register(ToolRegistry registry) {
        ObjectNode schema = objectMapper.createObjectNode();
        schema.put("type", "object");
        ObjectNode properties = schema.putObject("properties");
        properties.putObject("command").put("type", "string")
                .put("description", "Shell command to execute.");
        properties.putObject("workingDir").put("type", "string")
                .put("description", "Optional workspace-relative directory.");
        properties.putObject("timeoutSeconds").put("type", "integer").put("minimum", 1);
        schema.putArray("required").add("command");

        registry.registerExternal(new ToolDefinition("shell_exec",
                "Execute a shell command in the active workspace with `sh -c`. "
                        + "Supports pipes, redirects, and shell syntax. "
                        + "Commands require approval, run only when the workspace is writable, "
                        + "and are limited by the workspace timeout and output size.", schema),
                this::execute, SOURCE, true);
    }

    private String execute(JsonNode arguments) throws Exception {
        if (arguments == null || !arguments.isObject()) {
            throw new IllegalArgumentException("shell_exec arguments must be an object");
        }
        String command = arguments.path("command").asText(null);
        if (command == null || command.isBlank()) throw new IllegalArgumentException("command is required");
        if (command.length() > MAX_COMMAND_LENGTH) {
            throw new IllegalArgumentException("command is too long");
        }

        WorkspaceProfile profile = workspaces.active();
        if (!profile.writeEnabled()) {
            throw new IllegalStateException("shell commands require a writable workspace");
        }
        Path root = Path.of(profile.directory()).toRealPath();
        Path workingDir = resolveWorkingDirectory(root, arguments.path("workingDir").asText("."));
        int timeoutSeconds = arguments.path("timeoutSeconds").asInt(
                Math.min(60, profile.maxProcessTimeoutSeconds()));
        if (timeoutSeconds < 1 || timeoutSeconds > profile.maxProcessTimeoutSeconds()) {
            throw new IllegalArgumentException("timeoutSeconds must be between 1 and "
                    + profile.maxProcessTimeoutSeconds());
        }

        ProcessBuilder processBuilder = new ProcessBuilder(List.of("sh", "-c", command));
        processBuilder.directory(workingDir.toFile());
        processBuilder.redirectErrorStream(true);
        Process process = processBuilder.start();
        Future<ProcessOutput> output = readers.submit(
                () -> readOutput(process.getInputStream(), profile.maxProcessOutputBytes()));
        try {
            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) destroyProcess(process);
            ProcessOutput captured = output.get(5, TimeUnit.SECONDS);

            ObjectNode result = objectMapper.createObjectNode();
            result.put("command", command);
            result.put("workingDir", relative(root, workingDir));
            result.put("exitCode", finished ? process.exitValue() : -1);
            result.put("timedOut", !finished);
            result.put("truncated", captured.truncated());
            result.put("output", captured.text());
            return objectMapper.writeValueAsString(result);
        } catch (InterruptedException exception) {
            output.cancel(true);
            destroyProcess(process);
            Thread.currentThread().interrupt();
            throw exception;
        } catch (Exception exception) {
            output.cancel(true);
            destroyProcess(process);
            throw exception;
        }
    }

    private static Path resolveWorkingDirectory(Path root, String value) throws IOException {
        if (value == null || value.isBlank()) value = ".";
        Path candidate = Path.of(value);
        if (candidate.isAbsolute()) {
            throw new IllegalArgumentException("absolute workingDir paths are not allowed");
        }
        Path resolved = root.resolve(candidate).normalize();
        if (!resolved.startsWith(root) || !Files.isDirectory(resolved)) {
            throw new IllegalArgumentException("workingDir must be a directory inside the workspace");
        }
        Path real = resolved.toRealPath();
        if (!real.startsWith(root)) {
            throw new IllegalArgumentException("workingDir escapes configured workspace root");
        }
        return real;
    }

    private static ProcessOutput readOutput(InputStream input, long maxOutputBytes) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        long remaining = maxOutputBytes;
        boolean truncated = false;
        int read;
        while ((read = input.read(buffer)) != -1) {
            if (remaining > 0) {
                int kept = (int) Math.min(remaining, read);
                output.write(buffer, 0, kept);
                remaining -= kept;
                if (kept < read) truncated = true;
            } else {
                truncated = true;
            }
        }
        return new ProcessOutput(output.toString(StandardCharsets.UTF_8), truncated);
    }

    private static void destroyProcess(Process process) {
        process.descendants().forEach(child -> child.destroyForcibly());
        process.destroyForcibly();
        try { process.waitFor(2, TimeUnit.SECONDS); }
        catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
    }

    private static String relative(Path root, Path path) {
        String value = root.relativize(path).toString();
        return value.isEmpty() ? "." : value;
    }

    @Override
    public void close() {
        readers.shutdownNow();
    }

    private record ProcessOutput(String text, boolean truncated) {
    }
}
