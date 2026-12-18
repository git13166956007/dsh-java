package io.github.git13166956007.aster.event;

@FunctionalInterface
public interface EventNext<T> {
    EventOutcome<T> proceed(T event) throws Exception;
}
