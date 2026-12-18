package io.github.git13166956007.aster.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

class MariaDbRunStoreIntegrationTest {
    @Test
    void restartMarksChatInterruptedWithoutDiscardingPublishedText() throws Exception {
        assumeTrue("true".equals(System.getenv("ASTER_TEST_ALLOW_GLOBAL_RECOVERY")),
                "global recovery test requires an explicitly isolated database");
        String url = System.getenv().getOrDefault("ASTER_DB_URL", "jdbc:mariadb://127.0.0.1:3307/aster");
        String user = System.getenv().getOrDefault("ASTER_DB_USER", "aster");
        String password = System.getenv().getOrDefault("ASTER_DB_PASSWORD", "aster-local-password");
        try (Connection ignored = DriverManager.getConnection(url, user, password)) {
        } catch (Exception exception) {
            assumeTrue(false, "MariaDB integration test skipped: " + exception.getMessage());
        }
        MariaDbRunStore store = new MariaDbRunStore(url, user, password);
        RunManager first = new RunManager(store);
        String runId = first.start(new RunSpec(null, RunKind.CHAT, null, null, null, null, null));
        try {
            first.event(runId, null, "reasoning_delta", "已显示推理");
            first.event(runId, null, "model_delta", "已显示回答");
            RunManager restarted = new RunManager(new MariaDbRunStore(url, user, password));
            restarted.interruptOrphanedChats();
            assertEquals(RunStatus.FAILED, restarted.find(runId).status());
            assertEquals(true, restarted.find(runId).error().contains("中断"));
            assertEquals(true, restarted.events(runId).stream().anyMatch(event -> "已显示推理".equals(event.payload())));
            assertEquals(true, restarted.events(runId).stream().anyMatch(event -> "已显示回答".equals(event.payload())));
            assertEquals(true, restarted.events(runId).stream().anyMatch(event -> "run_failed".equals(event.type())));
        } finally {
            try (Connection connection = DriverManager.getConnection(url, user, password)) {
                for (String table : List.of("aster_run_content_block", "aster_run_display_item", "aster_run")) {
                    try (PreparedStatement delete = connection.prepareStatement("DELETE FROM " + table
                            + ("aster_run".equals(table) ? " WHERE id=?" : " WHERE run_id=?"))) {
                        delete.setString(1, runId);
                        delete.executeUpdate();
                    }
                }
            }
        }
    }

    @Test
    void retainsFailedOutputAndApprovalHistory() throws Exception {
        String url = System.getenv().getOrDefault("ASTER_DB_URL", "jdbc:mariadb://127.0.0.1:3307/aster");
        String user = System.getenv().getOrDefault("ASTER_DB_USER", "aster");
        String password = System.getenv().getOrDefault("ASTER_DB_PASSWORD", "aster-local-password");
        try (Connection ignored = DriverManager.getConnection(url, user, password)) {
        } catch (Exception exception) {
            assumeTrue(false, "MariaDB integration test skipped: " + exception.getMessage());
        }
        MariaDbRunStore store = new MariaDbRunStore(url, user, password);
        RunManager manager = new RunManager(store);
        String runId = manager.start(RunSpec.standalone());
        try {
            manager.event(runId, null, "model_delta", "你好");
            long cursor = manager.events(runId).get(1).id();
            manager.event(runId, null, "model_delta", "，世界");
            manager.waitForApproval(runId, "tool {}");
            assertEquals(true, manager.eventsAfter(runId, cursor).stream()
                    .anyMatch(event -> "，世界".equals(event.payload())));
            manager.resume(runId);
            manager.fail(runId, "boom");
            assertEquals("你好，世界", manager.events(runId).stream()
                    .filter(event -> "model_delta".equals(event.type()))
                    .map(RunEvent::payload).reduce("", String::concat));
            assertEquals(true, manager.eventsAfter(runId, cursor).stream()
                    .anyMatch(event -> "，世界".equals(event.payload())));
            try (Connection connection = DriverManager.getConnection(url, user, password);
                 PreparedStatement statement = connection.prepareStatement(
                         "SELECT COUNT(*) FROM aster_run_display_item WHERE run_id=?")) {
                statement.setString(1, runId);
                try (var rows = statement.executeQuery()) {
                    rows.next();
                    assertEquals(true, rows.getInt(1) > 0);
                }
            }
            manager.event(runId, "post-terminal", "diagnostic", "retained");
            assertEquals(true, manager.events(runId).stream().anyMatch(event -> "retained".equals(event.payload())));
        } finally {
            try (Connection connection = DriverManager.getConnection(url, user, password)) {
                for (String table : List.of("aster_run_content_block", "aster_run_display_item", "aster_run")) {
                    try (PreparedStatement delete = connection.prepareStatement("DELETE FROM " + table
                            + ("aster_run".equals(table) ? " WHERE id=?" : " WHERE run_id=?"))) {
                        delete.setString(1, runId);
                        delete.executeUpdate();
                    }
                }
            }
        }
    }

