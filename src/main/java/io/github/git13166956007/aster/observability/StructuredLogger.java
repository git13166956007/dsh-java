package io.github.git13166956007.aster.observability;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Emits JSON-structured log lines with trace correlation. */
public final class StructuredLogger {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final Logger delegate;

    private StructuredLogger(Logger delegate) { this.delegate = delegate; }

    public static StructuredLogger of(Class<?> clazz) {
        return new StructuredLogger(LoggerFactory.getLogger(clazz));
    }

    public static StructuredLogger of(String name) {
        return new StructuredLogger(LoggerFactory.getLogger(name));
    }

    public void info(String message, Map<String, Object> fields) {
        delegate.info(format("INFO", message, fields));
    }

    public void warn(String message, Map<String, Object> fields) {
        delegate.warn(format("WARN", message, fields));
    }

    public void error(String message, Throwable error) {
        Map<String, Object> fields = new LinkedHashMap<>();
        if (error != null) {
            fields.put("error", error.getMessage());
            StringWriter sw = new StringWriter();
            error.printStackTrace(new PrintWriter(sw));
            fields.put("stackTrace", sw.toString());
        }
        delegate.error(format("ERROR", message, fields));
    }

    public void event(String eventType, String resourceType, String resourceId, Map<String, Object> extra) {
        Map<String, Object> fields = extra == null ? new LinkedHashMap<>() : new LinkedHashMap<>(extra);
        fields.put("eventType", eventType);
        fields.put("resourceType", resourceType);
        if (resourceId != null) fields.put("resourceId", resourceId);
        delegate.info(format("INFO", eventType, fields));
    }

    private String format(String level, String message, Map<String, Object> fields) {
        try {
            Map<String, Object> record = new LinkedHashMap<>();
            record.put("ts", Instant.now().toString());
            record.put("level", level);
            record.put("message", message);
            String traceId = TraceContext.traceId();
            if (traceId != null) record.put("traceId", traceId);
            record.putAll(fields);
            return MAPPER.writeValueAsString(record);
        } catch (Exception e) {
            return message;
        }
    }
}
