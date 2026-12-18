package io.github.git13166956007.aster.plugin;

@FunctionalInterface
public interface Registration extends AutoCloseable {
    @Override
    void close();
}