    @Test
    void competingManagersCannotOverwriteTerminalRunState() throws Exception {
        String url = System.getenv().getOrDefault("ASTER_DB_URL", "jdbc:mariadb://127.0.0.1:3307/aster");
        String user = System.getenv().getOrDefault("ASTER_DB_USER", "aster");
        String password = System.getenv().getOrDefault("ASTER_DB_PASSWORD", "aster-local-password");
        try (Connection ignored = DriverManager.getConnection(url, user, password)) {
            // Database is available; the test below is authoritative.
        } catch (Exception exception) {
            assumeTrue(false, "MariaDB integration test skipped: " + exception.getMessage());
            return;
        }

        RunManager first = new RunManager(new MariaDbRunStore(url, user, password));
        RunManager second = new RunManager(new MariaDbRunStore(url, user, password));
        String runId = first.start(new RunSpec(null, RunKind.AGENT, null, null, null, null, null));
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> completed = executor.submit(() -> {
                try { first.complete(runId, "done"); }
                catch (Exception exception) { throw new RuntimeException(exception); }
            });
            Future<?> cancelled = executor.submit(() -> {
                try { second.cancel(runId); }
                catch (Exception exception) { throw new RuntimeException(exception); }
            });
            completed.get();
            cancelled.get();

            Run saved = first.find(runId);
            assertEquals(true, saved.status().terminal());
            assertEquals(true, first.events(runId).stream().anyMatch(event ->
                    "run_completed".equals(event.type()) || "run_cancelled".equals(event.type())));
        } finally {
            executor.shutdownNow();
            try (Connection connection = DriverManager.getConnection(url, user, password);
                 PreparedStatement run = connection.prepareStatement("DELETE FROM aster_run WHERE id=?")) {
                run.setString(1, runId);
                run.executeUpdate();
            }
        }
    }

    @Test
    void runEventKeysAreIdempotentAcrossStoreInstances() throws Exception {
        String url = System.getenv().getOrDefault("ASTER_DB_URL", "jdbc:mariadb://127.0.0.1:3307/aster");
        String user = System.getenv().getOrDefault("ASTER_DB_USER", "aster");
        String password = System.getenv().getOrDefault("ASTER_DB_PASSWORD", "aster-local-password");
        try (Connection ignored = DriverManager.getConnection(url, user, password)) {
            // Database is available; the assertions below are authoritative.
        } catch (Exception exception) {
            assumeTrue(false, "MariaDB integration test skipped: " + exception.getMessage());
            return;
        }

        RunManager first = new RunManager(new MariaDbRunStore(url, user, password));
        RunManager second = new RunManager(new MariaDbRunStore(url, user, password));
        String runId = first.start(RunSpec.standalone());
        try {
            first.event(runId, "tool:retry", "tool_call", "weather");
            second.event(runId, "tool:retry", "tool_call", "weather");
            assertEquals(2, first.events(runId).size());
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                    () -> second.event(runId, "tool:retry", "tool_call", "different"));
        } finally {
            try (Connection connection = DriverManager.getConnection(url, user, password);
                 PreparedStatement run = connection.prepareStatement("DELETE FROM aster_run WHERE id=?")) {
                run.setString(1, runId);
                run.executeUpdate();
            }
        }
    }

    @Test
    void runsAreIsolatedByTenant() throws Exception {
        String url = System.getenv().getOrDefault("ASTER_DB_URL", "jdbc:mariadb://127.0.0.1:3307/aster");
        String user = System.getenv().getOrDefault("ASTER_DB_USER", "aster");
        String password = System.getenv().getOrDefault("ASTER_DB_PASSWORD", "aster-local-password");
        try (Connection ignored = DriverManager.getConnection(url, user, password)) {
            // Database is available; the assertions below are authoritative.
        } catch (Exception exception) {
            assumeTrue(false, "MariaDB integration test skipped: " + exception.getMessage());
            return;
        }

        RunManager manager = new RunManager(new MariaDbRunStore(url, user, password));
        String runId;
        try {
            io.github.git13166956007.aster.security.SecurityContext.set(
                    new io.github.git13166956007.aster.security.Principal("user-a", "tenant-run-a", java.util.Set.of()));
            runId = manager.start(RunSpec.standalone());
        } finally {
            io.github.git13166956007.aster.security.SecurityContext.clear();
        }

        try {
            io.github.git13166956007.aster.security.SecurityContext.set(
                    new io.github.git13166956007.aster.security.Principal("user-b", "tenant-run-b", java.util.Set.of()));
            assertEquals(null, manager.find(runId));
            assertEquals(false, manager.list().stream().anyMatch(run -> run.id().equals(runId)));
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> manager.complete(runId, "cross tenant"));
        } finally {
            io.github.git13166956007.aster.security.SecurityContext.clear();
        }

        try {
            io.github.git13166956007.aster.security.TenantContext.set("tenant-run-a");
            org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> manager.complete(runId, "done"));
            assertEquals(true, manager.list().stream().anyMatch(run -> run.id().equals(runId)));
        } finally {
            io.github.git13166956007.aster.security.TenantContext.set("default");
            try (Connection connection = DriverManager.getConnection(url, user, password);
                 PreparedStatement run = connection.prepareStatement("DELETE FROM aster_run WHERE id=? AND tenant_id=?")) {
                run.setString(1, runId);
                run.setString(2, "tenant-run-a");
                run.executeUpdate();
            }
        }
    }
}
