package io.github.git13166956007.aster.tool;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Scanner;
import java.util.Set;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Registers an HTTP fetch tool with SSRF protection.
 * Tool: web_fetch
 */
public final class HttpFetchToolProvider {
    private final ObjectMapper objectMapper;
    private final boolean allowPrivateEndpoints;

    private static final Set<String> BLOCKED_PREFIXES = Set.of(
            "0.", "10.", "100.", "127.", "169.254.", "172.16.", "172.17.",
            "172.18.", "172.19.", "172.20.", "172.21.", "172.22.", "172.23.",
            "172.24.", "172.25.", "172.26.", "172.27.", "172.28.", "172.29.",
            "172.30.", "172.31.", "192.0.0.", "192.0.2.", "192.168.", "198.18.",
            "198.19.", "198.51.100.", "203.0.113.", "224.", "240.", "fd", "fc", "fe80",
            "ff02", "localhost"
    );

    public HttpFetchToolProvider(ObjectMapper objectMapper, boolean allowPrivateEndpoints) {
        this.objectMapper = objectMapper;
        this.allowPrivateEndpoints = allowPrivateEndpoints;
    }

    public void register(ToolRegistry registry) {
        ObjectNode schema = objectMapper.createObjectNode();
        schema.put("type", "object");
        ObjectNode urlProp = schema.putObject("url");
        urlProp.put("type", "string");
        urlProp.put("description", "The URL to fetch (http or https).");
        ObjectNode methodProp = schema.putObject("method");
        methodProp.put("type", "string");
        methodProp.put("description", "HTTP method: GET (default) or POST.");
        ObjectNode bodyProp = schema.putObject("body");
        bodyProp.put("type", "string");
        bodyProp.put("description", "Request body for POST requests.");
        ObjectNode maxBytesProp = schema.putObject("maxBytes");
        maxBytesProp.put("type", "integer");
        maxBytesProp.put("description", "Maximum response bytes (1000-500000, default 50000).");
                ArrayNode required = schema.putArray("required");
        required.add("url");

        registry.register(new ToolDefinition(
                "web_fetch",
                "Fetch content from a URL via HTTP GET or POST. "
                        + "Returns the response body as text (truncated to maxBytes). "
                        + "SSRF protection blocks private/internal IPs unless explicitly allowed. "
                        + "Use this to retrieve external documentation, API responses, or web pages.",
                schema), arguments -> {
            String urlStr = arguments.path("url").asText();
            if (urlStr == null || urlStr.isBlank()) return "error: url is required";
            String method = arguments.path("method").asText("GET").toUpperCase();
            if (!"GET".equals(method) && !"POST".equals(method)) return "error: method must be GET or POST";
            String body = arguments.path("body").asText(null);
            int maxBytes = Math.max(1000, Math.min(500000, arguments.path("maxBytes").asInt(50000)));
            return fetch(urlStr, method, body, maxBytes);
        });
    }

    private String fetch(String urlStr, String method, String body, int maxBytes) {
        try {
            URI uri = new URI(urlStr);
            String scheme = uri.getScheme();
            if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
                return "error: only http and https URLs are supported";
            }
            String host = uri.getHost();
            if (host == null || host.isBlank()) return "error: invalid URL, missing host";

            if (!allowPrivateEndpoints) {
                // SSRF check
                InetAddress address = InetAddress.getByName(host);
                if (address.isLoopbackAddress() || address.isLinkLocalAddress() || address.isSiteLocalAddress()) {
                    return "error: private/internal IPs are blocked for security. Use web_fetch only for public URLs.";
                }
                String hostStr = address.getHostAddress();
                for (String prefix : BLOCKED_PREFIXES) {
                    if (hostStr.startsWith(prefix)) {
                        return "error: private/internal IP range blocked: " + hostStr;
                    }
                }
            }

            URL url = uri.toURL();
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(30_000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "aster-studio/1.0");
            conn.setRequestProperty("Accept", "text/plain,text/html,application/json,*/*");

            if ("POST".equals(method) && body != null) {
                conn.setDoOutput(true);
                byte[] bodyBytes = body.getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bodyBytes);
                }
            }

            int status = conn.getResponseCode();
            InputStream stream = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            if (stream == null) return "HTTP " + status + " (no body)";

            StringBuilder sb = new StringBuilder();
            sb.append("HTTP ").append(status).append("\n");
            try (Scanner scanner = new Scanner(stream, StandardCharsets.UTF_8)) {
                scanner.useDelimiter("\\A");
                String content = scanner.hasNext() ? scanner.next() : "";
                if (content.length() > maxBytes) {
                    content = content.substring(0, maxBytes) + "\n... (truncated, "
                            + (content.length() - maxBytes) + " more bytes)";
                }
                sb.append(content);
            }
            conn.disconnect();
            return sb.toString();
        } catch (Exception e) {
            return "error fetching URL: " + e.getMessage();
        }
    }
}
