package io.github.git13166956007.aster.event;

import java.util.regex.Pattern;

/**
 * Typed event schema with owner, version and a validator.
 * Every EventKey now carries a schema that gates payload acceptance.
 */
public record EventSchema<T>(String owner, int version, java.util.function.Predicate<T> validator) {
    private static final Pattern OWNER_PATTERN = Pattern.compile("[a-z][a-z0-9._-]{0,63}");

    public EventSchema {
        if (owner == null || !OWNER_PATTERN.matcher(owner).matches())
            throw new IllegalArgumentException("event schema owner must match " + OWNER_PATTERN);
        if (version < 1) throw new IllegalArgumentException("event schema version must be >= 1");
        validator = validator == null ? payload -> true : validator;
    }

    public boolean accepts(T payload) { return validator.test(payload); }

    public static <T> EventSchema<T> of(String owner, int version) {
        return new EventSchema<>(owner, version, null);
    }

    public EventSchema<T> withValidator(java.util.function.Predicate<T> v) {
        return new EventSchema<>(owner, version, v);
    }
}
