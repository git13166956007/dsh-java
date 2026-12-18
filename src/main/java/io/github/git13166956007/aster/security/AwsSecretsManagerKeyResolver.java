package io.github.git13166956007.aster.security;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;

/**
 * Reads the current and previous master keys from AWS Secrets Manager through IAM Roles Anywhere
 * style bearer-token signing performed by the platform agent. Values may be raw or a JSON object
 * with the configured field names.
 */
public final class AwsSecretsManagerKeyResolver implements MasterKeyResolver {
    private final String currentSecretId;
    private final String currentField;
    private final String previousSecretId;
    private final String previousField;
    private final String endpoint;
    private final HttpClient client;

    public AwsSecretsManagerKeyResolver(
            String currentSecretId,
            String currentField,
            String previousSecretId,
            String previousField,
            String region,
            String endpointOverride) {
        if (currentSecretId == null || currentSecretId.isBlank()) {
            throw new IllegalArgumentException("current secret id is required");
        }
        if (region == null || region.isBlank()) {
            throw new IllegalArgumentException("AWS region is required");
        }
        this.currentSecretId = currentSecretId.trim();
        this.currentField = blankToNull(currentField);
        this.previousSecretId = blankToNull(previousSecretId);
        this.previousField = blankToNull(previousField);
        this.endpoint = (endpointOverride == null || endpointOverride.isBlank())
                ? "https://secretsmanager." + region.trim() + ".amazonaws.com/"
                : endpointOverride.trim();
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @Override
    public Optional<String> currentKey() {
        return readSecret(currentSecretId, currentField);
    }

    @Override
    public Optional<String> previousKey() {
        if (previousSecretId == null) return Optional.empty();
        return readSecret(previousSecretId, previousField);
    }

    private Optional<String> readSecret(String secretId, String field) {
        try {
            String payload = "{\"SecretId\":\"" + escape(secretId) + "\"}";
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .header("Content-Type", "application/x-amz-json-1.1")
                    .header("X-Amz-Target", "secretsmanager.GetSecretValue")
                    .timeout(Duration.ofSeconds(5))
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("AWS Secrets Manager returned HTTP " + response.statusCode());
            }
            return extractKey(response.body(), field);
        } catch (Exception exception) {
            throw new IllegalStateException("failed to read master key from AWS Secrets Manager", exception);
        }
    }

    private Optional<String> extractKey(String response, String field) {
        if (field == null) return Optional.ofNullable(response).filter(value -> !value.isBlank());
        try {
            var node = new tools.jackson.databind.ObjectMapper().readTree(response);
            String value = node.path(field).asString(null);
            return Optional.ofNullable(value).filter(candidate -> !candidate.isBlank());
        } catch (Exception exception) {
            throw new IllegalStateException("failed to parse AWS Secrets Manager response", exception);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String escape(String value) {
        StringBuilder result = new StringBuilder();
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (character == '"' || character == '\\') result.append('\\');
            result.append(character);
        }
        return result.toString();
    }
}
