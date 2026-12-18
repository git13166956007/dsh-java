package io.github.git13166956007.aster.team;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages team definitions, task boards, and mailboxes.
 * Each team gets one shared task board and one shared mailbox bus.
 */
public final class TeamManager {
    private final Map<String, TeamDefinition> teams = new ConcurrentHashMap<>();
    private final Map<String, TeamTaskBoard> boards = new ConcurrentHashMap<>();
    private final Map<String, TeamMailbox> mailboxes = new ConcurrentHashMap<>();

    // ── Team lifecycle ──────────────────────────────────────────────

    public TeamDefinition createTeam(String name, String description, String goal,
                                      List<String> memberProfileIds,
                                      java.util.Set<String> allowedToolNames,
                                      java.util.Set<String> skillIds,
                                      int maxConcurrentTasks) {
        String id = UUID.randomUUID().toString();
        TeamDefinition team = new TeamDefinition(id, name, description, goal,
                memberProfileIds, allowedToolNames, skillIds,
                maxConcurrentTasks, Instant.now(), Instant.now());
        teams.put(id, team);
        boards.put(id, new TeamTaskBoard(id, mailbox(id)));
        mailboxes.put(id, new TeamMailbox());
        return team;
    }

    public Optional<TeamDefinition> find(String teamId) {
        return Optional.ofNullable(teams.get(teamId));
    }

    public List<TeamDefinition> listAll() {
        return List.copyOf(teams.values());
    }

    // ── Task board ──────────────────────────────────────────────────

    public TeamTaskBoard board(String teamId) {
        TeamTaskBoard board = boards.get(teamId);
        if (board == null) throw new IllegalArgumentException("unknown team: " + teamId);
        return board;
    }

    // ── Mailbox ─────────────────────────────────────────────────────

    public TeamMailbox mailbox(String teamId) {
        return mailboxes.computeIfAbsent(teamId, id -> new TeamMailbox());
    }

    /** Sends a message between team members. */
    public void sendMessage(String teamId, String from, String to, String subject, String content) {
        TeamMailbox mailbox = mailbox(teamId);
        TeamMailbox.Message msg = TeamMailbox.Message.direct(from, to, subject, content);
        if (to.startsWith("team:")) {
            mailbox.broadcast(teamId, msg);
        } else {
            mailbox.send(msg);
        }
    }

    /** Drains messages for a member. */
    public List<TeamMailbox.Message> drainMessages(String teamId, String profileId, int max) {
        return mailbox(teamId).drain(TeamMailbox.memberMailbox(profileId), max);
    }

    // ── Status ──────────────────────────────────────────────────────

    public Map<String, Object> status(String teamId) {
        TeamDefinition team = teams.get(teamId);
        if (team == null) return Map.of("error", "unknown team: " + teamId);

        TeamTaskBoard board = boards.get(teamId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("teamId", team.id());
        result.put("name", team.name());
        result.put("goal", team.goal());
        result.put("memberCount", team.memberProfileIds().size());
        result.put("pendingTasks", board != null ? board.pendingCount() : 0);
        result.put("totalTasks", board != null ? board.allTasks().size() : 0);
        return result;
    }
}
