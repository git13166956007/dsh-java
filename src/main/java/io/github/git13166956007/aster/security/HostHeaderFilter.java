package io.github.git13166956007.aster.security;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Rejects requests whose Host header is outside the configured allowlist. */
public final class HostHeaderFilter implements Filter {
    private final List<String> allowedHosts;

    public HostHeaderFilter(List<String> allowedHosts) {
        this.allowedHosts = allowedHosts == null ? List.of() : allowedHosts.stream()
                .filter(host -> host != null && !host.isBlank())
                .map(HostHeaderFilter::normalizeHost)
                .toList();
    }

    public boolean enabled() {
        return !allowedHosts.isEmpty();
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!enabled()) {
            chain.doFilter(request, response);
            return;
        }
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;
        String host = normalizeHost(httpRequest.getHeader("Host"));
        if (host != null && allowedHosts.contains(host)) {
            chain.doFilter(request, response);
            return;
        }
        httpResponse.setStatus(HttpServletResponse.SC_FORBIDDEN);
        httpResponse.setContentType("application/json");
        httpResponse.getWriter().write("{\"error\":\"invalid-host\"}");
    }

    private static String normalizeHost(String value) {
        if (value == null || value.isBlank()) return null;
        String host = value.trim().toLowerCase(Locale.ROOT);
        if (host.startsWith("[") && host.contains("]")) {
            int end = host.indexOf(']');
            return host.substring(0, end + 1);
        }
        int port = host.lastIndexOf(':');
        return port < 0 ? host : host.substring(0, port);
    }
}
