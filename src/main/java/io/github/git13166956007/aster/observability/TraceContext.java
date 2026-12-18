package io.github.git13166956007.aster.observability;

import java.util.UUID;

public final class TraceContext {
    private static final ThreadLocal<Span> CURRENT = new ThreadLocal<>();

    private TraceContext() {}

    public record Span(String traceId, String spanId, String parentSpanId) {
        public Span {
            if (traceId == null || traceId.isBlank()) traceId = UUID.randomUUID().toString();
            if (spanId == null || spanId.isBlank()) spanId = UUID.randomUUID().toString();
        }

        public Span newChild() {
            return new Span(traceId, UUID.randomUUID().toString(), spanId);
        }

        public static Span root() {
            String traceId = UUID.randomUUID().toString();
            return new Span(traceId, UUID.randomUUID().toString(), null);
        }
    }

    public static void set(Span span) { CURRENT.set(span); }
    public static Span get() { return CURRENT.get(); }
    public static String traceId() { Span s = CURRENT.get(); return s == null ? null : s.traceId(); }
    public static void clear() { CURRENT.remove(); }

    public static Span beginChild() {
        Span parent = CURRENT.get();
        Span child = parent == null ? Span.root() : parent.newChild();
        CURRENT.set(child);
        return parent;
    }

    public static void endChild(Span previous) {
        if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
    }
}
