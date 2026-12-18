package io.github.git13166956007.aster.web;

import io.github.git13166956007.aster.attachment.AttachmentService;
import io.github.git13166956007.aster.attachment.ChatAttachment;
import io.github.git13166956007.aster.context.ContextManager;
import java.io.IOException;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
    private final AttachmentService attachments;

    public AttachmentController(ContextManager contextManager, AttachmentService attachments) {
        this.contextManager = contextManager;
        this.attachments = attachments;
    }

    @PostMapping(value = "/conversations/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadAttachment(@PathVariable String id, @RequestParam("file") MultipartFile file) throws Exception {
        try {
            contextManager.open(id, "新会话");
            return ResponseEntity.ok(attachments.save(id, file));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(java.util.Map.of("message", exception.getMessage()));
        }
    }

    @org.springframework.web.bind.annotation.ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<?> uploadTooLarge() {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(java.util.Map.of("message", "单个文件不能超过 10 MB"));
    }

    @GetMapping("/attachments/{fileId}")
    public ResponseEntity<ByteArrayResource> downloadAttachment(@PathVariable String fileId) throws IOException {
        try {
            ChatAttachment attachment = attachments.describe(fileId);
            return ResponseEntity.ok().contentType(MediaType.parseMediaType(attachment.contentType()))
                    .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                    .header("X-Content-Type-Options", "nosniff")
                    .body(new ByteArrayResource(attachments.read(fileId)));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "附件不存在或不可访问", exception);
        }
    }
}
