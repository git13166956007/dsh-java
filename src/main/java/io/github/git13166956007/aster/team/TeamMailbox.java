package io.github.git13166956007.aster.team;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * In-memory message bus for team members.
 * Each member and the team itself have a named mailbox.
 * Messages are delivered once and then discarded.
 */
public final class TeamMailbox {
    private final ConcurrentHashMap<String, ConcurrentLinkedDeque<Message>> queues = new ConcurrentHashMap<>();

    public record Message(String id, String from, String to, String subject, String content, Instant sentAt) {
        public Message {
            if (id == null || id.isBlank()) id = UUID.randomUUID().toString();
            sentAt = sentAt == null ? Instant.now() : sentAt;
        }

        public static Message broadcast(String from, String teamId, String subject, String content) {
            return new Message(UUID.randomUUID().toString(), from, "team:" + teamId, subject, content, Instant.now());
        }

        public static Message direct(String from, String to, String subject, String content) {
            return new Message(UUID.randomUUID().toString(), from, to, subject, content, Instant.now());
        }
    }

    /** Delivers a message to a recipient mailbox. */
    public void send(Message message) {
        queue(message.to()).add(message);
    }

    /** Broadcasts to all team members. */
    public void broadcast(String teamId, Message message) {
        for (String key : queues.keySet()) {
            if (key.startsWith("member:") || key.equals("team:" + teamId)) {
                queues.get(key).add(message);
            }
        }
    }

    /** Drains up to max messages from a mailbox. */
    public List<Message> drain(String mailboxName, int max) {
        ConcurrentLinkedDeque<Message> queue = queue(mailboxName);
        List<Message> result = new ArrayList<>();
        for (int i = 0; i < max; i++) {
            Message msg = queue.poll();
            if (msg == null) break;
            result.add(msg);
        }
        return result;
    }

    /** Polls a single message without blocking. */
    public Message poll(String mailboxName) {
        return queue(mailboxName).poll();
    }

    /** Removes all messages for a mailbox. */
    public void clear(String mailboxName) {
        queues.remove(mailboxName);
        queues.put(mailboxName, new ConcurrentLinkedDeque<>());
    }

    private ConcurrentLinkedDeque<Message> queue(String name) {
        return queues.computeIfAbsent(name, k -> new ConcurrentLinkedDeque<>());
    }

    public static String teamMailbox(String teamId) {
        return "team:" + teamId;
    }

    public static String memberMailbox(String profileId) {
        return "member:" + profileId;
    }
}
