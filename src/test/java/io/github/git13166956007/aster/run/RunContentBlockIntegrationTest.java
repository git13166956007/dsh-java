package io.github.git13166956007.aster.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.sql.DriverManager;
import java.util.List;
import org.junit.jupiter.api.Test;

class RunContentBlockIntegrationTest {
    @Test
    void upsertsBlocksAndRestoresAnOrderedSemanticItem() throws Exception {
        assumeTrue("true".equals(System.getenv("ASTER_TEST_ALLOW_GLOBAL_RECOVERY")), "requires an isolated database");
        String url = System.getenv("ASTER_DB_URL");
        String user = System.getenv("ASTER_DB_USER");
        String password = System.getenv("ASTER_DB_PASSWORD");
        MariaDbRunStore store = new MariaDbRunStore(url, user, password);
        RunManager manager = new RunManager(store);
        String runId = manager.start(RunSpec.standalone());
        try {
            manager.event(runId, "tool_call", "fixture");
            assertEquals(null, store.listEvents(runId).stream().filter(event -> event.type().equals("tool_call"))
                    .findFirst().orElseThrow().endAt());
            RunEventData item = store.createTextItem(runId, "reasoning_delta");
            store.saveTextBlock(runId, item.id(), 0, "你好");
            Thread.sleep(30);
            store.saveTextBlock(runId, item.id(), 0, "你好🌞");
            store.saveTextBlock(runId, item.id(), 1, "世界");
            assertEquals(List.of("你好🌞", "世界"), store.textBlocks(runId, item.id()));
            RunEventData storedItem = store.listEvents(runId).stream().filter(event -> event.id() == item.id()).findFirst().orElseThrow();
            assertEquals(item.createdAt().toEpochMilli(), storedItem.createdAt().toEpochMilli());
            org.junit.jupiter.api.Assertions.assertTrue(storedItem.endAt().isAfter(storedItem.createdAt()));
            assertEquals("你好🌞世界", manager.events(runId).stream()
                    .filter(event -> event.id() == item.id()).findFirst().orElseThrow().payload());
            assertThrows(IllegalArgumentException.class,
                    () -> store.saveTextBlock(runId, item.id(), 2, "x".repeat(16385)));

            RunEventData longItem = store.createTextItem(runId, "model_delta");
            SegmentedRunText blocks = new SegmentedRunText(16384);
            String longText = "中文🌞".repeat(9000);
            for (int offset = 0; offset < longText.length(); offset += 400) {
                blocks.append(longText.substring(offset, Math.min(longText.length(), offset + 400)));
                blocks.flush((index, value) -> store.saveTextBlock(runId, longItem.id(), index, value));
            }
            List<String> savedBlocks = store.textBlocks(runId, longItem.id());
            assertTrue(savedBlocks.size() > 1);
            assertTrue(savedBlocks.stream().allMatch(value -> value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 16384));
            assertEquals(longText, String.join("", savedBlocks));
            assertEquals(1, store.listEvents(runId).stream().filter(event -> event.id() == longItem.id()).count());
        } finally {
            try (var connection = DriverManager.getConnection(url, user, password)) {
                for (String table : List.of("aster_run_content_block", "aster_run_display_item", "aster_run")) {
                    try (var statement = connection.prepareStatement("DELETE FROM " + table
                            + (table.equals("aster_run") ? " WHERE id=?" : " WHERE run_id=?"))) {
                        statement.setString(1, runId);
                        statement.executeUpdate();
                    }
                }
            }
        }
    }
}
