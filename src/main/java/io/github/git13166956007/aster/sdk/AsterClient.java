package io.github.git13166956007.aster.sdk;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Lightweight Java SDK for the aster-studio Agent Runtime REST/SSE API.
 *
 * <pre>{@code
 * AsterClient client = AsterClient.create("http://localhost:18080", "my-api-key");
 *
 * // Synchronous chat
 * ChatResult result = client.chat("What time is it?");
 * System.out.println(result.answer());
 *
 * // Streaming chat
 * client.chatStream("List files", delta -> System.out.print(delta));
 * }</pre>
 */
public final class AsterClient implements AutoCloseable {
    private final String baseUrl;
    private final String apiKey;
    private final HttpClient http;
    private final ObjectMapper mapper;
    private final Duration timeout;

    private AsterClient(String baseUrl, String apiKey, Duration timeout) {
        this.baseUrl = baseUrl.replaceAll("/$", "");
        this.apiKey = apiKey;
        this.timeout = timeout;
        this.mapper = new ObjectMapper();
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public static AsterClient create(String baseUrl, String apiKey) {
        return new AsterClient(baseUrl, apiKey, Duration.ofSeconds(180));
    }

    public static AsterClient create(String baseUrl) {
        return new AsterClient(baseUrl, null, Duration.ofSeconds(180));
    }

    // ── Health ───────────────────────────────────────────────────────

    public Map<String, Object> health() throws Exception {
        HttpRequest request = get("/api/v1/health").build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertOk(response);
        return toMap(mapper.readTree(response.body()));
    }

    public Map<String, Object> metrics() throws Exception {
        HttpRequest request = get("/api/v1/metrics").build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertOk(response);
        return toMap(mapper.readTree(response.body()));
    }

    // ── Chat ─────────────────────────────────────────────────────────

    public record ChatResult(String conversationId, String answer, String runId,
                             Map<String, Object> pendingApproval) {}

    public ChatResult chat(String message) throws Exception {
        return chat(ChatRequest.of(message));
    }

    public ChatResult chat(ChatRequest request) throws Exception {
        String body = mapper.writeValueAsString(request);
        HttpRequest httpRequest = post("/api/v1/chat", body)
                .timeout(timeout)
                .build();
        HttpResponse<String> response = http.send(httpRequest, HttpResponse.BodyHandlers.ofString());
        assertOk(response);
        JsonNode node = mapper.readTree(response.body());
        return new ChatResult(
                node.path("conversationId").asText(null),
                node.path("message").asText(""),
                node.path("runId").asText(null),
                node.has("pendingApproval") && !node.path("pendingApproval").isNull()
                        ? toMap(node.path("pendingApproval")) : null);
    }

    // ── Streaming chat ──────────────────────────────────────────────

    public void chatStream(String message, Consumer<String> onDelta) throws Exception {
        chatStream(ChatRequest.of(message), onDelta, null, null);
    }

    public void chatStream(ChatRequest request, Consumer<String> onDelta,
                           Consumer<Map<String, Object>> onToolCall,
                           Consumer<Map<String, Object>> onDone) throws Exception {
        String body = mapper.writeValueAsString(request);
        HttpRequest httpRequest = post("/api/v1/chat/stream", body)
                .header("Accept", "text/event-stream")
                .timeout(timeout)
                .build();

        http.send(httpRequest, HttpResponse.BodyHandlers.ofLines()).body()
                .forEach(line -> {
                    if (line.startsWith("data:")) {
                        try {
                            String json = line.substring(5).trim();
                            if (json.isEmpty()) return;
                            JsonNode node = mapper.readTree(json);
                            if (line.contains("event:delta") || onDelta != null) {
                                if (node.isTextual()) onDelta.accept(node.asText());
                                else if (node.has("delta")) onDelta.accept(node.path("delta").asText(""));
                                else onDelta.accept(node.toString());
                            }
                        } catch (Exception ignored) {}
                    }
                });
    }

    // ── Tools ────────────────────────────────────────────────────────

    public List<Map<String, Object>> listTools() throws Exception {
        HttpRequest request = get("/api/v1/tools").build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertOk(response);
        return toMapList(mapper.readTree(response.body()));
    }

    // ── MCP ──────────────────────────────────────────────────────────

    public List<Map<String, Object>> listMcpServers() throws Exception {
        HttpRequest request = get("/api/v1/mcp/servers").build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertOk(response);
        return toMapList(mapper.readTree(response.body()));
    }

    public Map<String, Object> connectMcp(String serverId) throws Exception {
        HttpRequest request = post("/api/v1/mcp/servers/" + serverId + "/connect", "{}").build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertOk(response);
        return toMap(mapper.readTree(response.body()));
    }

    // ── Models ───────────────────────────────────────────────────────

    public List<Map<String, Object>> listModels() throws Exception {
        HttpRequest request = get("/api/v1/models").build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertOk(response);
        return toMapList(mapper.readTree(response.body()));
    }

    // ── Conversations ────────────────────────────────────────────────

    public List<Map<String, Object>> listConversations() throws Exception {
        HttpRequest request = get("/api/v1/conversations").build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertOk(response);
        return toMapList(mapper.readTree(response.body()));
    }

    // ── Runs ─────────────────────────────────────────────────────────

    public Map<String, Object> runStatus(String runId) throws Exception {
        HttpRequest request = get("/api/v1/runs/" + runId).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertOk(response);
        return toMap(mapper.readTree(response.body()));
    }

    public Map<String, Object> approveRun(String runId, boolean approved) throws Exception {
        String body = mapper.writeValueAsString(Map.of("approved", approved));
        HttpRequest request = post("/api/v1/runs/" + runId + "/approval", body).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertOk(response);
        return toMap(mapper.readTree(response.body()));
    }

    public Map<String, Object> steerRun(String runId, String message) throws Exception {
        String body = mapper.writeValueAsString(Map.of("message", message));
        HttpRequest request = post("/api/v1/runs/" + runId + "/steer", body).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertOk(response);
        return toMap(mapper.readTree(response.body()));
    }

    public Map<String, Object> cancelRun(String runId) throws Exception {
        HttpRequest request = post("/api/v1/runs/" + runId + "/cancel", "{}").build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertOk(response);
        return toMap(mapper.readTree(response.body()));
    }

    // ── Plans ────────────────────────────────────────────────────────

    public List<Map<String, Object>> listPlans() throws Exception {
        HttpRequest request = get("/api/v1/plans").build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertOk(response);
        return toMapList(mapper.readTree(response.body()));
    }

    // ── Internal ─────────────────────────────────────────────────────

    private HttpRequest.Builder get(String path) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path)).GET();
        if (apiKey != null) builder.header("Authorization", "Bearer " + apiKey);
        return builder;
    }

    private HttpRequest.Builder post(String path, String body) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .header("Content-Type", "application/json");
        if (apiKey != null) builder.header("Authorization", "Bearer " + apiKey);
        return builder;
    }

    private static void assertOk(HttpResponse<?> response) {
        if (response.statusCode() >= 400) {
            throw new AsterClientException(response.statusCode(), response.body().toString());
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> toMap(JsonNode node) {
        try {
            return new ObjectMapper().readValue(node.toString(), Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> toMapList(JsonNode node) {
        try {
            return new ObjectMapper().readValue(node.toString(), List.class);
        } catch (Exception e) {
            return List.of();
        }
    }

    @Override
    public void close() {
        // HttpClient is auto-closeable via its internal resources
    }

    public static class AsterClientException extends RuntimeException {
        private final int statusCode;
        public AsterClientException(int statusCode, String body) {
            super("HTTP " + statusCode + ": " + body);
            this.statusCode = statusCode;
        }
        public int statusCode() { return statusCode; }
    }
}
