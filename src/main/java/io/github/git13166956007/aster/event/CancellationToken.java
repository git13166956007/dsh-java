package io.github.git13166956007.aster.event;

public interface CancellationToken {
    boolean isCancelled();

    default void throwIfCancelled() {
        if (isCancelled()) throw new EventCancelledException();
    }
}
