package io.github.git13166956007.aster.run;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.HashSet;
import java.util.Set;
import java.util.ArrayList;
import java.util.Map;
import java.util.HashMap;
import java.util.function.Consumer;
import java.util.concurrent.CompletableFuture;
import io.github.git13166956007.aster.security.TenantContext;

public final class RunManager {
    private final RunStore store;
    private final Map<String, List<Consumer<RunEvent>>> listeners = new HashMap<String, List<Consumer<RunEvent>>>();
    private final Map<String, CompletableFuture<Void>> notificationTails = new HashMap<String, CompletableFuture<Void>>();
    private final ThreadLocal<String> notifyingRun = new ThreadLocal<String>();
    private static final int LIVE_FRAME_LIMIT = 1024;
    private static final int LIVE_FRAME_BYTES = 1024 * 1024;
    private static final int TEXT_BLOCK_BYTES = 16 * 1024;
    private final Map<String, LiveState> liveStates = new HashMap<>();

    private static final class ActiveText {
        final RunEventData item;
        final SegmentedRunText blocks = new SegmentedRunText(TEXT_BLOCK_BYTES);
        final StringBuilder content = new StringBuilder();
        Instant updatedAt;
        ActiveText(RunEventData item) { this.item = item; }
    }

    private static final class LiveState {
        final String tenant = TenantContext.get();
        long version;
        int frameBytes;
        boolean terminal;
        boolean waiting;
        final java.util.ArrayDeque<RunEvent> frames = new java.util.ArrayDeque<>();
        ActiveText activeText;
    }

    public record LiveSubscription(List<RunEvent> events, long version, RunStatus status,
                                   AutoCloseable subscription) { }


    public RunManager(RunStore store) {
        this.store = store;
    }

    public synchronized void interruptOrphanedChats() throws Exception {
        store.interruptOrphanedChats();
    }

    public String start(RunSpec spec) throws Exception {
        return start(spec, null);
    }

    public String start(RunSpec spec, String requestedId) throws Exception {
        String id;
        synchronized (this) {
            id = requestedId == null ? UUID.randomUUID().toString() : UUID.fromString(requestedId).toString();
            RunData run = new RunData(id, TenantContext.get(), spec.parentRunId(), spec.kind(), RunStatus.RUNNING, spec.conversationId(),
                    spec.planId(), spec.stepId(), spec.agentId(), spec.modelId(), Instant.now(), null, null, null);
            store.createRun(run);
        }
        event(id, "lifecycle:started", "run_started", spec.kind().value());
        return id;
    }

    public void complete(String id, String output) throws Exception {
        transition(id, RunStatus.COMPLETED, null, output, "run_completed", output);
    }

    public void fail(String id, String error) throws Exception {
        transition(id, RunStatus.FAILED, error, null, "run_failed", error);
    }

    public void cancel(String id) throws Exception {
        transition(id, RunStatus.CANCELLED, null, null, "run_cancelled", null);
    }

    public void waitForApproval(String id, String payload) throws Exception {
        transition(id, RunStatus.WAITING_APPROVAL, null, null, "tool_approval_required", payload);
    }

    public void resume(String id) throws Exception {
        transition(id, RunStatus.RUNNING, null, null, "run_resumed", null);
    }

    public void event(String runId, String type, String payload) throws Exception {
        event(runId, null, type, payload);
    }

    /** Persists a run event; a non-blank event key makes retries idempotent within the run. */
    public void event(String runId, String eventKey, String type, String payload) throws Exception {
        RunEvent event;
        synchronized (this) {
            long id = store instanceof InMemoryRunStore memory ? memory.nextEventId() : 0;
            RunEventSaveResult result = store.saveEventResult(
                    new RunEventData(id, runId, eventKey, type, payload, Instant.now()));
            if (!result.inserted()) return;
            event = liveFrame(result.event());
        }
        notifyEvent(event);
    }

    /** Publishes a live delta immediately while keeping its durable representation as content blocks. */
    public void textDelta(String runId, String type, String delta) throws Exception {
        if (delta == null || delta.isEmpty()) return;
        if (!"model_delta".equals(type) && !"reasoning_delta".equals(type))
            throw new IllegalArgumentException("unsupported streamed text type");
        RunEvent frame;
        synchronized (this) {
            LiveState state = liveStates.get(runId);
            if (state == null) {
                Run current = find(runId);
                if (current == null) throw new IllegalArgumentException("unknown run: " + runId);
                if (current.status() != RunStatus.RUNNING) throw new IllegalStateException("run is not running");
                state = new LiveState();
                liveStates.put(runId, state);
            }
            if (!state.tenant.equals(TenantContext.get())) throw new IllegalArgumentException("unknown run: " + runId);
            if (state.terminal) throw new IllegalStateException("run has already ended");
            if (state.activeText != null && !state.activeText.item.type().equals(type)) finishTextLocked(runId, state);
            if (state.activeText == null) state.activeText = new ActiveText(store.createTextItem(runId, type));
            state.activeText.blocks.append(delta);
            state.activeText.content.append(delta);
            state.activeText.updatedAt = Instant.now();
            frame = liveFrame(new RunEventData(0, runId, type, delta, Instant.now()));
        }
        notifyEvent(frame);
    }

