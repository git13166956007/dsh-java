package io.github.git13166956007.aster.security;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory API key store for non-persistent mode and testing. */
public final class InMemoryApiKeyStore implements ApiKeyStore {
    private final Map<String, Principal> keys = new ConcurrentHashMap<String, Principal>();

    @Override
    public void register(String apiKey, Principal principal) {
        if (apiKey == null || apiKey.isBlank() || principal == null) {
            throw new IllegalArgumentException("apiKey and principal are required");
        }
        keys.put(ApiKeyStore.sha256(apiKey), principal);
    }

    @Override
    public Optional<Principal> authenticate(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) return Optional.empty();
        return Optional.ofNullable(keys.get(ApiKeyStore.sha256(apiKey)));
    }

    @Override
    public boolean isEmpty() {
        return keys.isEmpty();
    }
}
