package io.github.git13166956007.aster.event;

@FunctionalInterface
public interface EventHandler<T> {
    EventOutcome<T> handle(T event, EventNext<T> next) throws Exception;
}