    /** Saves changed text blocks; it can be called by the periodic flush task. */
    public synchronized void flushText(String runId) throws Exception {
        LiveState state = liveStates.get(runId);
        if (state != null && state.activeText != null) {
            ActiveText active = state.activeText;
            active.blocks.flush((index, content) -> store.saveTextBlock(runId, active.item.id(), index, content));
        }
    }

    /** Closes the current semantic item before another step or a terminal state. */
    public synchronized void finishText(String runId) throws Exception {
        LiveState state = liveStates.get(runId);
        if (state != null) finishTextLocked(runId, state);
    }

    private void finishTextLocked(String runId, LiveState state) throws Exception {
        if (state.activeText == null) return;
        flushText(runId);
        state.activeText = null;
    }

    private RunEvent liveFrame(RunEventData item) {
        LiveState state = liveStates.computeIfAbsent(item.runId(), ignored -> new LiveState());
        RunEvent frame = new RunEvent(++state.version, item.runId(), item.type(), item.payload(), item.createdAt());
        state.frames.addLast(frame);
        state.frameBytes += frame.payload() == null ? 0 : frame.payload().length() * 2;
        while (state.frames.size() > LIVE_FRAME_LIMIT || state.frameBytes > LIVE_FRAME_BYTES) {
            RunEvent removed = state.frames.removeFirst();
            state.frameBytes -= removed.payload() == null ? 0 : removed.payload().length() * 2;
        }
        return frame;
    }

    /** Captures state and subscribes under the same lock; no updates can fall between them. */
    public synchronized LiveSubscription subscribeSnapshot(String runId, Consumer<RunEvent> listener) throws Exception {
        Run run = find(runId);
        if (run == null) throw new IllegalArgumentException("unknown run: " + runId);
        AutoCloseable subscription = subscribe(runId, listener);
        try {
            List<RunEvent> snapshot = events(runId);
            LiveState state = liveStates.get(runId);
            return new LiveSubscription(snapshot, state == null ? 0 : state.version, run.status(), subscription);
        } catch (Exception failure) {
            subscription.close();
            throw failure;
        }
    }

    /** Reads a bounded process-local replay buffer, never the persisted SSE token stream. */
    public synchronized List<RunEvent> liveAfter(String runId, long version) throws Exception {
        LiveState state = liveStates.get(runId);
        if (state == null || !state.tenant.equals(TenantContext.get()))
            throw new IllegalArgumentException("unknown live run: " + runId);
        if ((state.frames.isEmpty() && version < state.version)
                || (!state.frames.isEmpty() && version < state.frames.getFirst().id() - 1))
            throw new RunCursorExpiredException();
        return state.frames.stream().filter(event -> event.id() > version).toList();
    }

    public synchronized AutoCloseable subscribe(String runId, Consumer<RunEvent> listener) throws Exception {
        if (find(runId) == null) throw new IllegalArgumentException("unknown run: " + runId);
        if (listener == null) throw new IllegalArgumentException("listener must not be null");
        listeners.computeIfAbsent(runId, ignored -> new ArrayList<Consumer<RunEvent>>()).add(listener);
        return () -> unsubscribe(runId, listener);
    }

    private synchronized void unsubscribe(String runId, Consumer<RunEvent> listener) {
        List<Consumer<RunEvent>> values = listeners.get(runId);
        if (values == null) return;
        values.remove(listener);
        if (values.isEmpty()) {
            listeners.remove(runId);
            LiveState state = liveStates.get(runId);
            if (state != null && (state.terminal || state.waiting) && state.activeText == null) liveStates.remove(runId);
        }
    }

    public synchronized Run find(String id) throws Exception {
        return store.listRuns().stream().filter(run -> run.id().equals(id)).findFirst().map(Run::from).orElse(null);
    }

    public synchronized List<Run> list() throws Exception {
        return store.listRuns().stream().map(Run::from).toList();
    }

