package io.github.git13166956007.aster.webhook;

import java.time.Instant;
import java.util.UUID;

public record WebhookSubscription(
        String id, String tenantId, String url, String secret,
        String eventFilter, boolean enabled, int maxRetries,
        Instant createdAt, Instant updatedAt) {
    public WebhookSubscription {
        if (id == null || id.isBlank()) id = UUID.randomUUID().toString();
        if (url == null || !url.startsWith("https://"))
            throw new IllegalArgumentException("webhook URL must use HTTPS");
        if (maxRetries < 0) maxRetries = 3;
        if (maxRetries > 10) maxRetries = 10;
        createdAt = createdAt == null ? Instant.now() : createdAt;
        updatedAt = updatedAt == null ? Instant.now() : updatedAt;
    }
}
