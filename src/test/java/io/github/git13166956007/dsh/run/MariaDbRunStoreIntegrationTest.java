package io.github.git13166956007.dsh.run;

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
    void competingManagersCannotOverwriteTerminalRunState() throws Exception {
        String url = System.getenv().getOrDefault("DSH_DB_URL", "jdbc:mariadb://127.0.0.1:3307/dsh");
        String user = System.getenv().getOrDefault("DSH_DB_USER", "dsh");
        String password = System.getenv().getOrDefault("DSH_DB_PASSWORD", "dsh-local-password");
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
            assertEquals(2, first.events(runId).size());
        } finally {
            executor.shutdownNow();
            try (Connection connection = DriverManager.getConnection(url, user, password);
                 PreparedStatement events = connection.prepareStatement("DELETE FROM dsh_run_event WHERE run_id=?");
                 PreparedStatement run = connection.prepareStatement("DELETE FROM dsh_run WHERE id=?")) {
                events.setString(1, runId);
                events.executeUpdate();
                run.setString(1, runId);
                run.executeUpdate();
            }
        }
    }

    @Test
    void runEventKeysAreIdempotentAcrossStoreInstances() throws Exception {
        String url = System.getenv().getOrDefault("DSH_DB_URL", "jdbc:mariadb://127.0.0.1:3307/dsh");
        String user = System.getenv().getOrDefault("DSH_DB_USER", "dsh");
        String password = System.getenv().getOrDefault("DSH_DB_PASSWORD", "dsh-local-password");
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
                 PreparedStatement events = connection.prepareStatement("DELETE FROM dsh_run_event WHERE run_id=?");
                 PreparedStatement run = connection.prepareStatement("DELETE FROM dsh_run WHERE id=?")) {
                events.setString(1, runId);
                events.executeUpdate();
                run.setString(1, runId);
                run.executeUpdate();
            }
        }
    }

    @Test
    void runsAreIsolatedByTenant() throws Exception {
        String url = System.getenv().getOrDefault("DSH_DB_URL", "jdbc:mariadb://127.0.0.1:3307/dsh");
        String user = System.getenv().getOrDefault("DSH_DB_USER", "dsh");
        String password = System.getenv().getOrDefault("DSH_DB_PASSWORD", "dsh-local-password");
        try (Connection ignored = DriverManager.getConnection(url, user, password)) {
            // Database is available; the assertions below are authoritative.
        } catch (Exception exception) {
            assumeTrue(false, "MariaDB integration test skipped: " + exception.getMessage());
            return;
        }

        RunManager manager = new RunManager(new MariaDbRunStore(url, user, password));
        String runId;
        try {
            io.github.git13166956007.dsh.security.SecurityContext.set(
                    new io.github.git13166956007.dsh.security.Principal("user-a", "tenant-run-a", java.util.Set.of()));
            runId = manager.start(RunSpec.standalone());
        } finally {
            io.github.git13166956007.dsh.security.SecurityContext.clear();
        }

        try {
            io.github.git13166956007.dsh.security.SecurityContext.set(
                    new io.github.git13166956007.dsh.security.Principal("user-b", "tenant-run-b", java.util.Set.of()));
            assertEquals(null, manager.find(runId));
            assertEquals(false, manager.list().stream().anyMatch(run -> run.id().equals(runId)));
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> manager.complete(runId, "cross tenant"));
        } finally {
            io.github.git13166956007.dsh.security.SecurityContext.clear();
        }

        try {
            io.github.git13166956007.dsh.security.TenantContext.set("tenant-run-a");
            org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> manager.complete(runId, "done"));
            assertEquals(true, manager.list().stream().anyMatch(run -> run.id().equals(runId)));
        } finally {
            io.github.git13166956007.dsh.security.TenantContext.set("default");
            try (Connection connection = DriverManager.getConnection(url, user, password);
                 PreparedStatement events = connection.prepareStatement("DELETE FROM dsh_run_event WHERE run_id=?");
                 PreparedStatement run = connection.prepareStatement("DELETE FROM dsh_run WHERE id=? AND tenant_id=?")) {
                events.setString(1, runId);
                events.executeUpdate();
                run.setString(1, runId);
                run.setString(2, "tenant-run-a");
                run.executeUpdate();
            }
        }
    }
}
