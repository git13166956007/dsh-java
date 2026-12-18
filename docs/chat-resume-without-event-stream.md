# 聊天内容持久化与断线恢复

**简体中文** | [English](chat-resume-without-event-stream.en.md)

当前项目处于开发阶段，不迁移旧聊天数据。数据库不再保存原始 SSE 片段；当前实现不使用旧版 `aster_run_stream_chunk`，也不提供旧数据迁移。`aster_event_journal` 仍用于其他运行事件，但 `agent.model.delta` 只经过事件处理器，不写入该日志；请求、响应和工具结果等其他事件仍可能包含较大的内容。

## 数据分工

- `aster_chat_turn` 记录客户端请求和对应 Run；`aster_run` 保存运行状态和最终结果。
- `aster_session_event` 保存正式会话消息，用于模型上下文。`aster_agent_continuation` 保存等待审批后继续执行所需的上下文。
- `aster_run_display_item` 保存有顺序的展示项，包括推理、文本、工具调用和结果、审批及状态；展示记录不能反向驱动工具或 Agent 执行。
- 流式推理和正文的内容保存在 `aster_run_content_block`，每块最多 16 KiB UTF-8；写满的块不再改变。已有正式会话消息、Run 输出和展示记录之间可能存在内容重复，需要在容量评估中计入。

每个展示项具有 Run 内递增序号，工具调用和结果使用 `toolCallId` 关联。流式文本实时发送，独立定时任务约每秒更新当前块；文本类别切换、模型调用结束、审批、完成、失败或取消时立即保存。对同一块的重复写入是更新，而不是逐 token 新增记录。

## 重连与故障

```mermaid
sequenceDiagram
    participant Browser as 浏览器
    participant Server as 应用进程
    participant DB as MariaDB

    Browser->>Server: 发起聊天
    loop 模型持续输出
        Server-->>Browser: SSE 增量
        Note over Server: 活跃文本及有界增量保存在内存
        Server->>DB: 约每秒保存变更的内容块
    end
    Note over Browser,Server: 网络断开，应用进程仍在运行
    Browser->>Server: 重新订阅 Run
    Server-->>Browser: run_snapshot 当前状态
    Server-->>Browser: 后续 run_event 增量
    Note over Server,DB: 若应用进程崩溃并重启
    Server->>DB: 将未完成的普通聊天标记为中断
    Browser->>Server: 刷新并读取历史
    Server->>DB: 读取最后成功保存的内容
    Server-->>Browser: 展示已保存内容及中断状态
```

单实例服务对活跃 Run 维护当前未落盘文本和有界内存增量缓冲。订阅与获取当前状态在同一锁内完成；连接先接收 `run_snapshot`，然后接收版本更大的 `run_event`。缓冲超限时发送 `reset`，聊天页面重新连接并获取当前状态。服务每 10 秒发送心跳，客户端在 30 秒未收到数据时重新连接。

浏览器断线而服务仍运行时，可从服务端内存恢复最新状态；进程崩溃后，启动时将未完成的普通聊天标记为中断，从数据库恢复最后一次成功保存的文本。正常情况下可能丢失最近约一秒已显示的内容；数据库写入异常、长时间阻塞或存储故障时无法保证一秒上限。不会自动从供应商原 token 继续生成，也不会因为重连重复执行工具。

## 限制

- 仅支持单实例；不应将本地通知和缓存当作跨实例同步方案。
- `aster_chat_turn`、用户消息和 Run 的创建尚未处于同一数据库事务。
- 单个运行的完整活跃文本仍驻留内存；大推理、工具输出的容量限制、敏感信息处理和保留期尚需单独设计。
- 应用和数据库的崩溃恢复不等于断电安全；实际保障取决于数据库及存储落盘配置。
- 新旧协议的数据和旧历史不兼容；应使用新聊天流程生成测试数据。
