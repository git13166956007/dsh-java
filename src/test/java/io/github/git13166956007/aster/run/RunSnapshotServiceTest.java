package io.github.git13166956007.aster.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RunSnapshotServiceTest {
    @Test
    void snapshotUsesCommittedVersionAndAggregatedText() throws Exception {
        InMemoryRunStore store = new InMemoryRunStore();
        RunManager manager = new RunManager(store);
        String runId = UUID.randomUUID().toString();
        store.createRun(new RunData(runId, "default", null, RunKind.CHAT, RunStatus.RUNNING,
                "conversation", null, null, null, null, Instant.now(), null, null, null));
        manager.event(runId, null, "reasoning_delta", "思考");
        manager.event(runId, null, "model_delta", "你好");
        manager.event(runId, null, "model_delta", "，世界");

        RunSnapshot snapshot = new RunSnapshotService(manager).snapshot(runId);
        assertEquals("你好，世界", snapshot.text());
        assertEquals("思考", snapshot.reasoning());
        assertEquals(3L, snapshot.version());
        assertTrue(snapshot.steps().isEmpty());
    }
}
