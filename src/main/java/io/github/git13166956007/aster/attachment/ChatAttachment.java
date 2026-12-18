package io.github.git13166956007.aster.attachment;

/** A durable reference to an uploaded file; it never contains file bytes. */
public record ChatAttachment(String fileId, String name, String contentType, long size) {
    public boolean image() { return contentType != null && contentType.startsWith("image/"); }
}
