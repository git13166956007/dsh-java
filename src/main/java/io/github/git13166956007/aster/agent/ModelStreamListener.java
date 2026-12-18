package io.github.git13166956007.aster.agent;

@FunctionalInterface
public interface ModelStreamListener {
    void onText(String delta);

    default void onReasoning(String delta) {
    }
}