    public synchronized List<RunEvent> events(String runId) throws Exception {
        List<RunEvent> result = new ArrayList<>();
        LiveState state = liveStates.get(runId);
        ActiveText active = state == null ? null : state.activeText;
        for (RunEventData item : store.listEvents(runId)) {
            if (active != null && active.item.id() == item.id()) {
                result.add(new RunEvent(item.id(), item.runId(), item.type(), active.content.toString(), item.createdAt(), active.updatedAt));
            } else result.add(RunEvent.from(item));
        }
        return List.copyOf(result);
    }

    /** Semantic items strictly after the supplied item sequence. */
    public synchronized List<RunEvent> eventsAfter(String runId, long afterEventId) throws Exception {
        return store.listEvents(runId).stream().map(RunEvent::from)
                .filter(event -> event.id() > afterEventId).toList();
    }

    public synchronized int subAgentDepth(String parentRunId) throws Exception {
        int depth = 0;
        String current = parentRunId;
        Set<String> visited = new HashSet<String>();
        List<RunData> all = store.listRuns();
        while (current != null && visited.add(current)) {
            RunData run = null;
            for (RunData candidate : all) {
                if (candidate.id().equals(current)) {
                    run = candidate;
                    break;
                }
            }
            if (run == null) break;
            if (run.kind() == RunKind.SUB_AGENT) depth++;
            current = run.parentRunId();
        }
        return depth;
    }

    private boolean transition(String id, RunStatus status, String error, String output,
                                             String eventType, String payload) throws Exception {
        RunEventSaveResult result;
        RunEvent notification;
        synchronized (this) {
            LiveState live = liveStates.get(id);
            if (live != null) finishTextLocked(id, live);
            RunData current = store.listRuns().stream().filter(run -> run.id().equals(id)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("unknown run: " + id));
            if (current.status() == status || current.status().terminal()) return false;
            RunData next = new RunData(current.id(), current.tenantId(), current.parentRunId(), current.kind(), status, current.conversationId(),
                    current.planId(), current.stepId(), current.agentId(), current.modelId(), current.startedAt(),
                    status.terminal() ? Instant.now() : null, error, output);
            String eventKey = "lifecycle:" + eventType + ":" + UUID.randomUUID();
            long eventId = store instanceof InMemoryRunStore memory ? memory.nextEventId() : 0;
            result = store.compareAndSetStatusAndEventResult(current, next,
                    new RunEventData(eventId, id, eventKey, eventType, payload, Instant.now()));
            if (result == null) {
                RunData observed = store.listRuns().stream().filter(run -> run.id().equals(id)).findFirst().orElse(null);
                if (observed != null && (observed.status() == status || observed.status().terminal())) return false;
                throw new IllegalStateException("concurrent run state update rejected: " + id);
            }
            notification = result.inserted() ? liveFrame(result.event()) : null;
            LiveState changed = liveStates.get(id);
            if (changed != null) {
                changed.terminal = status.terminal();
                changed.waiting = status == RunStatus.WAITING_APPROVAL;
            }
        }
        if (notification != null) notifyEvent(notification);
        if (status == RunStatus.WAITING_APPROVAL || status.terminal()) {
            synchronized (this) {
                if (!listeners.containsKey(id)) liveStates.remove(id);
            }
        }
        return true;
    }

    public static final class RunCursorExpiredException extends Exception {
        public RunCursorExpiredException() { super("run live buffer expired; reload its current state"); }
    }

    private void notifyEvent(RunEvent event) {
        List<Consumer<RunEvent>> listenersSnapshot;
        CompletableFuture<Void> previousNotification;
        CompletableFuture<Void> currentNotification = new CompletableFuture<Void>();
        synchronized (this) {
            listenersSnapshot = new ArrayList<Consumer<RunEvent>>(
                    listeners.getOrDefault(event.runId(), List.of()));
            previousNotification = notificationTails.getOrDefault(event.runId(), CompletableFuture.completedFuture(null));
            notificationTails.put(event.runId(), currentNotification);
        }
        if (!event.runId().equals(notifyingRun.get())) previousNotification.join();
        String previousRun = notifyingRun.get();
        notifyingRun.set(event.runId());
        try {
            for (Consumer<RunEvent> listener : listenersSnapshot) {
                try { listener.accept(event); }
                catch (Exception ignored) {
                    // A disconnected stream must not break run persistence or other subscribers.
                }
            }
        } finally {
            if (previousRun == null) notifyingRun.remove();
            else notifyingRun.set(previousRun);
            currentNotification.complete(null);
            synchronized (this) {
                if (notificationTails.get(event.runId()) == currentNotification) notificationTails.remove(event.runId());
            }
        }
    }
}
