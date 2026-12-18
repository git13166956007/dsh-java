package io.github.git13166956007.aster.agent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class SubAgentProfileRegistry {
    private final SubAgentProfileStore store;
    private final int defaultMaxTurns;
    private final Map<String, SubAgentProfileData> profiles = new LinkedHashMap<String, SubAgentProfileData>();
    private final Map<String, Set<String>> activeReservations = new LinkedHashMap<String, Set<String>>();
    private String loadedTenant;

    public SubAgentProfileRegistry(SubAgentProfileStore store, int defaultMaxTurns) {
        if (defaultMaxTurns < 1) throw new IllegalArgumentException("defaultMaxTurns must be positive");
        this.store = store;
        this.defaultMaxTurns = defaultMaxTurns;
        this.loadedTenant = io.github.git13166956007.aster.security.TenantContext.get();
        try { profiles.putAll(index(store.list())); }
        catch (Exception exception) { throw new IllegalStateException("failed to load sub-agent profiles", exception); }
    }

    public synchronized List<SubAgentProfile> list() {
        reloadForCurrentTenant();
        return profiles.values().stream().map(SubAgentProfile::from).toList();
    }

    public synchronized SubAgentProfile find(String id) {
        reloadForCurrentTenant();
        SubAgentProfileData profile = profiles.get(id);
        return profile == null ? null : SubAgentProfile.from(profile);
    }

    public synchronized SubAgentProfileData resolve(String id) {
        reloadForCurrentTenant();
        SubAgentProfileData profile = profiles.get(id);
        if (profile == null) throw new IllegalArgumentException("unknown sub-agent profile: " + id);
        if (!profile.enabled()) throw new IllegalStateException("sub-agent profile is disabled: " + id);
        return profile;
    }

    public synchronized List<SubAgentProfile> delegableProfiles() {
        reloadForCurrentTenant();
        return profiles.values().stream()
                .filter(profile -> profile.enabled() && profile.mode() == AgentMode.EXECUTION)
                .map(SubAgentProfile::from)
                .toList();
    }

    public synchronized int activeRunCount(String id) {
        reloadForCurrentTenant();
        return activeReservations.getOrDefault(id, Set.of()).size();
    }

    public synchronized void reserve(String id, String runId) {
        reloadForCurrentTenant();
        SubAgentProfileData profile = resolve(id);
        if (runId == null || runId.isBlank()) throw new IllegalArgumentException("run id must not be blank");
        Set<String> reservations = activeReservations.computeIfAbsent(id, ignored -> new HashSet<String>());
        if (!reservations.contains(runId) && reservations.size() >= profile.maxConcurrentRuns()) {
            throw new IllegalStateException("sub-agent profile concurrency limit reached: " + id);
        }
        reservations.add(runId);
    }

    public synchronized void release(String id, String runId) {
        reloadForCurrentTenant();
        Set<String> reservations = activeReservations.get(id);
        if (reservations == null) return;
        reservations.remove(runId);
        if (reservations.isEmpty()) activeReservations.remove(id);
    }

    public synchronized SubAgentProfile create(String name, AgentMode mode, String modelId, String systemPrompt,
                                                Integer maxTurns, List<String> allowedToolNames, List<String> skillIds,
                                                Boolean enabled) {
        return create(name, mode, modelId, systemPrompt, maxTurns, allowedToolNames, skillIds, enabled,
                64, 300, 4, 50, 1.0, 4, List.of(), Map.of());
    }

    public synchronized SubAgentProfile create(String name, AgentMode mode, String modelId, String systemPrompt,
                                                Integer maxTurns, List<String> allowedToolNames, List<String> skillIds,
                                                Boolean enabled, Integer maxToolCalls, Integer timeoutSeconds,
                                                Integer maxDepth) {
        return create(name, mode, modelId, systemPrompt, maxTurns, allowedToolNames, skillIds, enabled,
                maxToolCalls, timeoutSeconds, maxDepth, 50, 1.0, 4, List.of(), Map.of());
    }

    public synchronized SubAgentProfile create(String name, AgentMode mode, String modelId, String systemPrompt,
                                                Integer maxTurns, List<String> allowedToolNames, List<String> skillIds,
                                                Boolean enabled, Integer maxToolCalls, Integer timeoutSeconds,
                                                Integer maxDepth, Integer priority, Double costWeight,
                                                Integer maxConcurrentRuns, List<String> capabilityTags) {
        return create(name, mode, modelId, systemPrompt, maxTurns, allowedToolNames, skillIds, enabled,
                maxToolCalls, timeoutSeconds, maxDepth, priority, costWeight, maxConcurrentRuns, capabilityTags, Map.of());
    }

    public synchronized SubAgentProfile create(String name, AgentMode mode, String modelId, String systemPrompt,
                                                Integer maxTurns, List<String> allowedToolNames, List<String> skillIds,
                                                Boolean enabled, Integer maxToolCalls, Integer timeoutSeconds,
                                                Integer maxDepth, Integer priority, Double costWeight,
                                                Integer maxConcurrentRuns, List<String> capabilityTags,
                                                Map<String, String> permissions) {
        reloadForCurrentTenant();
        SubAgentProfileData profile = new SubAgentProfileData(UUID.randomUUID().toString(), required(name, "name"),
                mode == null ? AgentMode.CHAT : mode, blankToNull(modelId), systemPrompt == null ? "" : systemPrompt.trim(),
                validMaxTurns(maxTurns == null ? defaultMaxTurns : maxTurns), normalizeList(allowedToolNames, "tool"),
                normalizeList(skillIds, "skill"), enabled == null || enabled,
                validMaxToolCalls(maxToolCalls == null ? 64 : maxToolCalls),
                validTimeoutSeconds(timeoutSeconds == null ? 300 : timeoutSeconds),
                validMaxDepth(maxDepth == null ? 4 : maxDepth), validPriority(priority == null ? 50 : priority),
                validCostWeight(costWeight == null ? 1.0 : costWeight),
                validMaxConcurrentRuns(maxConcurrentRuns == null ? 4 : maxConcurrentRuns),
                normalizeList(capabilityTags, "capability"), normalizePermissions(permissions));
        save(profile);
        return SubAgentProfile.from(profile);
    }

    public synchronized SubAgentProfile update(String id, String name, AgentMode mode, String modelId,
                                                String systemPrompt, Integer maxTurns, List<String> allowedToolNames,
                                                List<String> skillIds, Boolean enabled) {
        return update(id, name, mode, modelId, systemPrompt, maxTurns, allowedToolNames, skillIds, enabled,
                null, null, null);
    }

    public synchronized SubAgentProfile update(String id, String name, AgentMode mode, String modelId,
                                                String systemPrompt, Integer maxTurns, List<String> allowedToolNames,
                                                List<String> skillIds, Boolean enabled, Integer maxToolCalls,
                                                Integer timeoutSeconds, Integer maxDepth) {
        return update(id, name, mode, modelId, systemPrompt, maxTurns, allowedToolNames, skillIds, enabled,
                maxToolCalls, timeoutSeconds, maxDepth, null, null, null, null);
    }

    public synchronized SubAgentProfile update(String id, String name, AgentMode mode, String modelId,
                                                String systemPrompt, Integer maxTurns, List<String> allowedToolNames,
                                                List<String> skillIds, Boolean enabled, Integer maxToolCalls,
                                                Integer timeoutSeconds, Integer maxDepth, Integer priority,
                                                Double costWeight, Integer maxConcurrentRuns,
                                                List<String> capabilityTags) {
        return update(id, name, mode, modelId, systemPrompt, maxTurns, allowedToolNames, skillIds, enabled,
                maxToolCalls, timeoutSeconds, maxDepth, priority, costWeight, maxConcurrentRuns, capabilityTags, null);
    }

    public synchronized SubAgentProfile update(String id, String name, AgentMode mode, String modelId,
                                                String systemPrompt, Integer maxTurns, List<String> allowedToolNames,
                                                List<String> skillIds, Boolean enabled, Integer maxToolCalls,
                                                Integer timeoutSeconds, Integer maxDepth, Integer priority,
                                                Double costWeight, Integer maxConcurrentRuns,
                                                List<String> capabilityTags, Map<String, String> permissions) {
        reloadForCurrentTenant();
        SubAgentProfileData current = resolveExisting(id);
        SubAgentProfileData updated = new SubAgentProfileData(id, name == null ? current.name() : required(name, "name"),
                mode == null ? current.mode() : mode, modelId == null ? current.modelId() : blankToNull(modelId),
                systemPrompt == null ? current.systemPrompt() : systemPrompt.trim(),
                maxTurns == null ? current.maxTurns() : validMaxTurns(maxTurns),
                allowedToolNames == null ? current.allowedToolNames() : normalizeList(allowedToolNames, "tool"),
                skillIds == null ? current.skillIds() : normalizeList(skillIds, "skill"),
                enabled == null ? current.enabled() : enabled,
                maxToolCalls == null ? current.maxToolCalls() : validMaxToolCalls(maxToolCalls),
                timeoutSeconds == null ? current.timeoutSeconds() : validTimeoutSeconds(timeoutSeconds),
                maxDepth == null ? current.maxDepth() : validMaxDepth(maxDepth),
                priority == null ? current.priority() : validPriority(priority),
                costWeight == null ? current.costWeight() : validCostWeight(costWeight),
                maxConcurrentRuns == null ? current.maxConcurrentRuns() : validMaxConcurrentRuns(maxConcurrentRuns),
                capabilityTags == null ? current.capabilityTags() : normalizeList(capabilityTags, "capability"),
                permissions == null ? current.permissions() : normalizePermissions(permissions));
        save(updated);
        return SubAgentProfile.from(updated);
    }

    public synchronized boolean delete(String id) {
        reloadForCurrentTenant();
        if (!profiles.containsKey(id)) return false;
        try { store.delete(id); profiles.remove(id); return true; }
        catch (Exception exception) { throw new IllegalStateException("failed to delete sub-agent profile", exception); }
    }

    private SubAgentProfileData resolveExisting(String id) {
        SubAgentProfileData profile = profiles.get(id);
        if (profile == null) throw new IllegalArgumentException("unknown sub-agent profile: " + id);
        return profile;
    }

    private void save(SubAgentProfileData profile) {
        try { store.save(profile); profiles.put(profile.id(), profile); }
        catch (Exception exception) { throw new IllegalStateException("failed to save sub-agent profile", exception); }
    }

    private static Map<String, SubAgentProfileData> index(List<SubAgentProfileData> values) {
        Map<String, SubAgentProfileData> result = new LinkedHashMap<String, SubAgentProfileData>();
        for (SubAgentProfileData profile : values) result.put(profile.id(), profile);
        return result;
    }

    private void reloadForCurrentTenant() {
        String tenant = io.github.git13166956007.aster.security.TenantContext.get();
        if (tenant.equals(loadedTenant)) return;
        try {
            profiles.clear();
            profiles.putAll(index(store.list()));
            loadedTenant = tenant;
        } catch (Exception exception) {
            throw new IllegalStateException("failed to reload sub-agent profiles for tenant: " + tenant, exception);
        }
    }

    private static List<String> normalizeList(List<String> values, String type) {
        if (values == null) return List.of();
        List<String> result = new ArrayList<String>();
        for (String value : values) {
            String normalized = blankToNull(value);
            if (normalized == null || !normalized.matches("[A-Za-z0-9_-]{1,128}")) {
                throw new IllegalArgumentException("invalid " + type + " name");
            }
            if (!result.contains(normalized)) result.add(normalized);
        }
        return List.copyOf(result);
    }

    private static Map<String, String> normalizePermissions(Map<String, String> values) {
        if (values == null) return Map.of();
        Map<String, String> result = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            String key = blankToNull(entry.getKey());
            if (key == null) throw new IllegalArgumentException("permission name must not be blank");
            result.put(key, entry.getValue() == null ? "" : entry.getValue().trim());
        }
        return Map.copyOf(result);
    }

    private static int validMaxTurns(int value) {
        if (value < 1 || value > 64) throw new IllegalArgumentException("maxTurns must be between 1 and 64");
        return value;
    }

    private static int validMaxToolCalls(int value) {
        if (value < 0 || value > 10000) throw new IllegalArgumentException("maxToolCalls must be between 0 and 10000");
        return value;
    }

    private static int validTimeoutSeconds(int value) {
        if (value < 0 || value > 86400) throw new IllegalArgumentException("timeoutSeconds must be between 0 and 86400");
        return value;
    }

    private static int validMaxDepth(int value) {
        if (value < 0 || value > 32) throw new IllegalArgumentException("maxDepth must be between 0 and 32");
        return value;
    }

    private static int validPriority(int value) {
        if (value < 0 || value > 100) throw new IllegalArgumentException("priority must be between 0 and 100");
        return value;
    }

    private static double validCostWeight(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value < 0 || value > 100) {
            throw new IllegalArgumentException("costWeight must be between 0 and 100");
        }
        return value;
    }

    private static int validMaxConcurrentRuns(int value) {
        if (value < 1 || value > 64) throw new IllegalArgumentException("maxConcurrentRuns must be between 1 and 64");
        return value;
    }

    private static String required(String value, String field) {
        String normalized = blankToNull(value);
        if (normalized == null) throw new IllegalArgumentException(field + " must not be blank");
        return normalized;
    }

    private static String blankToNull(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }
}
