package io.github.git13166956007.aster.plugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Capability-based dependency resolution for plugin installation.
 * Each plugin declares capabilities it provides and requires.
 * The resolver detects conflicts (two plugins providing the same capability)
 * and unsatisfied required capabilities.
 */
public final class PluginCapability {
    private final Map<String, String> providedBy = new LinkedHashMap<>();
    private final Map<String, List<String>> dependents = new LinkedHashMap<>();

    /** Records that a plugin provides a set of capabilities. */
    public void register(String pluginId, Set<String> capabilities) {
        for (String cap : capabilities) {
            String existing = providedBy.putIfAbsent(cap, pluginId);
            if (existing != null && !existing.equals(pluginId)) {
                throw new CapabilityConflictException(cap, existing, pluginId);
            }
            dependents.computeIfAbsent(cap, k -> new ArrayList<>()).add(pluginId);
        }
    }

    /** Removes all capabilities provided by a plugin. */
    public void unregister(String pluginId, Set<String> capabilities) {
        for (String cap : capabilities) {
            providedBy.remove(cap, pluginId);
            dependents.remove(cap);
        }
    }

    /** Checks that all required capabilities are satisfied. */
    public ValidationResult validate(String pluginId, Set<String> required) {
        List<String> missing = new ArrayList<>();
        for (String req : required) {
            if (!providedBy.containsKey(req)) missing.add(req);
        }
        return new ValidationResult(missing.isEmpty(), missing);
    }

    /** Returns which plugins depend on a given capability. */
    public List<String> dependentsOf(String capability) {
        return Collections.unmodifiableList(dependents.getOrDefault(capability, List.of()));
    }

    public Set<String> allCapabilities() { return Set.copyOf(providedBy.keySet()); }
    public String providerOf(String capability) { return providedBy.get(capability); }

    public record ValidationResult(boolean satisfied, List<String> missing) {
        public boolean ok() { return satisfied; }
    }

    public static final class CapabilityConflictException extends RuntimeException {
        private final String capability, pluginA, pluginB;
        public CapabilityConflictException(String capability, String a, String b) {
            super("capability conflict: " + capability + " provided by both " + a + " and " + b);
            this.capability = capability; this.pluginA = a; this.pluginB = b;
        }
        public String capability() { return capability; }
        public String pluginA() { return pluginA; }
        public String pluginB() { return pluginB; }
    }
}
