package io.github.git13166956007.aster.plugin;

import java.util.function.Consumer;
import java.util.Set;
import io.github.git13166956007.aster.event.EventHandler;
import io.github.git13166956007.aster.event.EventKey;
import io.github.git13166956007.aster.service.ServiceKey;

public interface PluginContext {
    <T> T service(ServiceKey<T> key);

    <T> Registration provide(ServiceKey<T> key, T service);

    Registration on(String event, Consumer<Object> listener);

    <T> Registration on(EventKey<T> event, EventHandler<T> listener);

    void effect(AutoCloseable closeable);

    default void requireCapability(String capability) {
        throw new UnsupportedOperationException("capability negotiation is not available");
    }

    default Set<String> capabilities() {
        return Set.of();
    }

    default PluginLease acquire() {
        return PluginLease.NOOP;
    }
}
