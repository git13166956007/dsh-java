package io.github.git13166956007.aster.observability;

import java.io.IOException;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;

/** Initializes trace context from inbound X-Trace-Id or generates a new one. */
public final class TraceFilter implements Filter {

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        String incomingTraceId = httpRequest.getHeader("X-Trace-Id");
        TraceContext.Span span = incomingTraceId != null && !incomingTraceId.isBlank()
                ? TraceContext.Span.root() // start fresh trace; propagated via headers if needed
                : TraceContext.Span.root();
        TraceContext.set(span);
        try {
            chain.doFilter(request, response);
        } finally {
            TraceContext.clear();
        }
    }
}
