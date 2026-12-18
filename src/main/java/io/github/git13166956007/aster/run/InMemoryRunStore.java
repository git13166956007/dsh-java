package io.github.git13166956007.aster.run;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import io.github.git13166956007.aster.security.TenantContext;

public final class InMemoryRunStore implements RunStore {
    private final Map<String, RunData> runs = new LinkedHashMap<String, RunData>();
    private final Map<String, List<RunEventData>> events = new LinkedHashMap<String, List<RunEventData>>();
    private final AtomicLong eventIds = new AtomicLong();
    private final Map<String, Map<Long, java.util.TreeMap<Integer, String>>> textBlocks = new LinkedHashMap<>();

    @Override
    public synchronized List<RunData> listRuns() {
        String tenant = TenantContext.get();
        return runs.values().stream().filter(run -> tenant.equals(run.tenantId()))
                .sorted(Comparator.comparing(RunData::startedAt).reversed()).toList();
    }

    @Override
    public synchronized List<RunEventData> listEvents(String runId) {
        RunData run = runs.get(runId);
        if (run == null || !TenantContext.get().equals(run.tenantId())) return List.of();
        List<RunEventData> result = new ArrayList<>();
        for (RunEventData event : events.getOrDefault(runId, List.of())) {
            var blocks = textBlocks.getOrDefault(runId, Map.of()).get(event.id());
            result.add(blocks == null ? event : new RunEventData(event.id(), event.tenantId(), event.runId(),
                    event.eventKey(), event.type(), String.join("", textBlocks(runId, event.id())), event.createdAt(), event.endAt()));
        }
        return result;
    }

    @Override
    public synchronized void saveRun(RunData run) {
        runs.put(run.id(), run);
    }

    @Override
    public synchronized void createRun(RunData run) {
        if (runs.containsKey(run.id())) throw new IllegalArgumentException("run already exists: " + run.id());
        runs.put(run.id(), run);
    }

    @Override
    public synchronized boolean compareAndSetStatus(RunData expected, RunData next) {
        RunData current = runs.get(expected.id());
        if (current == null || !TenantContext.get().equals(current.tenantId())
                || current.status() != expected.status()) return false;
        runs.put(next.id(), next);
        return true;
    }

    @Override
    public synchronized RunEventData compareAndSetStatusAndEvent(RunData expected, RunData next, RunEventData event) {
        RunEventSaveResult result = compareAndSetStatusAndEventResult(expected, next, event);
        return result == null ? null : result.event();
    }

    @Override
    public synchronized RunEventSaveResult compareAndSetStatusAndEventResult(RunData expected, RunData next,
                                                                                RunEventData event) {
        RunData current = runs.get(expected.id());
        if (current == null || !TenantContext.get().equals(current.tenantId())
                || current.status() != expected.status()) return null;
        RunEventSaveResult saved = saveEventResult(event);
        runs.put(next.id(), next);
        return saved;
    }

    @Override
    public synchronized RunEventData saveEvent(RunEventData event) {
        return saveEventResult(event).event();
    }

    @Override
    public synchronized RunEventSaveResult saveEventResult(RunEventData event) {
        RunData run = runs.get(event.runId());
        if (run == null || !TenantContext.get().equals(run.tenantId()))
            throw new IllegalArgumentException("unknown run: " + event.runId());
        List<RunEventData> stream = events.computeIfAbsent(event.runId(), ignored -> new ArrayList<RunEventData>());
        if (event.eventKey() != null && !event.eventKey().isBlank()) {
            for (RunEventData existing : stream) {
                if (!event.eventKey().equals(existing.eventKey())) continue;
                if (!same(existing, event)) {
                    throw new IllegalArgumentException("run event key was already used with different content: "
                            + event.eventKey());
                }
                return new RunEventSaveResult(existing, false);
            }
        }
        stream.add(event);
        return new RunEventSaveResult(event, true);
    }

    @Override
    public synchronized RunEventData createTextItem(String runId, String type) {
        RunEventData item = new RunEventData(nextEventId(), runId, type, "", java.time.Instant.now());
        saveEvent(item);
        return item;
    }

    @Override
    public synchronized void saveTextBlock(String runId, long itemId, int blockIndex, String content) {
        if (blockIndex < 0 || content == null || content.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 16384)
            throw new IllegalArgumentException("invalid run text block");
        RunData run = runs.get(runId);
        if (run == null || !TenantContext.get().equals(run.tenantId()))
            throw new IllegalArgumentException("unknown run: " + runId);
        List<RunEventData> items = events.getOrDefault(runId, List.of());
        for (int i = 0; i < items.size(); i++) {
            RunEventData item = items.get(i);
            if (item.id() == itemId) {
                textBlocks.computeIfAbsent(runId, ignored -> new LinkedHashMap<>())
                        .computeIfAbsent(itemId, ignored -> new java.util.TreeMap<>()).put(blockIndex, content);
                items.set(i, new RunEventData(item.id(), item.tenantId(), item.runId(), item.eventKey(),
                        item.type(), item.payload(), item.createdAt(), java.time.Instant.now()));
                return;
            }
        }
        throw new IllegalArgumentException("unknown run text item");
    }

    @Override
    public synchronized List<String> textBlocks(String runId, long itemId) {
        RunData run = runs.get(runId);
        if (run == null || !TenantContext.get().equals(run.tenantId())) return List.of();
        var blocks = textBlocks.getOrDefault(runId, Map.of()).get(itemId);
        if (blocks == null) return List.of();
        List<String> result = new ArrayList<>();
        for (var block : blocks.entrySet()) {
            if (block.getKey() != result.size()) throw new IllegalStateException("run text block sequence has a gap");
            result.add(block.getValue());
        }
        return result;
    }

    @Override
    public synchronized void clearEvents(String runId) {
        events.remove(runId);
        textBlocks.remove(runId);
    }

    public long nextEventId() {
        return eventIds.incrementAndGet();
    }

    private static boolean same(RunEventData left, RunEventData right) {
        return java.util.Objects.equals(left.runId(), right.runId())
                && java.util.Objects.equals(left.eventKey(), right.eventKey())
                && java.util.Objects.equals(left.type(), right.type())
                && java.util.Objects.equals(left.payload(), right.payload());
    }
}
