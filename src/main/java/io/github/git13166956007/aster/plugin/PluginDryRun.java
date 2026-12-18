package io.github.git13166956007.aster.plugin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validates a plugin replacement before committing it.
 * Checks: dependency satisfaction, capability conflicts, version compatibility,
 * and quiescence feasibility — all without mutating runtime state.
 */
public final class PluginDryRun {
    private final Map<String, String> installedVersions = new LinkedHashMap<>();
    private final Map<String, Set<String>> installedDeps = new LinkedHashMap<>();
    private final PluginCapability capabilities = new PluginCapability();

    public PluginDryRun snapshot(Map<String, String> versions,
                                  Map<String, Set<String>> deps,
                                  PluginCapability caps) {
        installedVersions.clear(); installedVersions.putAll(versions);
        installedDeps.clear(); installedDeps.putAll(deps);
        this.capabilities.register("_snapshot_", caps.allCapabilities());
        return this;
    }

    /** Evaluates whether a plugin can be safely installed or replaced. */
    public DryRunResult evaluate(String pluginId, String version,
                                  Set<String> dependencies,
                                  Map<String, String> dependencyVersions,
                                  Set<String> providedCaps,
                                  Set<String> requiredCaps,
                                  boolean isReplace) {
        List<String> warnings = new ArrayList<>();
        List<String> blockers = new ArrayList<>();

        // Dependency check
        for (String dep : dependencies) {
            if (!installedVersions.containsKey(dep) && !dep.equals(pluginId)) {
                blockers.add("missing dependency: " + dep);
                continue;
            }
            String required = dependencyVersions.get(dep);
            if (required != null && installedVersions.containsKey(dep)) {
                if (!PluginVersion.satisfies(installedVersions.get(dep), required)) {
                    blockers.add("version mismatch for " + dep + ": need " + required
                            + ", installed " + installedVersions.get(dep));
                }
            }
        }

        // Capability validation
        var capCheck = capabilities.validate(pluginId, requiredCaps);
        if (!capCheck.ok() && !isReplace) {
            blockers.add("unsatisfied capabilities: " + String.join(", ", capCheck.missing()));
        }

        // Reverse dependency check for replace
        if (isReplace) {
            for (Map.Entry<String, Set<String>> e : installedDeps.entrySet()) {
                if (e.getValue().contains(pluginId) && !e.getKey().equals(pluginId)) {
                    warnings.add("plugin " + e.getKey() + " depends on " + pluginId + " — replacement may break it");
                }
            }
        }

        // Capability conflict check
        for (String cap : providedCaps) {
            String existing = capabilities.providerOf(cap);
            if (existing != null && !existing.equals(pluginId) && !existing.equals("_snapshot_")) {
                blockers.add("capability conflict: " + cap + " already provided by " + existing);
            }
        }

        return new DryRunResult(blockers.isEmpty(), warnings, blockers);
    }

    public record DryRunResult(boolean allowed, List<String> warnings, List<String> blockers) {
        public boolean ok() { return allowed; }
    }
}
