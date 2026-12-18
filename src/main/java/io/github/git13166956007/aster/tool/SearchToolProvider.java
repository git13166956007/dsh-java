package io.github.git13166956007.aster.tool;
import io.github.git13166956007.aster.workspace.WorkspaceProfile;
import io.github.git13166956007.aster.workspace.WorkspaceRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Stream;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Registers file search tools (glob and text search) bound to a workspace directory.
 * Tools: workspace_search_files, workspace_search_content
 */
public final class SearchToolProvider {
    private final WorkspaceRegistry workspaces;
    private final ObjectMapper objectMapper;

    public SearchToolProvider(WorkspaceRegistry workspaces, ObjectMapper objectMapper) {
        this.workspaces = workspaces;
        this.objectMapper = objectMapper;
    }

    public void register(ToolRegistry registry) {
        ObjectNode noArgs = objectMapper.createObjectNode();
        noArgs.put("type", "object");

        // --- workspace_search_files ---
        ObjectNode searchFilesProps = objectMapper.createObjectNode();
        searchFilesProps.put("type", "object");
        ObjectNode patternProp = searchFilesProps.putObject("pattern");
        patternProp.put("type", "string");
        patternProp.put("description", "Glob pattern (e.g. **/*.java, *.md). Supports *, **, ?, [abc].");
        ObjectNode maxResultsProp = searchFilesProps.putObject("maxResults");
        maxResultsProp.put("type", "integer");
        maxResultsProp.put("description", "Maximum results to return (1-500).");
                ArrayNode required = searchFilesProps.putArray("required");
        required.add("pattern");

        registry.register(new ToolDefinition(
                "workspace_search_files",
                "Search for files in the active workspace using a glob pattern. "
                        + "Returns relative file paths matching the pattern. "
                        + "Use this to discover files by name, extension, or directory structure.",
                searchFilesProps), arguments -> {
            String pattern = arguments.path("pattern").asText();
            if (pattern == null || pattern.isBlank()) return "error: pattern is required";
            int maxResults = Math.max(1, Math.min(500, arguments.path("maxResults").asInt(500)));
            return searchFiles(pattern, maxResults);
        });

        // --- workspace_search_content ---
        ObjectNode searchContentProps = objectMapper.createObjectNode();
        searchContentProps.put("type", "object");
        ObjectNode queryProp = searchContentProps.putObject("query");
        queryProp.put("type", "string");
        queryProp.put("description", "Text or regex pattern to search for. Uses case-insensitive substring by default; prefix with regex: for regex mode.");
        ObjectNode filePatternProp = searchContentProps.putObject("filePattern");
        filePatternProp.put("type", "string");
        filePatternProp.put("description", "Optional glob to limit search to matching files (e.g. *.java).");
        ObjectNode maxResultsC = searchContentProps.putObject("maxResults");
        maxResultsC.put("type", "integer");
        maxResultsC.put("description", "Maximum results to return (1-200).");
        ObjectNode contextLinesProp = searchContentProps.putObject("contextLines");
        contextLinesProp.put("type", "integer");
        contextLinesProp.put("description", "Number of context lines around each match (0-5).");
                ArrayNode requiredC = searchContentProps.putArray("required");
        requiredC.add("query");

        registry.register(new ToolDefinition(
                "workspace_search_content",
                "Search for text content in files within the active workspace. "
                        + "Returns matching file paths with line numbers and surrounding context. "
                        + "Use this to find definitions, references, or any text in the codebase.",
                searchContentProps), arguments -> {
            String query = arguments.path("query").asText();
            if (query == null || query.isBlank()) return "error: query is required";
            String filePattern = arguments.path("filePattern").asText(null);
            int maxResults = Math.max(1, Math.min(200, arguments.path("maxResults").asInt(50)));
            int contextLines = Math.max(0, Math.min(5, arguments.path("contextLines").asInt(1)));
            boolean regex = query.startsWith("regex:");
            String effectiveQuery = regex ? query.substring(6).trim() : query;
            return searchContent(effectiveQuery, filePattern, maxResults, contextLines, regex);
        });
    }

