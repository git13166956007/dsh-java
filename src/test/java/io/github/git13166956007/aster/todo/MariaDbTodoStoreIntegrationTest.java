package io.github.git13166956007.aster.todo;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MariaDbTodoStoreIntegrationTest {
    @Test
    void persistsProgressAndPreservesConversationIsolation() throws Exception {
        String url = System.getenv().getOrDefault("ASTER_DB_URL", "jdbc:mariadb://127.0.0.1:3307/aster");
        String user = System.getenv().getOrDefault("ASTER_DB_USER", "aster");
        String password = System.getenv().getOrDefault("ASTER_DB_PASSWORD", "aster-local-password");
        try (Connection ignored = DriverManager.getConnection(url, user, password)) {
            // Run against MariaDB when available.
        } catch (Exception exception) {
            assumeTrue(false, "MariaDB integration test skipped: " + exception.getMessage());
            return;
        }
        TodoStore store = new MariaDbTodoStore(url, user, password);
        String conversation = "todo-test-" + UUID.randomUUID();
        TodoItem item = store.add(conversation, "main", "Inspect");
        try {
            assertTrue(store.setInProgress(conversation, item.id(), true));
            assertTrue(store.list(conversation).get(0).inProgress());
            assertFalse(store.setDone("other-conversation", item.id(), true));
            assertTrue(store.setDone(conversation, item.id(), true));
            TodoItem completed = store.list(conversation).get(0);
            assertTrue(completed.done());
            assertFalse(completed.inProgress());
            assertTrue(store.setInProgress(conversation, item.id(), false));
            TodoItem pending = store.list(conversation).get(0);
            assertFalse(pending.done());
            assertFalse(pending.inProgress());
        } finally {
            store.delete(conversation, item.id());
        }
    }
}
