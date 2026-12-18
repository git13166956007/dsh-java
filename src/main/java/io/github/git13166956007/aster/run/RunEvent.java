package io.github.git13166956007.aster.run;

import java.time.Instant;

public record RunEvent(long id, String runId, String type, String payload, Instant createdAt, Instant endAt) {
    public RunEvent(long id, String runId, String type, String payload, Instant createdAt) {
        this(id, runId, type, payload, createdAt, null);
    }

    static RunEvent from(RunEventData data) {
        return new RunEvent(data.id(), data.runId(), data.type(), data.payload(), data.createdAt(), data.endAt());
    }
}
