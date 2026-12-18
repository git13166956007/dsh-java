package io.github.git13166956007.aster.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class RunLiveTextTest {
    @Test
    void snapshotAndLiveUpdatesCoverTheGapWithoutPersistingDeltas() throws Exception {
        InMemoryRunStore store = new InMemoryRunStore();
        RunManager manager = new RunManager(store);
        String run = manager.start(RunSpec.standalone());
        manager.textDelta(run, "model_delta", "你好");
        assertEquals("", store.listEvents(run).get(1).payload());
        RunManager.LiveSubscription snapshot = manager.subscribeSnapshot(run, ignored -> { });
        assertEquals("你好", snapshot.events().get(1).payload());
        manager.textDelta(run, "model_delta", "，世界");
        List<RunEvent> tail = manager.liveAfter(run, snapshot.version());
        assertEquals(List.of("，世界"), tail.stream().map(RunEvent::payload).toList());
        manager.flushText(run);
        assertEquals("你好，世界", store.listEvents(run).get(1).payload());
        manager.complete(run, "你好，世界");
        assertEquals("你好，世界", manager.events(run).get(1).payload());
        assertThrows(IllegalStateException.class, () -> manager.textDelta(run, "model_delta", "late"));
        snapshot.subscription().close();
    }

    @Test
    void expiredMemoryCursorCanReloadACompleteSnapshot() throws Exception {
        InMemoryRunStore store = new InMemoryRunStore();
        RunManager manager = new RunManager(store);
        String run = manager.start(RunSpec.standalone());
        RunManager.LiveSubscription first = manager.subscribeSnapshot(run, ignored -> { });
        for (int i = 0; i < 1030; i++) manager.textDelta(run, "model_delta", "a");
        assertThrows(RunManager.RunCursorExpiredException.class, () -> manager.liveAfter(run, first.version()));
        RunManager.LiveSubscription recovered = manager.subscribeSnapshot(run, ignored -> { });
        assertTrue(recovered.events().stream().anyMatch(event -> event.payload() != null && event.payload().length() == 1030));
        first.subscription().close();
        recovered.subscription().close();
    }
}
