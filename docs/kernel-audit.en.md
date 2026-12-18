# Kernel audit and boundaries

[简体中文](kernel-audit.md) | **English**

Updated December 18, 2026. This document summarizes implementations and remaining verification from the current workspace. The existence of a class or API does not mean it has passed production acceptance.

## Existing implementation

- **Runtime and plugins:** `AsterRuntime`, Scope, plugin installation and removal, service leases, dependency and capability checks, and optional plugin JAR hash verification.
- **Events:** typed `EventKey` / `EventSchema`, event handler chains, and an optional journal; model text deltas are excluded from the journal. Dead-letter queue and validation behavior depend on their integration paths.
- **Agent and runs:** model and tool calls, approval, cancellation, Turn / Step / Attempt tracking, run display items, and reconnection. See [chat recovery](chat-resume-without-event-stream.en.md) for persistence and recovery boundaries.
- **Authentication and audit:** API keys, optional OIDC, `Principal`, `TenantContext`, tool policies, host checks, encrypted credentials, and auditing implementations.
- **Observability:** a trace filter, structured logging, and `/api/v1/metrics`; metric coverage and alerting still need acceptance.
- **Collaboration and planning:** plans, sub-agents, teams, task boards, and messaging APIs exist. Team state is currently in process memory.
- **Distributed building blocks:** lease, fencing-token, and recovery-coordinator code exists; full multi-node recovery is not enabled in the current application wiring.

## Key items to verify

1. **Tenants and permissions:** some persistence paths filter by tenant, but this does not establish isolation for all APIs, caches, asynchronous jobs, teams, or event subscriptions. End-to-end multi-tenant tests are needed.
2. **Live service replacement:** `RuntimeServices` is registered as a bridge bean, but long-lived components may retain constructor-time references. Verify replacement and failure rollback end to end.
3. **Single-instance recovery:** ordinary chats are marked interrupted after process restart. Lease classes alone do not establish multi-node support. Verify approvals, concurrency, and external tool side effects.
4. **Session projections:** messages are projected from SessionEvents; `ProjectionCheckpoint` is not yet integrated into a complete rebuild flow. Logical deletion does not automatically remove events physically.
5. **Data and network security:** MCP credential encryption, KMS, and outbound address checks exist, but deployments still need verification of key rotation, DNS rebinding, redaction, and tool sandboxing.
6. **Capacity and retention:** display blocks, session events, and the runtime journal grow. Define large-content limits, sensitive-data handling, retention, and cleanup.

## Recent verification

On December 18, 2026, after removing Flyway, the application started against an isolated empty MariaDB database and initialized 27 tables; all 275 backend tests passed with no skips. This does not constitute multi-user, multi-node, or production failure-recovery acceptance.
