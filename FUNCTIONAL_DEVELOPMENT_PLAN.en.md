# Aster Studio functional development and completion roadmap

[简体中文](FUNCTIONAL_DEVELOPMENT_PLAN.md) | **English**

> Updated: December 18, 2026
> Scope: the `dev` branch and current workspace. Implementation status follows code and verification evidence.
> Goal: Java Agent Runtime 1.0 for enterprise SaaS and private deployments.
> This update uses local code and build results; the upstream DeepSeek Harness was not rechecked, so historical comparisons are not current conclusions.

## 1. Current assessment

The project has core paths for agents, models, tools, MCP, Skills, conversations, plans, and sub-agents, with additional event and run consistency work, a React console, and foundations for enterprise capabilities. The current priority is **proving that existing capabilities are reliable in security, failure recovery, and real use**.

Code presence is not production acceptance. Instead of an unsupported completion percentage, status should be maintained using code, tests, and acceptance evidence:

- **Implemented:** implementation and integration points exist; coverage and production quality need verification.
- **Partially implemented:** components or flows exist, but integration, persistence, boundaries, or acceptance have gaps.
- **Awaiting acceptance:** implementation or historical tests exist, but complete reproducible acceptance evidence is missing.
- **Not implemented:** no complete usable implementation has been found, or scope needs confirmation.

## 2. Engineering baseline

- Java 17, Gradle, Spring Boot 4, and MariaDB; `frontend-react` uses React, TypeScript, and Vite.
- On December 18, 2026, `cd frontend-react && npm run build` passed. Vite reported chunks larger than 500 kB; evaluate on-demand loading.
- On December 18, 2026, the complete backend test suite passed using Java 17 and an isolated temporary MariaDB database: 275 tests, none skipped. An empty-database startup initialized 27 tables.
- `.github/workflows/ci.yml` is tracked and its frontend job uses `frontend-react`. It runs on pushes to `main` and on pull requests, not necessarily on every push to `dev`; remote results require separate verification.
- Database integration tests can default to the local `aster` database. Use an isolated database and test key before running the full suite. The temporary database used above was removed.
- Compose initialization SQL and Store initialization code maintain the MariaDB schema. Flyway is not used and old table names are not automatically migrated.

## 3. Capability status and gaps

| Area | Status | Evidence | Next steps and acceptance focus |
| --- | --- | --- | --- |
| Runtime plugins | Partial | Scope, dynamic installation/removal, service leases, and tests | Verify dynamic references, dependency/version constraints, failure rollback, and concurrent replacement end to end. |
| EventBus / runs | Partial | Event schemas, journal, cursors, atomic run-state transitions, and idempotent event tests | Verify persistence, notifications, retries, and consistency under concurrent failures; define event version and recovery contracts. |
| Sessions / context | Partial | SessionEvents, projections, pagination, idempotent writes, and `ProjectionCheckpoint` | Inventory read/write paths; establish checkpoint integration and verify projection rebuild rather than assuming it from class existence. |
| Agent loop / model | Partial | Multi-turn tools, streaming, approvals, cancellation, routing, fallback, health, and usage | Align Turn/Step/Attempt and recovery semantics; test model-visible history, partial tool execution, cancellation, and approval across restarts. |
| Tools / sandbox / MCP | Partial | Search, patch, Git, shell, fetch, and LSP tool classes; optional Docker sandbox; MCP endpoint policies, encrypted keys, and reconnect | Check actual integration and permissions; test filesystem/network boundaries, egress, DNS rebinding, key rotation, and side effects. |
| Authentication / tenants / audit | Partial | API keys, OIDC JWT, `TenantContext`, tenant filtering in parts of persistence, audit and policy code | Verify isolation and authorization across resources, caches, async tasks, events, and APIs; member management, quotas, and production configuration need acceptance. |
| Multi-agent / plans / teams | Partial | Sub-agents, plan execution/recovery, Team/task board/Mailbox code and pages | `TeamManager` currently stores teams, task boards, and mailboxes in memory; add persistence, tenant isolation, recovery, and end-to-end collaboration. |
| Distributed runs | Partial | `DistributedRunStore`, leases, and recovery coordinator code | Verify production wiring and ownership semantics, multi-node renewal, takeover, fencing, and tool idempotency; class existence is not proof of readiness. |
| API / SDK / observability | Partial | OpenAPI configuration, Java SDK, metrics, tracing, and structured logging code | Verify exposed API contracts, SDK coverage, metric correlation, redaction, alerting, and operational runbooks. |
| React console | Partial | Separate pages and components; current workspace build passes | Test real backend interactions, stream recovery, approval, error states, accessibility, end-to-end flows, and initial bundle size. |
| Testing / release | Awaiting acceptance | Unit and MariaDB integration tests, schema initialization, and tracked CI configuration | Make isolated test databases repeatable in CI, verify remote runs, and add security, concurrency, failure, and E2E tests. |

## 4. Priorities and tasks

### P0: Establish a trustworthy baseline and security boundaries

