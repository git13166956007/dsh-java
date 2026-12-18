package io.github.git13166956007.aster.security;

import java.util.Optional;

/** Resolves the application master key without exposing its storage mechanism to stores. */
public interface MasterKeyResolver {
    Optional<String> currentKey();

    Optional<String> previousKey();

    static MasterKeyResolver inline(String currentKey, String previousKey) {
        return new MasterKeyResolver() {
            @Override
            public Optional<String> currentKey() {
                return Optional.ofNullable(currentKey).filter(value -> !value.isBlank()).map(String::trim);
            }

            @Override
            public Optional<String> previousKey() {
                return Optional.ofNullable(previousKey).filter(value -> !value.isBlank()).map(String::trim);
            }
        };
    }
}
