package io.github.git13166956007.aster.security;

import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.Signature;
import java.security.spec.RSAPublicKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Validates signed OIDC access or ID tokens and maps standard claims to the runtime Principal. */
public final class OidcJwtAuthenticator {
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();

    private final ObjectMapper mapper;
    private final HttpClient client;
    private final Clock clock;
    private final String discoveryUrl;
    private final String issuer;
    private final String audience;
    private final String tenantClaim;
    private final String defaultTenant;
    private final Set<String> rolesClaim;
    private final Map<String, Set<String>> groupRoles;
    private final ConcurrentHashMap<String, CachedKey> keys = new ConcurrentHashMap<String, CachedKey>();
    private volatile String jwksUri;
    private volatile long keysLoadedAt;
    private final long keyCacheSeconds;

    public OidcJwtAuthenticator(
            String discoveryUrl,
            String issuer,
            String audience,
            String tenantClaim,
            String defaultTenant,
            List<String> rolesClaim,
            Map<String, Set<String>> groupRoles,
            long keyCacheSeconds,
            Clock clock) {
        if (discoveryUrl == null || !discoveryUrl.startsWith("https://")) {
            throw new IllegalArgumentException("OIDC discovery URL must use HTTPS");
        }
        if (issuer == null || issuer.isBlank()) throw new IllegalArgumentException("OIDC issuer is required");
        this.discoveryUrl = discoveryUrl.trim();
        this.issuer = issuer.trim();
        this.audience = audience == null || audience.isBlank() ? null : audience.trim();
        this.tenantClaim = tenantClaim == null || tenantClaim.isBlank() ? "tid" : tenantClaim.trim();
        this.defaultTenant = defaultTenant == null || defaultTenant.isBlank() ? "default" : defaultTenant.trim();
        this.rolesClaim = rolesClaim == null ? Set.of("roles") : Set.copyOf(rolesClaim);
        this.groupRoles = groupRoles == null ? Map.of() : deepCopy(groupRoles);
        this.keyCacheSeconds = keyCacheSeconds;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.mapper = new ObjectMapper();
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    public boolean enabled() {
        return true;
    }

    public java.util.Optional<Principal> authenticate(String token) {
        if (token == null || !token.contains(".")) return java.util.Optional.empty();
        try {
            String[] parts = token.split("\\.", -1);
            if (parts.length != 3 || parts[0].isBlank() || parts[1].isBlank() || parts[2].isBlank()) {
                return java.util.Optional.empty();
            }
            JsonNode header = mapper.readTree(fromJsonBase64(parts[0]));
            JsonNode claims = mapper.readTree(fromJsonBase64(parts[1]));
            if (!"JWT".equals(header.path("alg").asString(""))) return java.util.Optional.empty();
            if (!issuer.equals(claims.path("iss").asString(""))) return java.util.Optional.empty();
            if (audience != null) {
                boolean matches = false;
                JsonNode audienceClaim = claims.path("aud");
                if (audienceClaim.isTextual()) matches = audience.equals(audienceClaim.asString());
                else if (audienceClaim.isArray()) {
                    for (JsonNode item : audienceClaim) matches |= audience.equals(item.asString());
                }
                if (!matches) return java.util.Optional.empty();
            }
            JsonNode expiry = claims.path("exp");
            if (!expiry.canConvertToLong() || Instant.ofEpochSecond(expiry.asLong())
                    .isBefore(clock.instant())) {
                return java.util.Optional.empty();
            }
            JsonNode notBefore = claims.path("nbf");
            if (notBefore.canConvertToLong()
                    && Instant.ofEpochSecond(notBefore.asLong()).isAfter(clock.instant().plusSeconds(30))) {
                return java.util.Optional.empty();
            }
            if (!verifySignature(header.path("kid").asString(""), parts[2])) {
                return java.util.Optional.empty();
            }
            return java.util.Optional.of(toPrincipal(claims));
        } catch (Exception exception) {
            return java.util.Optional.empty();
        }
    }

    private Principal toPrincipal(JsonNode claims) {
        String userId = claims.path("sub").asString("");
        if (userId.isBlank()) throw new IllegalArgumentException("token subject is required");
        String tenant = claims.path(tenantClaim).asString(defaultTenant);
        Set<String> roles = extractRoles(claims);
        if (roles.isEmpty()) roles.add("user");
        return new Principal(userId, tenant, roles);
    }

    Set<String> extractRoles(JsonNode claims) {
        Set<String> roles = new LinkedHashSet<String>();
        for (String claim : rolesClaim) {
            JsonNode values = claims.path(claim);
            if (values.isArray()) {
                for (JsonNode item : values) {
                    if (item.isTextual()) roles.add(item.asString());
                }
            } else if (values.isTextual()) {
                roles.add(values.asString());
            }
        }
        for (String claim : rolesClaim) {
            JsonNode groups = claims.path(claim);
            List<String> groupNames = new java.util.ArrayList<String>();
            if (groups.isArray()) {
                for (JsonNode item : groups) {
                    if (item.isTextual()) groupNames.add(item.asString());
                }
            } else if (groups.isTextual()) {
                groupNames.add(groups.asString());
            }
            for (String group : groupNames) {
                Set<String> mapped = groupRoles.get(group);
                if (mapped != null) roles.addAll(mapped);
            }
        }
        return roles;
    }

    private boolean verifySignature(String kid, String signedContent) throws Exception {
        CachedKey key = lookupKey(kid);
        if (key == null) return false;
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initVerify(key.key());
        signature.update(signedContent.getBytes(StandardCharsets.US_ASCII));
        return signature.verify(URL_DECODER.decode(lastSegment(signedContent)));
    }

    private CachedKey lookupKey(String kid) throws Exception {
        refreshKeys(false);
        CachedKey cached = keys.get(kid);
        if (cached == null) {
            refreshKeys(true);
            cached = keys.get(kid);
        }
        return cached;
    }

    private synchronized void refreshKeys(boolean force)
            throws IOException, InterruptedException, java.security.GeneralSecurityException {
        long now = clock.instant().getEpochSecond();
        if (!force && jwksUri != null && now - keysLoadedAt < keyCacheSeconds) return;
        if (jwksUri == null) {
            JsonNode metadata = mapper.readTree(fetch(discoveryUrl));
            String uri = metadata.path("jwks_uri").asString("");
            if (uri.isBlank() || !uri.startsWith("https://")) {
                throw new IllegalStateException("OIDC discovery did not return an HTTPS jwks_uri");
            }
            jwksUri = uri;
        }
        JsonNode document = mapper.readTree(fetch(jwksUri));
        ConcurrentHashMap<String, CachedKey> refreshed = new ConcurrentHashMap<String, CachedKey>();
        for (JsonNode item : document.path("keys")) {
            if (!"RSA".equals(item.path("kty").asString("")) || !"sig".equals(item.path("use").asString("sig"))) {
                continue;
            }
            if (!"RS256".equals(item.path("alg").asString("RS256"))) continue;
            String id = item.path("kid").asString("");
            BigInteger modulus = new BigInteger(1, URL_DECODER.decode(item.path("n").asString("")));
            BigInteger exponent = new BigInteger(1, URL_DECODER.decode(item.path("e").asString("")));
            RSAPublicKeySpec spec = new RSAPublicKeySpec(modulus, exponent);
            refreshed.put(id, new CachedKey(KeyFactory.getInstance("RSA").generatePublic(spec)));
        }
        keys.clear();
        keys.putAll(refreshed);
        keysLoadedAt = now;
    }

    private String fetch(String uri) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(uri)).timeout(Duration.ofSeconds(5)).GET().build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("OIDC endpoint returned HTTP " + response.statusCode());
        }
        return response.body();
    }

    private static String lastSegment(String signedContent) {
        int index = signedContent.lastIndexOf('.');
        return index < 0 ? signedContent : signedContent.substring(index + 1);
    }

    private static String fromJsonBase64(String value) {
        return new String(URL_DECODER.decode(value), StandardCharsets.UTF_8);
    }

    private static Map<String, Set<String>> deepCopy(Map<String, Set<String>> value) {
        java.util.LinkedHashMap<String, Set<String>> result = new java.util.LinkedHashMap<String, Set<String>>();
        value.forEach((key, roles) -> result.put(key, Set.copyOf(roles == null ? java.util.Set.<String>of() : roles)));
        return java.util.Map.copyOf(result);
    }

    private record CachedKey(java.security.PublicKey key) {
    }
}