1. **Isolated tests and CI:** use an isolated database/schema and fixed test key for integration tests; make execution and cleanup repeatable. Verify remote backend and frontend CI results and add secret scanning and dependency checks as needed.
2. **Tenant isolation and authentication defaults:** inventory APIs, database queries, caches, runs/plans, MCP, teams, async tasks, and event subscriptions. Use two tenants to verify that reads, writes, deletes, and subscriptions do not cross boundaries. Disable or explicitly restrict unsafe development defaults.
3. **Persistence and recovery:** map transaction boundaries for SessionEvents, projections, run state, and event notifications. Cover duplicate requests, process interruption, concurrent writes, approval recovery, and SSE reconnection; document rebuild and migration options.
4. **Execution and key boundaries:** verify Docker sandboxing, filesystem mounts, and network limits; inspect MCP/fetch egress and sensitive-data redaction; exercise key versions, rotation, and old ciphertext reads.

### P1: Complete runtime and product workflows

5. **Agent execution semantics:** define Turn, Step, Attempt, cancellation, and recovery contracts; freeze model inputs, record tool results and side effects, and test failures and retries.
6. **Session event lifecycle:** establish the source of truth for conversation reads/writes, search, fork, summaries, and context; add checkpoints and rebuilds where needed and compare results. Migration of old data is not required during development.
7. **Plugin and tool governance:** complete dynamic service references, version/dependency checks, replacement rollback, consistent authorization, errors, output limits, and sandbox verification.
8. **Teams and plans:** add persistence, task/message recovery, member authorization, plan versions and change approval; complete planning, delegation, failure handling, and result aggregation.
9. **Multi-node scheduling:** define lease, heartbeat, fencing, takeover, and idempotency responsibilities and verify using real multi-node fault injection before claiming safe horizontal scaling.
10. **React experience:** verify real state for conversations, runs, plans, approvals, tools, and configuration; add reconnection, empty/error states, accessibility, E2E coverage, and initial bundle optimization.

### P2: Ecosystem and delivery

11. Establish stable REST/SSE, OpenAPI, and Java SDK version policies; add webhooks and ACP as required.
12. Improve Skills/plugin distribution, versions, signatures, and enterprise registries; develop knowledge bases and semantic memory according to permission requirements.
13. Establish SLOs, alerts, cost dashboards, backup/recovery, upgrade and incident runbooks; run a real pilot.

## 5. Milestones and acceptance

Milestones may run in parallel, but P0 acceptance should precede production pilots. Re-estimate staffing and schedule from test evidence.

| Milestone | Deliverable | Acceptance criteria |
| --- | --- | --- |
| M0 Repeatable baseline | Isolated test environment, working CI, current architecture and API baseline | Full backend, MariaDB integration, and React builds pass twice in a clean environment; record skips and align CI/local paths and commands. |
| M1 Security and isolation | Authentication/authorization, tenant boundaries, tool/network/key checks | Critical cross-tenant read, write, and subscription tests pass; high-risk tools are controlled and secrets do not appear in logs or responses. |
| M2 Session and agent reliability | Session projection/rebuild, execution states, and recovery contracts | Rebuilt sessions, summaries, and context match expectations; cancellation, approval, restart, and concurrency tests do not lose or duplicate committed facts. |
| M3 Plugins and tools | Service replacement, tool protocols, controlled execution | Concurrent-run plugin replacement and failure rollback pass; analyze, edit, and test inside an isolated workspace with verified permissions. |
| M4 Plans and multi-agent | Plan versions, team persistence, collaboration recovery | Approved plans dispatch tasks in parallel; tasks and messages recover after restart; failures and results have traceable evidence. |
| M5 Distributed operations | Multi-node lease/takeover, metrics, and runbooks | Two-node fault injection validates takeover and side effects; runs, errors, and cost are diagnosable; backup and recovery are exercised. |
| M6 Product readiness | Console, API/SDK, deployment and upgrade docs | An enterprise pilot completes setup, integration, runs, approval, audit, and upgrade; P0 is closed and P1 has explicit release decisions. |

## 6. Suggested next four weeks

The following is relative ordering, not a delivery commitment. Adjust each week using resources and prior verification results.

1. **Week 1:** make isolated MariaDB, test keys, and verification commands repeatable; verify remote CI and record full results, skips, and failures.
2. **Week 2:** inventory tenant and authentication data flows, prioritizing APIs, caches, async jobs, and teams; add cross-tenant tests and fix findings.
3. **Week 3:** map SessionEvent, projection, and run read/write and transaction boundaries; verify rebuild, duplicate events, reconnection, and approval recovery.
4. **Week 4:** check tool sandboxes, MCP egress, and key rotation; add an end-to-end React-to-backend chat, approval, and recovery test and refine milestones from results.

## 7. Release gates and maintenance

- Record code locations, commands, environment, results, and uncovered boundaries for each status change; implementation is not acceptance.
- Check initialization SQL and Store schema code together for database changes; document compatibility, data handling, and rollback. Integration tests must not rely on development data.
- Run changes must cover concurrency, cancellation, failure, recovery, and idempotency; security changes must cover authentication, authorization, tenant boundaries, and secret leakage.
- Accept frontend features against real backend state and end-to-end behavior; a successful build is not an interaction test.
- Before production, perform security, migration, performance, fault-injection, and backup/recovery testing and close P0; estimate time and staffing from M0 results.
- Prefer current code, tests, [README](README.en.md), [architecture](docs/architecture.en.md), and this plan as evidence. Record date and commit SHA for any upstream comparison.
