package io.github.git13166956007.aster.run;

import java.util.List;

public interface RunStore {
    List<RunData> listRuns() throws Exception;

    List<RunEventData> listEvents(String runId) throws Exception;

    void saveRun(RunData run) throws Exception;

    default void createRun(RunData run) throws Exception { saveRun(run); }

    default boolean compareAndSetStatus(RunData expected, RunData next) throws Exception {
        saveRun(next);
        return true;
    }

    /** Transitions a run and appends its lifecycle event as one store operation when supported. */
    default RunEventData compareAndSetStatusAndEvent(RunData expected, RunData next, RunEventData event)
            throws Exception {
        if (!compareAndSetStatus(expected, next)) return null;
        return saveEvent(event);
    }

    default RunEventSaveResult compareAndSetStatusAndEventResult(RunData expected, RunData next,
                                                                   RunEventData event) throws Exception {
        RunEventData saved = compareAndSetStatusAndEvent(expected, next, event);
        return saved == null ? null : new RunEventSaveResult(saved, true);
    }

    RunEventData saveEvent(RunEventData event) throws Exception;

    default RunEventSaveResult saveEventResult(RunEventData event) throws Exception {
        return new RunEventSaveResult(saveEvent(event), true);
    }

    /** Creates an ordered display item whose text is stored in content blocks. */
    default RunEventData createTextItem(String runId, String type) throws Exception {
        throw new UnsupportedOperationException("run text blocks are not supported");
    }

    /** Upserts one bounded block belonging to a semantic text item. */
    default void saveTextBlock(String runId, long itemId, int blockIndex, String content) throws Exception {
        throw new UnsupportedOperationException("run text blocks are not supported");
    }

    /** Reads blocks in index order; an empty list means the item has no persisted blocks. */
    default List<String> textBlocks(String runId, long itemId) throws Exception {
        throw new UnsupportedOperationException("run text blocks are not supported");
    }

    /** Mark chat runs left by a previous single-instance process as interrupted. */
    default void interruptOrphanedChats() throws Exception { }

    /** Deletes a run's persisted display items and content blocks. */
    default void clearEvents(String runId) throws Exception {
    }

}
