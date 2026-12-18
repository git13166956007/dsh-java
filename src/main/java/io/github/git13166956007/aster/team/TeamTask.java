package io.github.git13166956007.aster.team;

import java.time.Instant;
import java.util.UUID;

/** A task on a team's shared board. Members claim and complete tasks. */
public record TeamTask(
        String id,
        String teamId,
        String title,
        String description,
        String assignedTo,
        TaskStatus status,
        int priority,
        String dependsOnTaskId,
        String resultText,
        Instant createdAt,
        Instant updatedAt) {

    public enum TaskStatus { PENDING, CLAIMED, RUNNING, COMPLETED, FAILED, CANCELLED }

    public TeamTask {
        if (id == null || id.isBlank()) id = UUID.randomUUID().toString();
        if (teamId == null || teamId.isBlank()) throw new IllegalArgumentException("teamId must not be blank");
        if (title == null || title.isBlank()) title = "Untitled task";
        status = status == null ? TaskStatus.PENDING : status;
        priority = Math.max(0, Math.min(100, priority));
        createdAt = createdAt == null ? Instant.now() : createdAt;
        updatedAt = updatedAt == null ? Instant.now() : updatedAt;
    }

    public TeamTask withStatus(TaskStatus nextStatus) {
        return new TeamTask(id, teamId, title, description, assignedTo, nextStatus,
                priority, dependsOnTaskId, resultText, createdAt, Instant.now());
    }

    public TeamTask claimedBy(String memberId) {
        return new TeamTask(id, teamId, title, description, memberId, TaskStatus.CLAIMED,
                priority, dependsOnTaskId, resultText, createdAt, Instant.now());
    }

    public TeamTask withResult(String result) {
        return new TeamTask(id, teamId, title, description, assignedTo, TaskStatus.COMPLETED,
                priority, dependsOnTaskId, result, createdAt, Instant.now());
    }
}
