package io.github.git13166956007.aster.security;

import java.io.IOException;
import java.util.Set;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Requires admin role for config-mutating endpoints.
 * Skips: /health, /chat, /chat/stream, GET endpoints, and the anonymous fallback path.
 */
public final class AdminAuthorizationFilter implements Filter {
    private static final Set<String> PUBLIC_POST_PATHS = Set.of(
            "/api/v1/chat", "/api/v1/chat/stream", "/api/v1/plugins/load"
    );
    private static final Set<String> ADMIN_ACTIONS = Set.of(
            "POST", "PUT", "PATCH", "DELETE"
    );

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;

        if (!requiresAdmin(httpRequest)) {
            chain.doFilter(request, response);
            return;
        }

        Principal principal = SecurityContext.get();
        if (principal != null && principal.hasRole("admin")) {
            chain.doFilter(request, response);
            return;
        }

        HttpServletResponse httpResponse = (HttpServletResponse) response;
        httpResponse.setStatus(403);
        httpResponse.setContentType("application/json");
        httpResponse.getWriter().write("{\"error\":\"admin role required\"}");
    }

    private static boolean requiresAdmin(HttpServletRequest request) {
        String method = request.getMethod().toUpperCase();
        if (!ADMIN_ACTIONS.contains(method)) return false;

        String path = request.getRequestURI();
        // Some POST endpoints are public (chat, tool approval)
        if ("POST".equals(method) && PUBLIC_POST_PATHS.contains(path)) return false;
        // Run approval is also POST but specific
        if ("POST".equals(method) && path.matches("/api/v1/runs/[^/]+/approval")) return false;

        return true;
    }
}
