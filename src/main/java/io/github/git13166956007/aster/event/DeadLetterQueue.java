package io.github.git13166956007.aster.event;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Holds events that failed processing and can be replayed or inspected.
 * Each dead-lettered event carries metadata about the failure.
 */
public final class DeadLetterQueue {
    private final ConcurrentLinkedDeque<DeadLetter> entries = new ConcurrentLinkedDeque<>();
    private final int maxEntries;

    public DeadLetterQueue(int maxEntries) {
        this.maxEntries = Math.max(16, Math.min(10000, maxEntries));
    }

    public DeadLetterQueue() {
        this(1000);
    }

    /** Records an event that was rejected or failed during processing. */
    public void record(String eventName, Object payload, String reason, Throwable error) {
        if (entries.size() >= maxEntries) entries.pollFirst();
        entries.addLast(new DeadLetter(eventName, payload, reason,
                error == null ? null : error.getMessage(), Instant.now()));
    }

    /** Drains all dead-lettered entries. */
    public List<DeadLetter> drain() {
        List<DeadLetter> result = new ArrayList<>();
        DeadLetter entry;
        while ((entry = entries.pollFirst()) != null) result.add(entry);
        return result;
    }

    /** Returns the current count of dead-lettered events. */
    public int size() { return entries.size(); }

    /** View-only snapshot of recent dead-letter entries. */
    public List<DeadLetter> snapshot(int max) {
        List<DeadLetter> result = new ArrayList<>();
        int i = 0;
        for (DeadLetter entry : entries) {
            if (i++ >= max) break;
            result.add(entry);
        }
        return result;
    }

    public record DeadLetter(String eventName, Object payload, String reason,
                              String errorMessage, Instant timestamp) {
        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("eventName", eventName);
            map.put("payload", String.valueOf(payload));
            map.put("reason", reason);
            map.put("error", errorMessage);
            map.put("timestamp", timestamp.toString());
            return map;
        }
    }
}
