package io.github.git13166956007.aster.attachment;

import io.github.git13166956007.aster.security.TenantContext;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.ObjectMapper;

/** Stores attachment bytes separately from conversation messages, scoped to the tenant. */
public final class AttachmentService {
    private static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
    private static final long MAX_TEXT_BYTES = 256L * 1024;
    private static final Set<String> TEXT_EXTENSIONS = Set.of("txt", "md", "markdown", "json", "csv", "tsv", "xml", "yaml", "yml", "log", "java", "py", "js", "ts", "tsx", "jsx", "css", "html", "sql", "sh", "properties");
    private final Path root;
    private final ObjectMapper mapper;

    public AttachmentService(Path root, ObjectMapper mapper) {
        this.root = root.toAbsolutePath().normalize();
        this.mapper = mapper;
        try { Files.createDirectories(this.root); } catch (IOException e) { throw new IllegalStateException("cannot create upload directory", e); }
    }

    public ChatAttachment save(String conversationId, MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("文件不能为空");
        if (file.getSize() > MAX_IMAGE_BYTES) throw new IllegalArgumentException("单个文件不能超过 10 MB");
        return save(conversationId, file.getOriginalFilename(), file.getContentType(), file.getBytes());
    }

    public ChatAttachment save(String conversationId, String originalName, String contentType, byte[] data) throws IOException {
        UUID.fromString(conversationId);
        if (data == null || data.length == 0) throw new IllegalArgumentException("文件不能为空");
        if (data.length > MAX_IMAGE_BYTES) throw new IllegalArgumentException("单个文件不能超过 10 MB");
        String name = originalName;
        if (name == null || name.isBlank()) name = "attachment";
        name = name.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        if (name.length() > 200) throw new IllegalArgumentException("文件名过长");
        String type = imageType(data);
        if (type == null) {
            String lower = name.toLowerCase(java.util.Locale.ROOT);
            String extension = lower.contains(".") ? lower.substring(lower.lastIndexOf('.') + 1) : "";
            if (!TEXT_EXTENSIONS.contains(extension) && (contentType == null || !contentType.startsWith("text/")))
                throw new IllegalArgumentException("暂不支持此文件类型，请上传图片或 UTF-8 文本文件");
            if (data.length > MAX_TEXT_BYTES) throw new IllegalArgumentException("文本文件不能超过 256 KB");
            decodeText(data);
            type = "text/plain";
        }
        String id = UUID.randomUUID().toString();
        ChatAttachment attachment = new ChatAttachment(id, name, type, data.length);
        Path dir = tenantDir();
        Files.createDirectories(dir);
        Path bytes = dir.resolve(id + ".bin");
        Path meta = dir.resolve(id + ".json");
        try {
            Files.write(bytes, data);
            mapper.writeValue(meta.toFile(), new StoredAttachment(conversationId, attachment));
        } catch (Exception failure) {
            Files.deleteIfExists(bytes); Files.deleteIfExists(meta);
            if (failure instanceof IOException io) throw io;
            throw new IOException("failed to store attachment", failure);
        }
        return attachment;
    }

    public List<ChatAttachment> resolve(String conversationId, List<String> ids) throws IOException {
        if (ids == null || ids.isEmpty()) return List.of();
        if (ids.size() > 8 || ids.stream().distinct().count() != ids.size())
            throw new IllegalArgumentException("每条消息最多可添加 8 个不同附件");
        List<ChatAttachment> result = new ArrayList<>();
        for (String id : ids) {
            StoredAttachment stored = metadata(id);
            if (!stored.conversationId().equals(conversationId)) throw new IllegalArgumentException("附件不属于当前会话");
            result.add(stored.attachment());
        }
        return List.copyOf(result);
    }

    public ChatAttachment describe(String id) throws IOException { return metadata(id).attachment(); }
    public byte[] read(String id) throws IOException { metadata(id); return Files.readAllBytes(path(id, ".bin")); }
    public String dataUrl(ChatAttachment attachment) throws IOException {
        StoredAttachment stored = metadata(attachment.fileId());
        if (!stored.attachment().equals(attachment) || !attachment.image()) throw new IllegalArgumentException("无效的图片附件");
        return "data:" + attachment.contentType() + ";base64," + Base64.getEncoder().encodeToString(read(attachment.fileId()));
    }
    public String text(ChatAttachment attachment) throws IOException {
        StoredAttachment stored = metadata(attachment.fileId());
        if (!stored.attachment().equals(attachment) || attachment.image()) throw new IllegalArgumentException("无效的文本附件");
        return decodeText(read(attachment.fileId()));
    }

    private StoredAttachment metadata(String id) throws IOException {
        Path metadata = path(id, ".json");
        if (!Files.isRegularFile(metadata) || !Files.isRegularFile(path(id, ".bin"))) throw new IllegalArgumentException("附件不存在或不可访问");
        return mapper.readValue(metadata.toFile(), StoredAttachment.class);
    }
    private Path path(String id, String suffix) {
        try { UUID.fromString(id); } catch (RuntimeException e) { throw new IllegalArgumentException("无效的附件 ID", e); }
        return tenantDir().resolve(id + suffix);
    }
    private Path tenantDir() {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(TenantContext.get().getBytes(StandardCharsets.UTF_8));
            return root.resolve(HexFormat.of().formatHex(hash));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    private static String decodeText(byte[] data) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString();
            if (text.indexOf('\0') >= 0) throw new IllegalArgumentException("文本文件不能包含二进制内容");
            return text;
        } catch (java.nio.charset.CharacterCodingException e) { throw new IllegalArgumentException("文本文件必须使用 UTF-8 编码", e); }
    }
    private static String imageType(byte[] b) {
        if (b.length >= 8 && (b[0]&255)==0x89 && b[1]=='P' && b[2]=='N' && b[3]=='G' && b[4]==13 && b[5]==10 && b[6]==26 && b[7]==10) return "image/png";
        if (b.length >= 3 && (b[0]&255)==0xff && (b[1]&255)==0xd8 && (b[2]&255)==0xff) return "image/jpeg";
        if (b.length >= 6 && b[0]=='G' && b[1]=='I' && b[2]=='F' && b[3]=='8' && (b[4]=='7' || b[4]=='9') && b[5]=='a') return "image/gif";
        if (b.length >= 12 && b[0]=='R' && b[1]=='I' && b[2]=='F' && b[3]=='F' && b[8]=='W' && b[9]=='E' && b[10]=='B' && b[11]=='P') return "image/webp";
        return null;
    }
    public record StoredAttachment(String conversationId, ChatAttachment attachment) { }
}
