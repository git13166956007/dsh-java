package io.github.git13166956007.aster.bootstrap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import io.github.git13166956007.aster.agent.AgentEvents;
import io.github.git13166956007.aster.core.AsterRuntime;
import io.github.git13166956007.aster.event.EventKey;

import java.sql.DriverManager;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
class AsterStudioApplicationTests {
    @Autowired AsterRuntime runtime;
    @Autowired Environment environment;
    @Test
    void contextLoads() {
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "ASTER_TEST_ALLOW_GLOBAL_RECOVERY", matches = "true")
    void configuredRuntimeDoesNotPersistStreamDeltas() throws Exception {
        String marker = "test.journal." + UUID.randomUUID();
        for (int i = 0; i < 20; i++) {
            runtime.events().rewrite(AgentEvents.STREAM_DELTA,
                    new AgentEvents.StreamDelta(marker, "text", "piece-" + i));
        }
        runtime.events().rewrite(new EventKey<>(marker, String.class), "ordinary event");
        try (var connection = DriverManager.getConnection(
                environment.getProperty("aster.persistence.jdbc-url"),
                environment.getProperty("aster.persistence.username"),
                environment.getProperty("aster.persistence.password"));
             var statement = connection.prepareStatement(
                     "SELECT event_name, COUNT(*) FROM aster_event_journal WHERE event_name=? "
                             + "OR (event_name='agent.model.delta' AND payload_json LIKE ?) GROUP BY event_name")) {
            statement.setString(1, marker);
            statement.setString(2, "%" + marker + "%");
            try (var rows = statement.executeQuery()) {
                int groups = 0;
                while (rows.next()) {
                    assertEquals(marker, rows.getString(1));
                    assertEquals(1, rows.getInt(2));
                    groups++;
                }
                assertEquals(1, groups);
            }
        }
    }
}
