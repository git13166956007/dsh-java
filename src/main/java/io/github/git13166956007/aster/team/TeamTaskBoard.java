package io.github.git13166956007.aster.team;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages a team's shared task board: create, claim, complete, and query tasks.
 * Supports dependency ordering — a task waiting on another won't be returned as claimable
 * until its dependency completes.
 */
public final class TeamTaskBoard {
    private final String teamId;
    private final TeamMailbox mailbox;
    private final ConcurrentHashMap<String, TeamTask> tasks = new ConcurrentHashMap<>();

    public TeamTaskBoard(String teamId, TeamMailbox mailbox) {
        this.teamId = teamId;
        this.mailbox = mailbox;
    }

    public String teamId() { return teamId; }

    /** Adds a task to the board and notifies team members. */
    public TeamTask createTask(String title, String description, int priority, String dependsOnTaskId) {
        if (dependsOnTaskId != null && !tasks.containsKey(dependsOnTaskId)) {
            throw new IllegalArgumentException("dependency task not found: " + dependsOnTaskId);
        }
        TeamTask task = new TeamTask(null, teamId, title, description, null,
                TeamTask.TaskStatus.PENDING, priority, dependsOnTaskId, null, null, null);
        tasks.put(task.id(), task);

        mailbox.broadcast(teamId, TeamMailbox.Message.broadcast(
                "system", teamId, "New task: " + title,
                "Task " + task.id() + " created with priority " + priority));
        return task;
    }

    /** Returns the next claimable task (highest priority, dependencies satisfied). */
    public Optional<TeamTask> nextClaimable() {
        return tasks.values().stream()
                .filter(t -> t.status() == TeamTask.TaskStatus.PENDING)
                .filter(this::dependenciesSatisfied)
                .max(Comparator.comparingInt(TeamTask::priority)
                        .thenComparing(TeamTask::createdAt));
    }

    /** Claims the next available task for a member. */
    public Optional<TeamTask> claimNext(String memberId) {
        Optional<TeamTask> next = nextClaimable();
        next.ifPresent(task -> {
            TeamTask claimed = task.claimedBy(memberId);
            tasks.put(task.id(), claimed);
            mailbox.broadcast(teamId, TeamMailbox.Message.broadcast(
                    "system", teamId, "Task claimed",
                    "Task " + task.id() + " claimed by " + memberId));
        });
        return next.map(t -> tasks.get(t.id()));
    }

    /** Marks a task as running. */
    public TeamTask startTask(String taskId) {
        return updateStatus(taskId, TeamTask.TaskStatus.RUNNING);
    }

    /** Completes a task with a result, unblocking dependent tasks. */
    public TeamTask completeTask(String taskId, String result) {
        TeamTask existing = require(taskId);
        TeamTask completed = existing.withResult(result == null ? "" : result);
        tasks.put(taskId, completed);

        mailbox.broadcast(teamId, TeamMailbox.Message.broadcast(
                "system", teamId, "Task completed: " + existing.title(),
                "Task " + taskId + " completed by " + existing.assignedTo()));
        return completed;
    }

    /** Marks a task as failed. */
    public TeamTask failTask(String taskId, String reason) {
        TeamTask existing = require(taskId);
        TeamTask failed = new TeamTask(existing.id(), existing.teamId(), existing.title(), existing.description(),
                existing.assignedTo(), TeamTask.TaskStatus.FAILED, existing.priority(),
                existing.dependsOnTaskId(), reason, existing.createdAt(), java.time.Instant.now());
        tasks.put(taskId, failed);

        mailbox.broadcast(teamId, TeamMailbox.Message.broadcast(
                "system", teamId, "Task failed: " + existing.title(),
                "Task " + taskId + " failed: " + reason));
        return failed;
    }

    /** Returns all tasks ordered by priority descending. */
    public List<TeamTask> allTasks() {
        return tasks.values().stream()
                .sorted(Comparator.comparingInt(TeamTask::priority).reversed()
                        .thenComparing(TeamTask::createdAt))
                .toList();
    }

    /** Returns tasks assigned to a specific member. */
    public List<TeamTask> tasksFor(String memberId) {
        return tasks.values().stream()
                .filter(t -> memberId.equals(t.assignedTo()))
                .sorted(Comparator.comparing(TeamTask::createdAt))
                .toList();
    }

    public Optional<TeamTask> find(String taskId) {
        return Optional.ofNullable(tasks.get(taskId));
    }

    public int pendingCount() {
        return (int) tasks.values().stream()
                .filter(t -> t.status() == TeamTask.TaskStatus.PENDING).count();
    }

    private TeamTask require(String taskId) {
        TeamTask task = tasks.get(taskId);
        if (task == null) throw new IllegalArgumentException("unknown task: " + taskId);
        return task;
    }

    private boolean dependenciesSatisfied(TeamTask task) {
        if (task.dependsOnTaskId() == null) return true;
        TeamTask dependency = tasks.get(task.dependsOnTaskId());
        return dependency != null && dependency.status() == TeamTask.TaskStatus.COMPLETED;
    }

    private TeamTask updateStatus(String taskId, TeamTask.TaskStatus status) {
        TeamTask existing = require(taskId);
        TeamTask updated = existing.withStatus(status);
        tasks.put(taskId, updated);
        return updated;
    }
}
