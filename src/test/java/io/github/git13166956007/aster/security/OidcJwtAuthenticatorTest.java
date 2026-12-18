package io.github.git13166956007.aster.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;

class OidcJwtAuthenticatorTest {
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    @Test
    void requiresHttpsDiscoveryUrl() {
        assertThatThrownBy(() -> new OidcJwtAuthenticator(
                "http://issuer/.well-known/openid-configuration",
                "https://issuer.example",
                "aster",
                "tid",
                "default",
                List.of("roles"),
                java.util.Map.of(),
                3600,
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("HTTPS");
    }

    @Test
    void ignoresMalformedToken() {
        OidcJwtAuthenticator authenticator = authenticator();
        assertThat(authenticator.authenticate(null)).isEmpty();
        assertThat(authenticator.authenticate("not-a-jwt")).isEmpty();
        assertThat(authenticator.authenticate("a.b")).isEmpty();
    }

    @Test
    void validatesIssuerAudienceAndExpiryBeforeFetchingKeys() {
        OidcJwtAuthenticator authenticator = authenticator();
        String header = encode("{\"alg\":\"RS256\",\"kid\":\"test\"}");
        assertThat(authenticator.authenticate(jwt(header,
                "{\"iss\":\"https://wrong.example\",\"sub\":\"user\",\"exp\":4102444800}"))).isEmpty();
        assertThat(authenticator.authenticate(jwt(header,
                "{\"iss\":\"https://issuer.example\",\"sub\":\"user\",\"exp\":4102444800,\"aud\":\"other\"}")))
                .isEmpty();
        assertThat(authenticator.authenticate(jwt(header,
                "{\"iss\":\"https://issuer.example\",\"sub\":\"user\",\"exp\":1}"))).isEmpty();
    }

    private OidcJwtAuthenticator authenticator() {
        return new OidcJwtAuthenticator(
                "https://issuer.example/.well-known/openid-configuration",
                "https://issuer.example",
                "aster",
                "tid",
                "default",
                List.of("roles"),
                java.util.Map.of(),
                3600,
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void mapsConfiguredGroupsToRuntimeRolesBeforeDefaultRole() {
        OidcJwtAuthenticator authenticator = new OidcJwtAuthenticator(
                "https://issuer.example/.well-known/openid-configuration",
                "https://issuer.example",
                null,
                "tid",
                "default",
                List.of("groups"),
                java.util.Map.of("platform-admins", java.util.Set.of("admin", "operator")),
                3600,
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC));
        var claims = new tools.jackson.databind.ObjectMapper().readTree(
                "{\"groups\":[\"platform-admins\",\"unknown\"]}");

        var roles = authenticator.extractRoles(claims);

        assertThat(roles).contains("admin", "operator");
    }

    private static String encode(String value) {
        return ENCODER.encodeToString(value.getBytes());
    }

    private static String jwt(String header, String claims) {
        return header + "." + claims + ".sig";
    }

}
