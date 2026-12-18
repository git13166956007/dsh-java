package io.github.git13166956007.aster.team;

import java.time.Instant;
import java.util.List;
import java.util.Set;

public record TeamDefinition(
        String id,
        String name,
        String description,
        String goal,
        List<String> memberProfileIds,
        Set<String> allowedToolNames,
        Set<String> skillIds,
        int maxConcurrentTasks,
        Instant createdAt,
        Instant updatedAt) {

    public TeamDefinition {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("team id must not be blank");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("team name must not be blank");
        memberProfileIds = memberProfileIds == null ? List.of() : List.copyOf(memberProfileIds);
        allowedToolNames = allowedToolNames == null ? Set.of() : Set.copyOf(allowedToolNames);
        skillIds = skillIds == null ? Set.of() : Set.copyOf(skillIds);
        if (maxConcurrentTasks < 1) maxConcurrentTasks = 4;
        createdAt = createdAt == null ? Instant.now() : createdAt;
        updatedAt = updatedAt == null ? Instant.now() : updatedAt;
    }
}
