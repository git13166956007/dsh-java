package io.github.git13166956007.aster.event;

@FunctionalInterface
public interface ContextualEventHandler<T> {
    EventOutcome<T> handle(T event, EventNext<T> next, EventContext context) throws Exception;
}
