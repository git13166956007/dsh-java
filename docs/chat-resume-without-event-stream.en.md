# Chat persistence and reconnection

[简体中文](chat-resume-without-event-stream.md) | **English**

The project is in development and does not migrate old chat data. The database no longer stores raw SSE chunks; the current implementation does not use the old `aster_run_stream_chunk` table or provide old-data migration. `aster_event_journal` still stores other runtime events, but `agent.model.delta` passes through event handlers without being journaled. Other events, including requests, responses, and tool results, may still contain large payloads.

## Data ownership

- `aster_chat_turn` records client requests and their runs; `aster_run` stores run status and final results.
- `aster_session_event` stores formal session messages used for model context. `aster_agent_continuation` stores context needed to continue after approval.
- `aster_run_display_item` stores ordered display items, including reasoning, text, tool calls and results, approvals, and status. Display records cannot drive tool or agent execution.
- Streaming reasoning and response text are stored in `aster_run_content_block`, with each block limited to 16 KiB of UTF-8. Full blocks no longer change. Session messages, run output, and display records can duplicate content and must all be included in capacity estimates.

Each display item has an increasing sequence within its run; tool calls and results are linked by `toolCallId`. Text streams immediately while a scheduled task updates the current block about once per second. A change in text type, model-call completion, approval, completion, failure, or cancellation triggers an immediate save. Repeated writes update the same block rather than inserting one record per token.

## Reconnection and failure

```mermaid
sequenceDiagram
    participant Browser as Browser
    participant Server as Application process
    participant DB as MariaDB

    Browser->>Server: Start chat
    loop Model output
        Server-->>Browser: SSE deltas
        Note over Server: Active text and bounded deltas remain in memory
        Server->>DB: Save changed blocks about once per second
    end
    Note over Browser,Server: Network disconnects while process remains alive
    Browser->>Server: Resubscribe to run
    Server-->>Browser: run_snapshot with current state
    Server-->>Browser: Subsequent run_event deltas
    Note over Server,DB: If the process crashes and restarts
    Server->>DB: Mark unfinished ordinary chats as interrupted
    Browser->>Server: Refresh and read history
    Server->>DB: Read last successfully saved content
    Server-->>Browser: Show saved content and interruption status
```

A single-instance server maintains unflushed text and a bounded in-memory delta buffer for active runs. Subscription and snapshot capture use the same lock: the client receives a `run_snapshot`, followed by newer `run_event` frames. When the buffer overflows, the server sends `reset` and the chat page reconnects for current state. The server sends a heartbeat every 10 seconds; the client reconnects after 30 seconds without data.

When only the browser disconnects, the still-running server can restore its latest in-memory state. After a process crash, startup marks unfinished ordinary chats as interrupted and restores the last successfully saved text. Normally, roughly one second of already displayed content can be lost; failed or blocked database writes or storage failures can increase that window. Generation does not resume from the provider's original token, and reconnection does not repeat tool execution.

## Limitations

- Only one application instance is supported for this flow; local notifications and caches are not cross-instance synchronization.
- `aster_chat_turn`, user message, and run creation do not share a database transaction.
- A run's full active text remains in memory. Limits for large reasoning and tool outputs, sensitive data handling, and retention still need design.
- Crash recovery does not guarantee power-loss durability; this depends on database and storage sync settings.
- Old protocol data and history are incompatible; generate test data with the new chat flow.
