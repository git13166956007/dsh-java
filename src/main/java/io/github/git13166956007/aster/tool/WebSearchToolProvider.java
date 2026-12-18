package io.github.git13166956007.aster.tool;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

public final class WebSearchToolProvider {
    private final ObjectMapper mapper;
    private final HttpClient http;
    private final String searchApiUrl;
    private final String searchApiKey;
    private final boolean enabled;

    public WebSearchToolProvider(ObjectMapper mapper, String searchApiUrl, String searchApiKey) {
        this.mapper = mapper;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        this.searchApiUrl = searchApiUrl;
        this.searchApiKey = searchApiKey;
        this.enabled = searchApiUrl != null && !searchApiUrl.isBlank();
    }

    public void register(ToolRegistry registry) {
        if (!enabled) return;
        ObjectNode schema = mapper.createObjectNode();
        schema.put("type", "object");
        ObjectNode q = schema.putObject("query");
        q.put("type", "string"); q.put("description", "Search query.");
        ObjectNode n = schema.putObject("count");
        n.put("type", "integer"); n.put("description", "Result count (1-10).");
                schema.putArray("required").add("query");

        registry.register(new ToolDefinition("web_search",
                "Search the web and return titles, URLs, and snippets.", schema), args -> {
            String query = args.path("query").asText();
            if (query == null || query.isBlank()) return "error: query required";
            int count = Math.max(1, Math.min(10, args.path("count").asInt(5)));
            return search(query, count);
        });
    }

    private String search(String query, int count) {
        try {
            String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
            String url = searchApiUrl + "?q=" + encoded + "&count=" + count;
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                    .GET().timeout(Duration.ofSeconds(10))
                    .header("Accept", "application/json");
            if (searchApiKey != null && !searchApiKey.isBlank())
                b.header("Authorization", "Bearer " + searchApiKey);
            HttpResponse<String> resp = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) return "HTTP " + resp.statusCode();
            JsonNode root = mapper.readTree(resp.body());
            JsonNode results = root.has("results") ? root.path("results")
                    : root.has("items") ? root.path("items") : root;
            if (!results.isArray()) return "No results";
            StringBuilder sb = new StringBuilder();
            int i = 0;
            for (JsonNode r : results) {
                if (i++ >= count) break;
                sb.append(r.path("title").asText("")).append("\n  ")
                  .append(r.path("url").asText(r.path("link").asText(""))).append("\n  ")
                  .append(r.path("snippet").asText(r.path("description").asText(""))).append("\n\n");
            }
            return sb.toString().stripTrailing();
        } catch (Exception e) { return "search error: " + e.getMessage(); }
    }
}
