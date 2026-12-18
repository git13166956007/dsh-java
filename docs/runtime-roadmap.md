# 运行时能力路线图

**简体中文** | [English](runtime-roadmap.en.md)

更新日期：2026-12-18。本文是能力清单和路线图，不代表生产环境已通过验收。当前限制见[内核审计](kernel-audit.md)和[聊天恢复](chat-resume-without-event-stream.md)。

## 当前状态

| 领域 | 当前实现 | 仍需完善 |
| --- | --- | --- |
| 工具 | 进程内 `ToolRegistry`、本地 `time_now`、持久化调试工具和管理 API；工作区配置可持久化和切换，支持文件工具、按工作区配置允许命令的 `workspace_exec`、可选 Docker 隔离、审批、审计和白名单 | 更丰富的权限策略和受控重载 |
| MCP | Java SDK 客户端，支持 stdio/SSE/Streamable HTTP；持久化配置、加密凭据、启动退避重连、工具调用、资源与 Prompt 检查、持久化资源订阅及更新、生命周期 API、服务级审批、健康记录和工具注册同步 | 更详细的传输诊断 |
| Skills | 文件系统 `skills/<name>/SKILL.md`、带版本的 front matter、资源索引、持久化启停状态、系统提示词注入及受控安装/更新/删除 API | 远程包仓库与签名验证 |
| 模型 | 持久化配置和激活选择、内置及插件 Provider 路由、加密 API Key、代理和请求参数、能力标记、上下文预算、扩展 JSON、输入输出 Token 价格、连通性测试、策略驱动的备用模型、健康计数和用量成本统计 | 各 Provider 的精确 tokenizer |
| Agent 模式 | 持久化的 chat、planning、execution 配置；独立模型、提示词和轮次预算；虚拟工具委派及审批传递；自适应计划流式返回规划和推理事件并保留步骤重试预算 | 更丰富的委派策略 |
| 子 Agent | 持久化子 Agent 配置和可继续会话，支持独立模型/模式/提示词、工具和 Skill 白名单、优先级、成本权重、能力标签和并发限制；计划及主 Agent 可分派任务；API 可启动、查询、订阅和取消；异步 Run 支持重启恢复且不保存请求 API Key；候选评分考虑价格、健康和负载 | 学习型路由及跨进程分布式配额 |
| 计划 | 持久化 Plan/PlanStep 状态、审批、生成或手动指定依赖、按依赖异步执行、并行上限、重试、取消、父子 Run ID 及中断步骤重启后重新入队 | 更丰富的依赖策略 |
| 上下文 | 会话 ID、含工具调用和结果的持久化消息、列表/重命名/删除/搜索/分叉/回放、消息与 Token 预算、近期优先裁剪、滚动摘要、Provider tokenizer 接口、动态 ContextProvider、优先级与预算收集、故障隔离及查看/压缩 API | 各 Provider 的精确 tokenizer |
| 记忆 | MariaDB/内存显式记忆、命名空间隔离、关键词检索、会话上下文注入及可选模型提取、验证和去重 | 用户/工作区命名空间、遗忘/更新规则和语义检索 |
| 安全 | API Key 与签名 OIDC JWT 认证、用户组到角色映射、登录限速、租户上下文及部分按租户过滤的存储、结构化审计、工具审计、可选 Docker 命令隔离和只读挂载、AWS Secrets Manager 主密钥托管与轮换、旧版 v1 解密、Host 白名单、角色工具授权；存在受管凭据时禁用匿名管理员兜底；AgentLoop 执行配置权限和审批；模型及 MCP 凭据加密保存，敏感 MCP 查询参数与公开元数据分离 | 端到端租户隔离验收及统一授权管理界面 |
| 运维 | 健康检查、持久化 Run ID、父子运行树、审计事件、前后端 GitHub Actions CI、MariaDB schema 初始化及记忆面板 | 生产监控、指标覆盖、告警、超时和失败回放 |

## 交付优先级

1. **持久化基础**：MariaDB schema 初始化、会话和消息存储、Run ID。
2. **上下文服务**：从持久化消息构建模型输入，支持 Token/轮次预算和压缩接口。
3. **MCP 管理**：将远程工具同步到统一 `ToolRegistry`，提供连接、刷新、断开；HTTP 端点密钥与公开端点分开保存，仅在连接时恢复。
4. **工具管理**：提供注册表元数据与启停状态，并对有破坏性的工具使用审批策略。
5. **记忆服务**：验证显式持久化记忆与现有关键词检索，按需评估向量嵌入。
6. **Agent 编排**：持久化 Agent 配置和模式，并提供计划/步骤状态、审批和执行 API。

有启用的 execution 子 Agent 时，主 Agent 可调用 `delegate_to_subagent`。调用作为普通工具事件记录；启用 Run 持久化时会创建子 Run，并校验父子深度预算。子工具需要审批时，父委派暂停，审批后子任务继续并返回主 Agent。子 Agent API 也支持独立后台任务或可继续会话、事件订阅和取消进程内模型调用。持久化异步子 Agent Run 和中断计划步骤具有重启恢复路径，请求 API Key 不写入恢复数据。普通聊天 Run 在进程重启后标记为中断；当前聊天恢复要求单实例。

## 数据库开发

本地 MariaDB 独立于应用启动，数据目录挂载为：

```text
../venus/mariadb/aster-studio/data
```

启动：

```bash
docker compose up -d mariadb
docker compose ps
```

全新数据目录首次启动时，Compose 执行 `docker/mariadb/init/001_schema.sql`；应用启动时 MariaDB Store 也会建表并检查部分字段。不使用 Flyway，不自动重命名旧表。不要将模型 Key 等凭据写进 SQL 文件。

MCP 管理接口包括 `GET/POST/PATCH/DELETE /api/v1/mcp/servers`，以及 `POST /api/v1/mcp/servers/{id}/connect`、`/refresh` 和 `/disconnect`。服务断开或删除后，其已连接工具会从注册表移除。
