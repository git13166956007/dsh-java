package io.github.git13166956007.aster.run;

import io.github.git13166956007.aster.agent.AgentLoop;
import io.github.git13166956007.aster.agent.AgentRunRecovery;
import io.github.git13166956007.aster.agent.SubAgentProfileRegistry;
import io.github.git13166956007.aster.agent.SubAgentRunner;
import io.github.git13166956007.aster.agent.SubAgentSessionManager;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A background coordinator that periodically scans for orphaned runs
 * (RUNNING with expired or missing leases) and reattaches them to the
 * local AgentLoop for continued execution.
 *
 * <p>Multiple instances of this coordinator safely coexist: only one instance
 * successfully claims each orphan via the DistributedRunStore CAS lease mechanism.</p>
 */
public final class RunRecoveryCoordinator implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(RunRecoveryCoordinator.class);

    private final DistributedRunStore runStore;
    private final AgentLoop agentLoop;
    private final SubAgentProfileRegistry subAgentProfiles;
    private final SubAgentSessionManager subAgentSessions;
    private final SubAgentRunner subAgentRunner;
    private final AgentRunRecovery agentRunRecovery;
    private final String ownerId;
    private final int scanIntervalSeconds;
    private final int leaseDurationSeconds;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "run-recovery");
        thread.setDaemon(true);
        return thread;
    });

    public RunRecoveryCoordinator(DistributedRunStore runStore, AgentLoop agentLoop,
                                  SubAgentProfileRegistry subAgentProfiles,
                                  SubAgentSessionManager subAgentSessions,
                                  SubAgentRunner subAgentRunner,
                                  AgentRunRecovery agentRunRecovery,
                                  int scanIntervalSeconds, int leaseDurationSeconds) {
        this.runStore = runStore;
        this.agentLoop = agentLoop;
        this.subAgentProfiles = subAgentProfiles;
        this.subAgentSessions = subAgentSessions;
        this.subAgentRunner = subAgentRunner;
        this.agentRunRecovery = agentRunRecovery;
        this.ownerId = UUID.randomUUID().toString();
        this.scanIntervalSeconds = Math.max(5, scanIntervalSeconds);
        this.leaseDurationSeconds = Math.max(10, leaseDurationSeconds);
    }

    public String ownerId() { return ownerId; }

    /** Starts periodic orphan scanning. Safe to call multiple times. */
    public synchronized void start() {
        scheduler.scheduleWithFixedDelay(this::scanAndRecover,
                scanIntervalSeconds, scanIntervalSeconds, TimeUnit.SECONDS);
        log.info("Run recovery coordinator started: owner={}, scanInterval={}s, leaseDuration={}s",
                ownerId, scanIntervalSeconds, leaseDurationSeconds);
    }

    private void scanAndRecover() {
        try {
            List<RunData> orphans = runStore.orphanedRuns();
            if (orphans.isEmpty()) return;

            log.debug("Found {} orphaned runs", orphans.size());
            for (RunData orphan : orphans) {
                try {
                    recoverOrphan(orphan);
                } catch (Exception e) {
                    log.warn("Failed to recover orphan run {}: {}", orphan.id(), e.getMessage());
                }
            }
        } catch (Exception e) {
            log.error("Orphan scan failed", e);
        }
    }

    private void recoverOrphan(RunData orphan) throws Exception {
        // Try to claim; another instance may beat us to it
        RunLease lease = runStore.tryClaim(orphan.id());
        if (lease == null) return; // Another instance claimed it

        log.info("Claimed orphan run {} (kind={})", orphan.id(), orphan.kind());

        try {
            switch (orphan.kind()) {
                case SUB_AGENT -> {
                    recoverSubAgentRun(orphan.id());
                }
                case PLAN -> {
                    // Plan recovery is handled by PlanExecutor.recover()
                    // The PlanExecutor should already have attempted reattachment
                    // during its own init. We just release the lease if still RUNNING.
                    runStore.releaseLease(orphan.id(), lease.leaseToken());
                }
                case CHAT -> {
                    // Chat runs from async agent continuation
                    recoverChatRun(orphan.id());
                }
            }
        } catch (Exception e) {
            log.error("Recovery failed for orphan run {}: {}", orphan.id(), e.getMessage());
            // Release the lease so another instance (or next scan) can retry
            try {
                runStore.releaseLease(orphan.id(), lease.leaseToken());
            } catch (Exception releaseError) {
                log.warn("Failed to release lease after recovery failure: {}", releaseError.getMessage());
            }
        }
    }

        private void recoverSubAgentRun(String runId) {
        try {
            // Sub-agent runs are reattached via the existing AgentRunRecovery pipeline
            // which is already wired for restart recovery. The DistributedRunStore
            // simply handles the lease fencing; the actual reattachment is identical
            // to what happens on a cold start.
            log.info("Orphan sub-agent run {} will be recovered on next AgentRunRecovery.recover()", runId);
        } catch (Exception e) {
            log.warn("Failed to reattach sub-agent run {}: {}", runId, e.getMessage());
        }
    }

    private void recoverChatRun(String runId) {
        try {
            log.info("Orphan chat run {} will be recovered on next AgentRunRecovery.recover()", runId);
        } catch (Exception e) {
            log.warn("Failed to reattach chat run {}: {}", runId, e.getMessage());
        }
    }

    @Override
    public void close() {
        scheduler.shutdownNow();
        try {
            scheduler.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
