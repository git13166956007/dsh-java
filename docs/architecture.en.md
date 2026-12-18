# Architecture

[简体中文](architecture.md) | **English**

This document describes current implementation boundaries. For configuration and APIs, see the [runtime reference](runtime-reference.en.md).

## Components

```mermaid
flowchart LR
    UI["React / Vite UI"] -->|"HTTP / SSE"| API["Spring Boot API"]
    API --> Runtime["AsterRuntime plugin host"]
    API --> Agent["AgentLoop orchestration"]
    Runtime --> Scope["Scope / plugins / event bus"]
    Agent --> Model["Models"]
    Agent --> Tools["Tools / MCP / Skills"]
    Agent --> Context["Sessions / context / memory"]
    Agent --> Runs["Runs / approvals / plans / sub-agents"]
    Context --> Store[("MariaDB / in-memory stores")]
    Runs --> Store
```

`AsterRuntime` hosts plugins, which use `Scope` to manage services, event subscriptions, and cleanup. `AgentLoop` orchestrates model and tool calls and approvals; Spring Boot assembles services and exposes HTTP / SSE APIs. The frontend presents conversations, settings, and run details.

The runtime provides a `RuntimeServices` bridge for dynamic service lookup, but long-lived Spring components currently retain constructor-injected references. Its existence does not mean that live replacement works for every component.

## Session and run data

| Data | Responsibility |
| --- | --- |
| `aster_conversation`, `aster_session_event` | Conversation metadata and ordered session events; model history is projected from session events. |
| `aster_chat_turn`, `aster_run` | Client request identifiers, associated runs, run status, and results. |
| `aster_run_display_item`, `aster_run_content_block` | Display content such as reasoning, text, and tools; not an agent execution continuation. |
| `aster_agent_continuation` | Context needed to continue after tool approval. |
| `aster_event_journal` | Other runtime events; excludes individual model streaming text deltas. |

```mermaid
flowchart LR
    Request["User request"] --> Turn["aster_chat_turn<br/>request ID"]
    Request --> Session["aster_conversation<br/>aster_session_event"]
    Turn --> Run["aster_run<br/>status and result"]
    Run --> Display["aster_run_display_item<br/>display steps"]
    Display --> Blocks["aster_run_content_block<br/>streamed text blocks"]
    Run --> Continuation["aster_agent_continuation<br/>approval continuation"]
    Session --> Context["Model context"]
    Display --> History["History display"]
    Blocks --> History
```

Arrows indicate relationships or uses, not that records are created in one transaction.

Related session event and conversation metadata writes use database transactions. Chat turn, user message, and run creation are not yet in one transaction. Deleting a conversation appends a deletion event and hides it logically; event data is not immediately removed physically.

SSE deltas for active runs are kept in a bounded in-process buffer; display text is periodically persisted in blocks. See [chat persistence and recovery](chat-resume-without-event-stream.en.md) for disconnection, restart, and write boundaries. The current recovery flow is designed for a single instance.

## Database initialization

Docker Compose executes `docker/mariadb/init/001_schema.sql` on the first startup with a new data directory. MariaDB Store classes also create tables and check some columns as needed. The project no longer uses Flyway and does not automatically rename old tables. Check both the initialization SQL and Store implementations when changing the schema.

## Security and boundaries

Default settings target local development. The project provides API keys, optional OIDC, tenant context, auditing, and tool approval components, but full multi-user isolation and multi-instance failover have not passed end-to-end acceptance. Keep the master key available across restarts and deployments to protect saved model and MCP credentials.

The Java root package is `io.github.git13166956007.aster`. See the [kernel audit](kernel-audit.en.md) for remaining risks and verification status.
