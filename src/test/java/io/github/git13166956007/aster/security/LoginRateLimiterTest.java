package io.github.git13166956007.aster.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class LoginRateLimiterTest {
    @Test
    void blocksAfterConfiguredFailuresAndResetsAfterSuccess() {
        LoginRateLimiter limiter = new LoginRateLimiter(2, Duration.ofMinutes(5), Duration.ofMinutes(1));

        limiter.recordFailure("client-a");
        assertThat(limiter.allowed("client-a")).isTrue();
        limiter.recordFailure("client-a");
        assertThat(limiter.allowed("client-a")).isFalse();
        assertThat(limiter.retryAfterSeconds("client-a")).isBetween(1L, 60L);

        limiter.recordSuccess("client-a");
        assertThat(limiter.allowed("client-a")).isTrue();
    }

    @Test
    void authenticationFilterRejectsBlockedClientBeforeStoreCall() throws Exception {
        ApiKeyStore store = new InMemoryApiKeyStore();
        store.register("valid-key", new Principal("user", "default", Set.of("admin")));
        LoginRateLimiter limiter = new LoginRateLimiter(1, Duration.ofMinutes(5), Duration.ofMinutes(1));
        limiter.recordFailure("192.0.2.10");
        AuthenticationFilter filter = new AuthenticationFilter(store, true, limiter, null);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/health");
        request.setRemoteAddr("192.0.2.10");
        request.addHeader("X-Api-Key", "valid-key");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean();

        filter.doFilter(request, response, (req, res) -> invoked.set(true));

        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isNotBlank();
        assertThat(response.getContentAsString()).isEqualTo("{\"error\":\"too-many-attempts\"}");
        assertThat(invoked).isFalse();
    }

    @Test
    void authenticationFilterRecordsFailuresAndSuccesses() throws Exception {
        ApiKeyStore store = new InMemoryApiKeyStore();
        store.register("valid-key", new Principal("user", "default", Set.of("admin")));
        LoginRateLimiter limiter = new LoginRateLimiter(1, Duration.ofMinutes(5), Duration.ofMinutes(1));
        AuthenticationFilter filter = new AuthenticationFilter(store, true, limiter, null);
        MockHttpServletRequest failed = new MockHttpServletRequest("GET", "/api/v1/health");
        failed.setRemoteAddr("192.0.2.11");
        failed.addHeader("X-Api-Key", "invalid-key");
        MockHttpServletResponse failedResponse = new MockHttpServletResponse();
        MockHttpServletRequest success = new MockHttpServletRequest("GET", "/api/v1/health");
        success.setRemoteAddr("192.0.2.12");
        success.addHeader("X-Api-Key", "valid-key");
        MockHttpServletResponse successResponse = new MockHttpServletResponse();

        filter.doFilter(failed, failedResponse, (req, res) -> { });
        filter.doFilter(success, successResponse, (req, res) -> successResponse.setStatus(200));

        assertThat(failedResponse.getStatus()).isEqualTo(401);
        assertThat(successResponse.getStatus()).isEqualTo(200);
        assertThat(limiter.allowed("192.0.2.11")).isFalse();
        assertThat(limiter.allowed("192.0.2.12")).isTrue();
    }
}
