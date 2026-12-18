package io.github.git13166956007.aster.event;

import java.util.Objects;

public record EventKey<T>(String name, Class<T> payloadType, EventSchema<T> schema) {
    public EventKey {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("event name must not be blank");
        Objects.requireNonNull(payloadType, "payloadType");
        schema = schema == null ? EventSchema.of("core", 1) : schema;
    }

    public EventKey(String name, Class<T> payloadType) {
        this(name, payloadType, EventSchema.of("core", 1));
    }

    public boolean accepts(T payload) { return schema.accepts(payload); }
    public String owner() { return schema.owner(); }
    public int version() { return schema.version(); }

    @Override
    public String toString() { return name + "<" + payloadType.getSimpleName() + "> v" + version(); }
}
