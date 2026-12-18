package io.github.git13166956007.aster.webhook;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import tools.jackson.databind.ObjectMapper;
import io.github.git13166956007.aster.observability.StructuredLogger;

public final class WebhookDispatcher implements AutoCloseable {
    private static final StructuredLogger log = StructuredLogger.of(WebhookDispatcher.class);
    private final List<WebhookSubscription> subscriptions = new CopyOnWriteArrayList<>();
    private final HttpClient http;
    private final ObjectMapper mapper;
    private final ScheduledExecutorService retryScheduler;

    public WebhookDispatcher() {
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        this.mapper = new ObjectMapper();
        this.retryScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "webhook-retry");
            t.setDaemon(true);
            return t;
        });
    }

    public void subscribe(WebhookSubscription sub) { subscriptions.add(sub); }
    public void unsubscribe(String id) { subscriptions.removeIf(s -> s.id().equals(id)); }
    public List<WebhookSubscription> list() { return List.copyOf(subscriptions); }

    public void dispatch(String eventType, Map<String, Object> payload) {
        for (WebhookSubscription sub : subscriptions) {
            if (!sub.enabled()) continue;
            if (sub.eventFilter() != null && !"*".equals(sub.eventFilter())
                    && !sub.eventFilter().equals(eventType)) continue;
            deliver(sub, eventType, payload, 0);
        }
    }

    private void deliver(WebhookSubscription sub, String eventType, Map<String, Object> payload, int attempt) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("event", eventType);
            body.put("timestamp", Instant.now().toString());
            body.put("data", payload);
            String json = mapper.writeValueAsString(body);

            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(sub.url()))
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .header("Content-Type", "application/json")
                    .header("X-ASTER-Event", eventType)
                    .timeout(Duration.ofSeconds(10));

            if (sub.secret() != null && !sub.secret().isBlank()) {
                String sig = hmacSha256(sub.secret(), json);
                builder.header("X-ASTER-Signature", "sha256=" + sig);
            }

            http.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString())
                    .thenAccept(response -> {
                        if (response.statusCode() >= 400 && attempt < sub.maxRetries()) {
                            retryScheduler.schedule(
                                    () -> deliver(sub, eventType, payload, attempt + 1),
                                    (long) Math.pow(2, attempt), TimeUnit.SECONDS);
                        } else if (response.statusCode() >= 400) {
                            log.warn("Webhook delivery failed", Map.of(
                                    "url", sub.url(), "event", eventType,
                                    "status", String.valueOf(response.statusCode()),
                                    "attempt", String.valueOf(attempt)));
                        }
                    });
        } catch (Exception e) {
            log.error("Webhook dispatch error", e);
        }
    }

    private static String hmacSha256(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hash = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public void close() { retryScheduler.shutdownNow(); }
}
