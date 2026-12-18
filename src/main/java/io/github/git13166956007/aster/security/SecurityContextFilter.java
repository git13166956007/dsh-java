package io.github.git13166956007.aster.security;

import java.io.IOException;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;

/**
 * Post-request filter that clears the SecurityContext thread-local.
 * Runs AFTER AuthenticationFilter (order 2), ensuring the Principal
 * is available throughout the request lifecycle and cleaned up afterward.
 */
public final class SecurityContextFilter implements Filter {
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContext.clear();
        }
    }
}
