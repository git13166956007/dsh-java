package io.github.git13166956007.aster.tool;

import io.github.git13166956007.aster.workspace.WorkspaceProfile;
import io.github.git13166956007.aster.workspace.WorkspaceRegistry;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Registers read-only Git tools bound to a workspace directory.
 * Tools: workspace_git_diff, workspace_git_status, workspace_git_log
 */
public final class GitToolProvider {
    private final WorkspaceRegistry workspaces;
    private final ObjectMapper objectMapper;

    public GitToolProvider(WorkspaceRegistry workspaces, ObjectMapper objectMapper) {
        this.workspaces = workspaces;
        this.objectMapper = objectMapper;
    }

    public void register(ToolRegistry registry) {
        // --- workspace_git_status ---
        ObjectNode statusSchema = objectMapper.createObjectNode();
        statusSchema.put("type", "object");
        statusSchema.putObject("properties");
        statusSchema.putArray("required");

        registry.register(new ToolDefinition(
                "workspace_git_status",
                "Show the working tree status (git status --short). "
                        + "Returns modified, added, deleted, and untracked files in the active workspace.",
                statusSchema), arguments -> runGit("status", "--short"));

        // --- workspace_git_diff ---
        ObjectNode diffSchema = objectMapper.createObjectNode();
        diffSchema.put("type", "object");
        ObjectNode stagedProp = diffSchema.putObject("staged");
        stagedProp.put("type", "boolean");
        stagedProp.put("description", "Show staged changes instead of unstaged. Default false.");
        ObjectNode fileProp = diffSchema.putObject("file");
        fileProp.put("type", "string");
        fileProp.put("description", "Optional: diff only this file or directory.");
        
        registry.register(new ToolDefinition(
                "workspace_git_diff",
                "Show changes in the working tree (git diff). "
                        + "Use staged=true for staged changes. "
                        + "Returns a unified diff up to 500 lines.",
                diffSchema), arguments -> {
            boolean staged = arguments.path("staged").asBoolean(false);
            String file = arguments.path("file").asText(null);
            List<String> args = new ArrayList<>();
            args.add("diff");
            if (staged) args.add("--staged");
            if (file != null && !file.isBlank()) args.add(file);
            return runGit(args.toArray(new String[0]));
        });

        // --- workspace_git_log ---
        ObjectNode logSchema = objectMapper.createObjectNode();
        logSchema.put("type", "object");
        ObjectNode countProp = logSchema.putObject("count");
        countProp.put("type", "integer");
        countProp.put("description", "Number of recent commits (1-50, default 10).");
        
        registry.register(new ToolDefinition(
                "workspace_git_log",
                "Show recent commit history (git log --oneline). "
                        + "Returns one commit per line: hash message.",
                logSchema), arguments -> {
            int count = Math.max(1, Math.min(50, arguments.path("count").asInt(10)));
            return runGit("log", "--oneline", "-n", String.valueOf(count));
        });
    }

    private String runGit(String... args) {
        WorkspaceProfile active = workspaces.active();
        if (active == null) return "error: no active workspace";
        Path root = Path.of(active.directory()).toAbsolutePath().normalize();

        List<String> command = new ArrayList<>();
        command.add("git");
        for (String arg : args) command.add(arg);

        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(root.toFile());
            pb.redirectErrorStream(true);
            Process process = pb.start();

            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                int lines = 0;
                while ((line = reader.readLine()) != null && lines < 500) {
                    output.append(line).append('\n');
                    lines++;
                }
            }

            boolean finished = process.waitFor(30, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return "error: git command timed out";
            }

            String result = output.toString().stripTrailing();
            return result.isEmpty() ? "(no output)" : result;
        } catch (Exception e) {
            return "error running git: " + e.getMessage();
        }
    }
}
