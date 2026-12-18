package io.github.git13166956007.aster.tool;

import io.github.git13166956007.aster.workspace.WorkspaceProfile;
import io.github.git13166956007.aster.workspace.WorkspaceRegistry;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Registers a structured patch editing tool.
 * Tool: workspace_patch
 *
 * <p>Applies line-based patches expressed as hunks with optional context matching.
 * Supports add, delete, and replace hunks. All paths are relative to the active workspace directory.</p>
 */
public final class PatchToolProvider {
    private final WorkspaceRegistry workspaces;
    private final ObjectMapper objectMapper;

    public PatchToolProvider(WorkspaceRegistry workspaces, ObjectMapper objectMapper) {
        this.workspaces = workspaces;
        this.objectMapper = objectMapper;
    }

    public void register(ToolRegistry registry) {
        ObjectNode schema = objectMapper.createObjectNode();
        schema.put("type", "object");

        ObjectNode fileProp = schema.putObject("file");
        fileProp.put("type", "string");
        fileProp.put("description", "Path to the file to edit, relative to the workspace root.");

        ObjectNode hunksProp = schema.putObject("hunks");
        hunksProp.put("type", "array");
        hunksProp.put("description", "List of patch hunks to apply.");
        ObjectNode hunkItem = hunksProp.putObject("items");
        hunkItem.put("type", "object");
        ObjectNode hunkType = hunkItem.putObject("type");
        hunkType.put("type", "string");
        hunkType.put("description", "add, delete, or replace");
        hunkType.set("enum", objectMapper.createArrayNode().add("add").add("delete").add("replace"));
        ObjectNode contextProp = hunkItem.putObject("context");
        contextProp.put("type", "array");
        contextProp.put("description", "Lines of context to locate the edit site (for delete and replace hunks).");
        ObjectNode contentProp = hunkItem.putObject("content");
        contentProp.put("type", "array");
        contentProp.put("description", "Lines to insert (for add and replace hunks).");

                ArrayNode required = schema.putArray("required");
        required.add("file");
        required.add("hunks");

        registry.register(new ToolDefinition(
                "workspace_patch",
                "Apply structured line-based edits to a file in the active workspace. "
                        + "Each hunk specifies a type (add, delete, replace), optional context lines "
                        + "to locate the edit, and content lines to insert. "
                        + "Context matching is exact (ignoring leading/trailing whitespace). "
                        + "If multiple context matches exist, the first one is used. "
                        + "Returns a summary of changes applied.",
                schema), arguments -> {
            String filePath = arguments.path("file").asText();
            if (filePath == null || filePath.isBlank()) return "error: file path is required";
            JsonNode hunks = arguments.path("hunks");
            if (!hunks.isArray() || hunks.size() == 0) return "error: at least one hunk is required";
            return applyPatch(filePath, hunks);
        });
    }

    private String applyPatch(String filePath, JsonNode hunks) {
        WorkspaceProfile active = workspaces.active();
        if (active == null) return "error: no active workspace";
        if (!active.writeEnabled()) return "error: workspace write is disabled";

        Path root = Path.of(active.directory()).toAbsolutePath().normalize();
        Path target = root.resolve(filePath).normalize();
        if (!target.startsWith(root)) return "error: path escapes workspace";
        if (Files.isSymbolicLink(target)) return "error: symbolic links are not allowed";

        try {
            if (!Files.exists(target)) {
                // Only add hunks make sense for new files
                boolean allAdds = true;
                for (JsonNode hunk : hunks) {
                    if (!"add".equals(hunk.path("type").asText())) {
                        allAdds = false;
                        break;
                    }
                }
                if (!allAdds) return "error: file does not exist and hunks contain non-add operations";
                List<String> newLines = new ArrayList<>();
                for (JsonNode hunk : hunks) {
                    JsonNode content = hunk.path("content");
                    if (content.isArray()) {
                        for (JsonNode line : content) {
                            newLines.add(line.asText());
                        }
                    }
                }
                Files.createDirectories(target.getParent());
                Files.write(target, newLines, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
                return "created " + filePath + " (" + newLines.size() + " lines)";
            }

            if (Files.size(target) > active.maxReadBytes()) {
                return "error: file exceeds max read size (" + active.maxReadBytes() + " bytes)";
            }

            List<String> lines = Files.readAllLines(target, StandardCharsets.UTF_8);
            if (lines.size() + 1000 > active.maxWriteBytes() / 100) {
                return "error: file too large for patching";
            }

            int adds = 0, deletes = 0, replaces = 0;

            for (JsonNode hunk : hunks) {
                String type = hunk.path("type").asText("add");
                JsonNode context = hunk.path("context");
                JsonNode content = hunk.path("content");

                List<String> contextLines = readStringList(context);
                List<String> contentLines = readStringList(content);

                switch (type) {
                    case "add" -> {
                        if (contextLines.isEmpty()) {
                            lines.addAll(contentLines);
                        } else {
                            int pos = findContext(lines, contextLines);
                            if (pos < 0) return "error: context not found for add hunk: " + String.join(" | ", contextLines);
                            lines.addAll(pos + contextLines.size(), contentLines);
                        }
                        adds++;
                    }
                    case "delete" -> {
                        if (contextLines.isEmpty()) return "error: delete hunk requires context lines";
                        int pos = findContext(lines, contextLines);
                        if (pos < 0) return "error: context not found for delete hunk: " + String.join(" | ", contextLines);
                        int deleteCount = contentLines.isEmpty() ? contextLines.size()
                                : contentLines.size();
                        for (int i = 0; i < deleteCount && pos < lines.size(); i++) {
                            lines.remove(pos);
                        }
                        deletes++;
                    }
                    case "replace" -> {
                        if (contextLines.isEmpty()) return "error: replace hunk requires context lines";
                        int pos = findContext(lines, contextLines);
                        if (pos < 0) return "error: context not found for replace hunk: " + String.join(" | ", contextLines);
                        int removeCount = contextLines.size();
                        for (int i = 0; i < removeCount && pos < lines.size(); i++) {
                            lines.remove(pos);
                        }
                        lines.addAll(pos, contentLines);
                        replaces++;
                    }
                    default -> { return "error: unknown hunk type: " + type; }
                }
            }

            int newSize = lines.stream().mapToInt(String::length).sum() + lines.size();
            if (newSize > active.maxWriteBytes()) {
                return "error: result would exceed max write size (" + active.maxWriteBytes() + " bytes)";
            }

            Files.write(target, lines, StandardCharsets.UTF_8);
            return "patched " + filePath + " (added=" + adds + " deleted=" + deletes + " replaced=" + replaces + " lines=" + lines.size() + ")";

        } catch (Exception e) {
            return "error applying patch: " + e.getMessage();
        }
    }

    private int findContext(List<String> lines, List<String> contextLines) {
        for (int i = 0; i <= lines.size() - contextLines.size(); i++) {
            boolean match = true;
            for (int j = 0; j < contextLines.size(); j++) {
                if (!lines.get(i + j).trim().equals(contextLines.get(j).trim())) {
                    match = false;
                    break;
                }
            }
            if (match) return i;
        }
        return -1;
    }

    private static List<String> readStringList(JsonNode node) {
        List<String> result = new ArrayList<>();
        if (node != null && node.isArray()) {
            for (JsonNode item : node) {
                result.add(item.asText());
            }
        }
        return result;
    }
}
