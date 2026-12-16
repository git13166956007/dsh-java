package io.github.git13166956007.dsh.web;

import io.github.git13166956007.dsh.context.ContextManager;
import io.github.git13166956007.dsh.agent.ChatMessage;
import io.github.git13166956007.dsh.security.SecurityContext;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
public final class AttachmentController {
    private final ContextManager contextManager;
    private final Path uploadDir;

    public AttachmentController(ContextManager contextManager,
                                 org.springframework.core.env.Environment environment) {
        this.contextManager = contextManager;
        String dir = environment.getProperty("dsh.uploads.directory", "uploads");
        this.uploadDir = Path.of(dir).toAbsolutePath().normalize();
        try { Files.createDirectories(uploadDir); } catch (IOException e) {
            throw new IllegalStateException("cannot create upload directory", e);
        }
    }

    @PostMapping(value = "/conversations/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> uploadAttachment(@PathVariable String id,
                                                 @RequestParam("file") MultipartFile file) throws Exception {
        if (file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "file is empty");
        long maxSize = 10 * 1024 * 1024; // 10 MB
        if (file.getSize() > maxSize)
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "file exceeds 10 MB limit");

        String fileId = UUID.randomUUID().toString();
        String originalName = file.getOriginalFilename();
        // A file can be attached to a brand-new chat before the first message is sent.
        contextManager.open(id, originalName == null || originalName.isBlank() ? "New conversation" : originalName);
        Path dest = uploadDir.resolve(fileId + "_" + sanitize(originalName));
        Files.copy(file.getInputStream(), dest, StandardCopyOption.REPLACE_EXISTING);

        String contentType = file.getContentType();
        String summary = "Attached: " + originalName + " (" + formatSize(file.getSize()) + ")";
        if (contentType != null && contentType.startsWith("text/")) {
            String content = Files.readString(dest).substring(0, Math.min(4096, (int) Files.size(dest)));
            summary += "\nContent preview:\n" + content;
        }
        contextManager.append(id, ChatMessage.user(summary));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("fileId", fileId);
        result.put("name", originalName);
        result.put("size", file.getSize());
        result.put("contentType", contentType);
        return result;
    }

    @GetMapping("/attachments/{fileId}")
    public org.springframework.core.io.Resource downloadAttachment(@PathVariable String fileId) throws IOException {
        try (var files = Files.list(uploadDir)) {
            Path found = files.filter(p -> p.getFileName().toString().startsWith(fileId + "_"))
                    .findFirst().orElse(null);
            if (found == null || !Files.exists(found))
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "attachment not found");
            return new org.springframework.core.io.InputStreamResource(Files.newInputStream(found));
        }
    }

    private static String sanitize(String name) {
        return name == null ? "file" : name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