    private String searchFiles(String glob, int maxResults) {
        WorkspaceProfile active = workspaces.active();
        if (active == null) return "error: no active workspace";
        Path root = Path.of(active.directory()).toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) return "error: workspace directory does not exist";

        try {
            // Convert glob to a PathMatcher-compatible pattern
            String regex = globToRegex(glob);
            Pattern pattern = Pattern.compile(regex);
            List<String> matches = new ArrayList<>();
            try (Stream<Path> stream = Files.walk(root).filter(Files::isRegularFile)) {
                stream.forEach(file -> {
                    if (matches.size() >= maxResults) return;
                    String relative = root.relativize(file).toString();
                    if (pattern.matcher(relative).matches()) {
                        matches.add(relative);
                    }
                });
            }
            if (matches.isEmpty()) return "No files matched pattern: " + glob;
            return String.join("\n", matches);
        } catch (Exception e) {
            return "error searching files: " + e.getMessage();
        }
    }

    private String searchContent(String query, String filePattern, int maxResults, int contextLines, boolean regex) {
        WorkspaceProfile active = workspaces.active();
        if (active == null) return "error: no active workspace";
        Path root = Path.of(active.directory()).toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) return "error: workspace directory does not exist";

        try {
            Pattern textPattern;
            if (regex) {
                textPattern = Pattern.compile(query, Pattern.CASE_INSENSITIVE);
            } else {
                textPattern = Pattern.compile(Pattern.quote(query), Pattern.CASE_INSENSITIVE);
            }

            Pattern fileGlob = filePattern != null && !filePattern.isBlank()
                    ? Pattern.compile(globToRegex(filePattern)) : null;

            List<String> results = new ArrayList<>();
            try (Stream<Path> stream = Files.walk(root).filter(Files::isRegularFile)) {
                stream.forEach(file -> {
                    if (results.size() >= maxResults) return;
                    if (fileGlob != null) {
                        String relative = root.relativize(file).toString();
                        if (!fileGlob.matcher(relative).matches()) return;
                    }
                    try {
                        if (Files.size(file) > active.maxReadBytes()) return;
                        List<String> lines = Files.readAllLines(file);
                        for (int i = 0; i < lines.size() && results.size() < maxResults; i++) {
                            if (textPattern.matcher(lines.get(i)).find()) {
                                StringBuilder sb = new StringBuilder();
                                sb.append(root.relativize(file)).append(':').append(i + 1);
                                if (contextLines > 0) {
                                    int start = Math.max(0, i - contextLines);
                                    int end = Math.min(lines.size(), i + contextLines + 1);
                                    sb.append(":\n");
                                    for (int j = start; j < end; j++) {
                                        sb.append(String.format("  %4d %s %s\n",
                                                j + 1, j == i ? ">" : " ", lines.get(j)));
                                    }
                                } else {
                                    sb.append(": ").append(lines.get(i).trim());
                                }
                                results.add(sb.toString().stripTrailing());
                            }
                        }
                    } catch (Exception ignored) {
                        // Skip unreadable files
                    }
                });
            }
            if (results.isEmpty()) return "No matches found for: " + query;
            return String.join("\n", results);
        } catch (Exception e) {
            return "error searching content: " + e.getMessage();
        }
    }

    private static String globToRegex(String glob) {
        StringBuilder sb = new StringBuilder("^");
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            switch (c) {
                case '*':
                    if (i + 1 < glob.length() && glob.charAt(i + 1) == '*') {
                        i++;
                        if (i + 1 < glob.length() && glob.charAt(i + 1) == '/') {
                            i++;
                            sb.append("(.*/)?");
                        } else {
                            sb.append(".*");
                        }
                    } else {
                        sb.append("[^/]*");
                    }
                    break;
                case '?': sb.append("[^/]"); break;
                case '.': sb.append("\\."); break;
                case '[': sb.append('['); break;
                default:
                    if (Character.isLetterOrDigit(c) || c == '/' || c == '-' || c == '_') {
                        sb.append(c);
                    } else {
                        sb.append("\\").append(c);
                    }
            }
        }
        sb.append('$');
        return sb.toString();
    }
}
