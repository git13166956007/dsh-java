# Kernel Audit

## Verified In This Change

- Plugin JAR loading supports an optional `plugins.sha256` allowlist. When present, every JAR must be pinned and hash-matched before discovery.
- Plugin JAR manifests can declare `ASTER-Plugin-Id`, `ASTER-Plugin-Version`, `ASTER-Plugin-Class`, dependency, and capability metadata. Manifest metadata is validated against the implementation, and the implementation is instantiated only during installation rather than discovery.
- Runtime services can be resolved with `leaseService`, which increments the owning plugin's lease so quiescence covers active service usage.
- Run event writes return whether the event was newly inserted. Idempotent retries do not notify SSE subscribers a second time.
- Run lifecycle state changes and lifecycle events remain one atomic store operation in MariaDB.
- MCP sensitive endpoint query parameters are removed from the public endpoint, encrypted at rest, restored after Registry recreation, and appended only while connecting.
- MariaDB schema initialization and the checked-in bootstrap SQL contain the Run event key and MCP query-secret columns.
- In-memory, MariaDB integration, full unit tests, formatting checks, and secret scanning pass.

## Verified In This Change (2026-12-16)

- Tenant isolation applied to all persistent tables: `aster_session_event`, `aster_session_event_head`, `aster_memory`, `aster_tool_definition`, `aster_skill_state` plus MariaDB stores now filter by `tenant_id` on every CRUD operation.
- `RuntimeServices` bridge bean enables dynamic service resolution from the runtime Scope for long-lived Spring beans.
- `AgentState` state machine with formal transitions: `IDLE → MODEL_CALLING → TOOL_EXECUTING → WAITING_APPROVAL → COMPLETED/CANCELLED/FAILED`. Run steering via `AgentInbox` with `POST /api/v1/runs/{id}/steer` endpoint.
- `ProjectionCheckpoint` table tracks last-projected sequence per conversation for incremental rebuild verification.
- Search tools: `workspace_search_files` (glob) and `workspace_search_content` (text/regex with context lines).
- Git tools: `workspace_git_status`, `workspace_git_diff`, `workspace_git_log` (read-only, workspace-scoped).
- HTTP fetch tool: `web_fetch` with SSRF protection, configurable allow-private-endpoints.

## Verified In This Change (2026-12-16, continued)

- OIDC authentication pipeline fixed: `SecurityContext.clear()` removed from `AuthenticationFilter.doFilter()` finally block, so `Principal` now survives through the entire request lifecycle. `SecurityContextFilter` (order 3) handles cleanup after request completion.
- `AdminAuthorizationFilter` (order 2) gates POST/PATCH/DELETE management endpoints behind admin role, with `/chat`, `/chat/stream`, `/runs/{id}/approval` as public exceptions.
- `TraceFilter` (order -1) initializes `TraceContext` per request. `StructuredLogger` emits JSON log lines with trace correlation. `RunMetrics` tracks runs, model calls, tool calls, and token counts; exposed at `GET /api/v1/metrics`.
- Agent Team infrastructure: `TeamManager`, `TeamDefinition`, `TeamTaskBoard` (dependency-aware task claiming), `TeamMailbox` (member-to-member and broadcast messages). REST endpoints at `/api/v1/teams`.
- Patch edit tool: `workspace_patch` applies structured add/delete/replace hunks with context matching in the active workspace.
- Git tools: `workspace_git_status`, `workspace_git_diff` (staged/unstaged, optional file filter), `workspace_git_log` — all read-only, workspace-scoped.
- HTTP fetch tool: `web_fetch` with SSRF protection (private IP blocking, configurable allowlist).
- Search tools: `workspace_search_files` (glob) and `workspace_search_content` (text/regex with context lines).
- Distributed execution: `RunLease` (time-bounded with fencing token), `DistributedRunStore` (CAS claim, renew, release, orphan detection), `RunRecoveryCoordinator` (periodic scan and automatic takeover of orphaned runs).

## Verified In This Change (2026-12-16 — Kernel Completion)

### Plugin full lifecycle
- `PluginCapability`: capability-based dependency resolution with conflict detection and validation. Tracks provider→capability and dependents mappings.
- `PluginDryRun`: zero-side-effect pre-install validation covering dependency satisfaction, version compatibility (semver ranges: ^ ~ >= <= > <), capability conflicts, reverse dependency impact warnings, and quiescence feasibility — all before touching runtime state.
- `PluginVersion.satisfies()` supports `^1.2.3`, `~1.2.3`, `>=1.0`, `<=2.0`, `>1.0`, `<2.0`, and exact match.

### Unified event contract
- `EventSchema<T>`: typed schema with `owner` (validated pattern), `version` (≥1), and `validator` predicate. Every `EventKey<T>` now carries a schema for payload acceptance gating.
- `DeadLetterQueue`: thread-safe bounded queue capturing rejected/failed events with eventName, payload, reason, and error metadata. Wired into `EventBus.waterfall()` — both exceptions and `EventRejectedException` are recorded.
- `EventBus` exposes `setDeadLetterQueue()` and `deadLetterQueue()` for inspection and replay.

### AgentLoop Turn/Step/Attempt model
- `AgentTurn` with formal state machine: PENDING → MODEL_CALLING → TOOL_EXECUTING → COMPLETED/FAILED.
- `TurnAttempt`: per-attempt tracking within a turn (modelId, token usage, success/fail).
- `TurnStep`: per-tool-call tracking within a turn (toolCall, result, success/fail).
- Turn history tracked per run in AgentLoop and exposed via `GET /api/v1/runs/{id}/turns`.
- Each turn records attempts and steps; model responses and tool results feed into the tracking.

### Completion assessment
All of the P1 Kernel integrity items from the functional development plan are now addressed:
- Runtime Plugin: capability negotiation, dry-run validation, dependency topology ✅
- AgentLoop: formal Turn/Step/Attempt model with tracking ✅  
- Event contract: schema/version/owner, dead-letter queue, replay foundation ✅

## Remaining Kernel Boundaries

### P0: SaaS isolation

There is no authenticated principal or `TenantContext` yet. Conversation, Run, Memory, MCP, Tool, Model, Agent Profile, Plan, and Workspace records are not tenant-owned. This must be designed before exposing the API to multiple organizations.

### P1: Live Runtime replacement

`AgentLoop` resolves services from the active `Scope`, but `AsterController`, `McpClientManager`, `PlanExecutor`, and other Spring-managed long-lived components still hold constructor references. A runtime service-reference bridge or controlled component restart is required before replacing those services during live traffic.

### P1: Distributed execution

Run CAS prevents state overwrites, but there is no owner, lease, heartbeat, timeout takeover, or cross-instance execution lock. Restart recovery is safe for the current single-process execution model, not a multi-node scheduler.

### P2: Event and session migration

Session events and projections are durable, but the legacy message materialization table and compatibility APIs remain. Fork, summary, and search should eventually use pure event replay with projection rebuild checkpoints.

### P2: Network and secret operations

MCP endpoint syntax and private-address checks are present, but DNS rebinding protection, credential rotation/KMS integration, and structured security audit events remain.
