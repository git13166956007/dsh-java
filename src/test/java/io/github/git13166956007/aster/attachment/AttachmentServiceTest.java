package io.github.git13166956007.aster.attachment;

import io.github.git13166956007.aster.agent.ChatMessage;
import io.github.git13166956007.aster.security.TenantContext;
import io.github.git13166956007.aster.session.event.SessionEventCodec;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

class AttachmentServiceTest {
    @TempDir Path directory;
    private final ObjectMapper mapper = new ObjectMapper();
    private static final byte[] PNG = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=");

    @Test
    void storesImagesAndTextAsTenantScopedReferencesAndRoundTripsHistory() throws Exception {
        AttachmentService files = new AttachmentService(directory, mapper);
        String conversation = "7b2df7a4-3035-4524-a3fa-b951f0388277";
        ChatAttachment image = files.save(conversation, new MockMultipartFile("file", "图.png", "image/png", PNG));
        ChatAttachment text = files.save(conversation, new MockMultipartFile("file", "说明.txt", "text/plain", "你好，完整文本".getBytes(StandardCharsets.UTF_8)));
        assertEquals("image/png", image.contentType());
        assertEquals("data:image/png;base64," + Base64.getEncoder().encodeToString(PNG), files.dataUrl(image));
        assertEquals("你好，完整文本", files.text(text));
        assertEquals(List.of(image, text), files.resolve(conversation, List.of(image.fileId(), text.fileId())));
        assertThrows(IllegalArgumentException.class, () -> files.resolve("e55b6ac4-8983-4c8d-a7ad-95ab3e331612", List.of(image.fileId())));
        var encoded = SessionEventCodec.message(mapper, ChatMessage.user("看一下", List.of(image, text)));
        assertFalse(encoded.toString().contains(Base64.getEncoder().encodeToString(PNG)));
        assertEquals(List.of(image, text), SessionEventCodec.readMessage(encoded).attachments());
        try {
            TenantContext.set("another-tenant");
            assertThrows(IllegalArgumentException.class, () -> files.read(image.fileId()));
        } finally { TenantContext.set("default"); }
    }

    @Test
    void rejectsUnsupportedBinaryInvalidUtf8AndDuplicateReferences() throws Exception {
        AttachmentService files = new AttachmentService(directory, mapper);
        String conversation = "7b2df7a4-3035-4524-a3fa-b951f0388277";
        assertThrows(IllegalArgumentException.class, () -> files.save(conversation,
                new MockMultipartFile("file", "file.pdf", "application/pdf", "%PDF".getBytes(StandardCharsets.UTF_8))));
        assertThrows(IllegalArgumentException.class, () -> files.save(conversation,
                new MockMultipartFile("file", "bad.txt", "text/plain", new byte[] {(byte) 0xff})));
        ChatAttachment text = files.save(conversation, new MockMultipartFile("file", "a.txt", "text/plain", "ok".getBytes(StandardCharsets.UTF_8)));
        assertThrows(IllegalArgumentException.class, () -> files.resolve(conversation, List.of(text.fileId(), text.fileId())));
    }
}
