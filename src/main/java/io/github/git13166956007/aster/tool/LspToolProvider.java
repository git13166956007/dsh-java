package io.github.git13166956007.aster.tool;

import io.github.git13166956007.aster.workspace.WorkspaceProfile;
import io.github.git13166956007.aster.workspace.WorkspaceRegistry;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

public final class LspToolProvider {
    private final WorkspaceRegistry workspaces;
    private final ObjectMapper mapper;

    public LspToolProvider(WorkspaceRegistry workspaces, ObjectMapper mapper) {
        this.workspaces = workspaces; this.mapper = mapper;
    }

    public void register(ToolRegistry registry) {
        ObjectNode diagSchema = mapper.createObjectNode();
        diagSchema.put("type", "object");
        ObjectNode fileP = diagSchema.putObject("file");
        fileP.put("type", "string"); fileP.put("description", "File path relative to workspace root.");
                diagSchema.putArray("required").add("file");

        registry.register(new ToolDefinition("lsp_diagnostics",
                "Read compiler/linter diagnostics for a file by running available CLI tools "
                + "(javac for .java, tsc for .ts, eslint for .js/.ts, shellcheck for .sh, "
                + "and a generic grep-based check for other file types). Returns line-numbered diagnostics.",
                diagSchema), args -> {
            String file = args.path("file").asText();
            if (file == null || file.isBlank()) return "error: file required";
            return runDiagnostics(file);
        });

        ObjectNode symbolSchema = mapper.createObjectNode();
        symbolSchema.put("type", "object");
        ObjectNode qP = symbolSchema.putObject("query");
        qP.put("type", "string"); qP.put("description", "Symbol or pattern to search for.");
        ObjectNode patP = symbolSchema.putObject("filePattern");
        patP.put("type", "string"); patP.put("description", "File glob pattern (e.g. *.java).");
                symbolSchema.putArray("required").add("query");

        registry.register(new ToolDefinition("lsp_references",
                "Find references to a symbol across the workspace using grep-based search. "
                + "Returns file:line:content matches.", symbolSchema), args -> {
            String query = args.path("query").asText();
            if (query == null || query.isBlank()) return "error: query required";
            String filePat = args.path("filePattern").asText("*");
            return findReferences(query, filePat);
        });
    }

    private String runDiagnostics(String file) {
        WorkspaceProfile active = workspaces.active();
        if (active == null) return "error: no active workspace";
        Path root = Path.of(active.directory()).toAbsolutePath().normalize();
        Path target = root.resolve(file).normalize();
        if (!target.startsWith(root)) return "error: path escapes workspace";
        if (!java.nio.file.Files.exists(target)) return "error: file not found: " + file;

        String fileName = target.getFileName().toString();
        String[] cmd = diagnosticCommand(fileName);
        try {
            ProcessBuilder pb = new ProcessBuilder(List.of(cmd));
            pb.directory(root.toFile());
            if (cmd.length > 1) pb.command().add(target.toString());
            pb.redirectErrorStream(true);
            Process p = pb.start();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line; int lines = 0;
                while ((line = r.readLine()) != null && lines < 100) {
                    sb.append(line).append('\n'); lines++;
                }
            }
            p.waitFor(30, TimeUnit.SECONDS);
            String result = sb.toString().stripTrailing();
            return result.isEmpty() ? "No diagnostics found for " + file : result;
        } catch (Exception e) {
            return "diagnostic error: " + e.getMessage();
        }
    }

    private String[] diagnosticCommand(String fileName) {
        if (fileName.endsWith(".java")) return new String[]{"javac", "-Xlint:all"};
        if (fileName.endsWith(".ts") || fileName.endsWith(".tsx")) return new String[]{"npx", "tsc", "--noEmit"};
        if (fileName.endsWith(".js") || fileName.endsWith(".jsx")) return new String[]{"npx", "eslint"};
        if (fileName.endsWith(".sh")) return new String[]{"shellcheck"};
        if (fileName.endsWith(".py")) return new String[]{"python3", "-m", "py_compile"};
        if (fileName.endsWith(".rs")) return new String[]{"rustc", "--check"};
        if (fileName.endsWith(".go")) return new String[]{"go", "vet"};
        return new String[]{"cat"};
    }

    private String findReferences(String query, String filePattern) {
        WorkspaceProfile active = workspaces.active();
        if (active == null) return "error: no active workspace";
        Path root = Path.of(active.directory()).toAbsolutePath().normalize();
        try {
            List<String> cmd = new ArrayList<>(List.of("grep", "-rn", "-I", "--include=" + filePattern, query, "."));
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(root.toFile());
            pb.redirectErrorStream(true);
            Process p = pb.start();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line; int lines = 0;
                while ((line = r.readLine()) != null && lines < 100) {
                    sb.append(line).append('\n'); lines++;
                }
            }
            p.waitFor(15, TimeUnit.SECONDS);
            String result = sb.toString().stripTrailing();
            return result.isEmpty() ? "No references found for: " + query : result;
        } catch (Exception e) {
            return "reference search error: " + e.getMessage();
        }
    }
}
