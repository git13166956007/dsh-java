package io.github.git13166956007.aster.security;

import java.io.IOException;
import java.time.Duration;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Verifies the API key and binds the principal to the request thread. */
public final class AuthenticationFilter implements Filter {
    private static final int DEFAULT_MAX_FAILURES = 10;
    private static final Duration DEFAULT_FAILURE_WINDOW = Duration.ofMinutes(5);
    private static final Duration DEFAULT_BLOCK_DURATION = Duration.ofMinutes(5);

    private final ApiKeyStore store;
    private final boolean enforce;
    private final LoginRateLimiter rateLimiter;
    private final AuditLogger auditLogger;
    private final OidcJwtAuthenticator oidcAuthenticator;

    public AuthenticationFilter(ApiKeyStore store, boolean enforce) {
        this(store, enforce, new LoginRateLimiter(
                DEFAULT_MAX_FAILURES, DEFAULT_FAILURE_WINDOW, DEFAULT_BLOCK_DURATION), null);
    }

    public AuthenticationFilter(
            ApiKeyStore store,
            boolean enforce,
            LoginRateLimiter rateLimiter,
            AuditLogger auditLogger,
            OidcJwtAuthenticator oidcAuthenticator) {
        this.store = store;
        this.enforce = enforce;
        this.rateLimiter = rateLimiter;
        this.auditLogger = auditLogger;
        this.oidcAuthenticator = oidcAuthenticator;
    }

    public AuthenticationFilter(
            ApiKeyStore store,
            boolean enforce,
            LoginRateLimiter rateLimiter,
            AuditLogger auditLogger) {
        this(store, enforce, rateLimiter, auditLogger, null);
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;
        String clientKey = resolveClientKey(httpRequest);
        long retryAfterSeconds = rateLimiter.retryAfterSeconds(clientKey);
        if (retryAfterSeconds > 0) {
            audit(null, "AUTH_RATE_LIMITED", "rate limited for " + retryAfterSeconds + "s");
            httpResponse.setStatus(429);
            httpResponse.setHeader("Retry-After", Long.toString(retryAfterSeconds));
            httpResponse.setContentType("application/json");
            httpResponse.getWriter().write("{\"error\":\"too-many-attempts\"}");
            return;
        }
        String apiKey = resolveApiKey(httpRequest);
            if (oidcAuthenticator != null && apiKey != null && apiKey.contains(".")) {
                var oidcPrincipal = oidcAuthenticator.authenticate(apiKey);
                if (oidcPrincipal.isPresent()) {
                    rateLimiter.recordSuccess(clientKey);
                    SecurityContext.set(oidcPrincipal.get());
                    chain.doFilter(request, response);
                    return;
                }
            }
            var principal = store.authenticate(apiKey);
            if (principal.isPresent()) {
                rateLimiter.recordSuccess(clientKey);
                SecurityContext.set(principal.get());
                chain.doFilter(request, response);
                return;
            }
            if (!enforce && !store.nonEmpty()) {
                rateLimiter.recordSuccess(clientKey);
                SecurityContext.set(new Principal("anonymous", "default", java.util.Set.of("admin")));
                chain.doFilter(request, response);
                return;
            }
            rateLimiter.recordFailure(clientKey);
            audit(null, "AUTH_FAILED", "invalid API key");
            httpResponse.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            httpResponse.setContentType("application/json");
            httpResponse.getWriter().write("{\"error\":\"unauthorized\"}");
    }

    private static String resolveApiKey(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) return header.substring(7).trim();
        String alternative = request.getHeader("X-Api-Key");
        return alternative == null ? null : alternative.trim();
    }

    private static String resolveClientKey(HttpServletRequest request) {
        String address = request.getRemoteAddr();
        return address == null || address.isBlank() ? "unknown" : address.trim();
    }

    private void audit(Principal principal, String action, String detail) {
        if (auditLogger == null) return;
        auditLogger.log(principal, action, "authentication", "api-key", "DENIED", detail);
    }
}
