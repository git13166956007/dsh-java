# dsh-java

Java 版 DeepSeek Harness 的最小运行时内核。

当前版本是 Java 17 + Gradle + Spring Boot 的正式工程骨架，先实现可复用的运行时基础语义：

- 插件生命周期、JAR 自动发现与 `ServiceLoader` 加载
- 服务注册、事件总线、可回收副作用
- append-only `SessionEvent` 会话事实流与 MariaDB/内存投影
- 本地工具与模型适配接口
- Java 17、Gradle、Spring Boot 4
- Spring Boot 宿主 API：`GET /api/v1/health`
- 最小 Agent Loop：`POST /api/v1/chat`
- 流式 Agent 调试：`POST /api/v1/chat/stream`，支持 Markdown 输出和工具追踪

项目结构说明见 [`docs/architecture.md`](docs/architecture.md)。

插件放在项目根目录 `plugins/`（或通过 `DSH_PLUGINS_DIR` 指定目录）。每个 JAR 通过 `META-INF/services/io.github.git13166956007.dsh.plugin.DshPlugin` 声明一个或多个插件实现；插件可以通过 `DshServices` 获取工具、模型、MCP、Skills、Agent、子 Agent、上下文、记忆和运行追踪服务，并使用 `PluginContext.effect` 注册清理动作。每个插件拥有独立 `Scope`，服务和事件注册会随插件卸载自动释放；`AgentLoop` 执行时创建子 Scope，并从 Scope 解析可替换的模型、工具、上下文、记忆和运行服务。启动时会自动加载，运行中可调用 `POST /api/v1/plugins/load` 扫描同一目录；`GET /api/v1/plugins` 和健康接口会返回已加载的插件 ID。

Runtime 扩展点使用类型安全的 `EventKey<T>`、waterfall `next()` 和 `EventOutcome`。Agent 生命周期提供模型请求/响应、流式 delta、工具调用/结果和运行状态事件；插件可以在这些节点重写 payload 或拒绝执行。`RuntimeProfile` 与 `ProfilePatch` 绑定到 Scope，承载模型、Prompt、工具/Skill 白名单和权限声明；HTTP 调试请求也可通过 `AgentExecutionOptions` 传入临时 Profile Patch。

MCP 持久化 Server 在启动恢复失败或工具调用断线后会自动指数退避重连。可以通过 `DSH_MCP_RECONNECT_INITIAL_DELAY_MS`、`DSH_MCP_RECONNECT_MAX_DELAY_MS` 和 `DSH_MCP_RECONNECT_MAX_ATTEMPTS` 调整重连策略。

## 快速运行

```bash
docker compose up -d mariadb
./gradlew test
./gradlew bootRun
```

启动后访问 `http://localhost:18080/api/v1/health`。也可以通过 `SERVER_PORT` 或 `--server.port` 修改端口。

启动 Vue 调试前端：

```bash
cd frontend
npm install
VITE_API_TARGET=http://localhost:18080 npm run dev
```

打开 `http://localhost:5173`。前端开发服务器会把 `/api` 请求代理到 Spring Boot。

启动本地 MariaDB：

```bash
docker compose up -d mariadb
docker compose ps
```

数据库数据挂载到项目旁的 `../venus/mariadb/dsh-java/data`，不会进入 Git。MariaDB 用于持久化会话、上下文、工具、MCP、模型、Agent 和记忆配置；应用默认开启持久化。若暂时不需要数据库，可显式设置 `DSH_PERSISTENCE_ENABLED=false`，此时配置只保存在内存中，重启后会丢失。

配置 DeepSeek API Key 后运行智能体：

```bash
export DEEPSEEK_API_KEY=your-api-key
# 如果本机通过代理访问外网：
export DEEPSEEK_PROXY_HOST=127.0.0.1
export DEEPSEEK_PROXY_PORT=7897
./gradlew bootRun
```

项目不会把 API Key 写入配置文件。提交前的 secret scan 已启用，`.env` 文件默认被 Git 忽略。

CI 在 GitHub Actions 中运行：后端作业会启动一次性 MariaDB、执行全量测试并上传测试报告；前端作业执行 `npm ci` 和生产构建。提交或 Pull Request 都会触发。

调用：

```bash
curl -X POST http://localhost:18080/api/v1/chat \
  -H 'Content-Type: application/json' \
  -d '{"message":"现在几点？"}'
```

工具审批模式通过聊天请求的 `permissionMode` 传入，也可以在 Vue 调试台顶部切换；前端会记住最近一次选择：

- `REQUEST_APPROVAL`：按工具审批配置和风险识别结果暂停，适合默认安全模式。
- `RISKY_ONLY`：只对 MCP、文件、网络、进程以及带有高风险参数的工具暂停。
- `FULL_ACCESS`：不再逐次确认；企业运行时仍保留工具白名单、`DENY` 权限策略、启用状态和参数校验。

例如：`{"message":"请查询天气", "permissionMode":"RISKY_ONLY"}`。未传该字段时默认为 `REQUEST_APPROVAL`；审批暂停后，已有的 Run approval 接口和流式 `approval_required` 事件保持不变。

流式调用：

```bash
curl -N -X POST http://localhost:18080/api/v1/chat/stream \
  -H 'Content-Type: application/json' \
  -d '{"message":"请调用 time_now 工具，然后用 Markdown 告诉我当前时间。"}'
```

显式启用 MariaDB 持久化（默认已开启）：

```bash
export DSH_PERSISTENCE_ENABLED=true
./gradlew bootRun
```

模型配置也使用同一个持久化开关。启用后，模型 Profile 会保存到 `dsh_model_profile`，应用重启后仍然可用；列表接口只返回 `apiKeyConfigured`，不会回显 API Key：

```bash
export DSH_PERSISTENCE_ENABLED=true
```

模型管理接口为 `GET/POST/PATCH/DELETE /api/v1/models`、`GET /api/v1/models/providers`，以及 `POST /api/v1/models/{id}/activate`、`POST /api/v1/models/{id}/test`、`GET /api/v1/models/{id}/health` 和 `GET /api/v1/models/{id}/usage`。兼容 OpenAI 的 Provider 还支持 `POST /api/v1/models/catalog`，提交临时的 `provider`、`baseUrl`、代理和 API Key 配置即可读取 `/models` 目录；已保存 Profile 可用 `POST /api/v1/models/{id}/catalog` 查询。目录请求不会持久化 API Key，前端可点击目录项回填模型名。Profile 持久化 `provider`、`baseUrl`、`model`、`proxyHost`、`proxyPort`、`enabled`、`active`、`fallbackModelId`、`failoverPolicy`、工具调用/流式/Vision 能力、`contextWindow`、`temperature`、`topP`、`maxTokens`、频率惩罚、存在惩罚、请求超时、Provider 扩展参数 `requestOptionsJson`，以及每百万输入/输出 Token 的价格 `inputPricePerMillionTokens`、`outputPricePerMillionTokens`。Fallback 策略支持 `any_failure`、`transient_failure` 和 `disabled`；模型路由会持久化成功次数、失败次数、最近延迟、最近成功时间和最近错误。普通请求会沿备用模型链重试，流式请求在尚未输出任何 token 时才会切换，避免重复内容。备用模型不能形成环，也不能删除仍被引用的模型。扩展参数必须是 JSON 对象，不能覆盖 `model`、`messages`、`stream`、`tools`、`tool_choice` 或已单独配置的采样参数；可用于配置 `reasoning_effort`、`response_format`、`stop` 等 Provider-specific 字段。Provider 返回的 Token usage 会累计到 `dsh_model_usage`；如果流式或兼容 Provider 没有返回 usage，则使用当前 tokenizer 估算，并按已配置价格累计估算费用。Provider 还可以提供 tokenizer，聊天上下文会按所选模型的 tokenizer 计算预算。聊天请求可以传 `modelId` 选择模型；不传时使用当前 active 模型。页面中的 DEBUG API KEY 仍然只对当前请求生效，并优先于 Profile 中保存的 Key；管理 API 的 `apiKey: null` 可以显式清除已保存的 Key。内置 Provider 为 `deepseek`、`openai` 和 `openai_compatible`；插件可从 `DshServices.MODELS` 取得 `ModelRegistry` 并注册自定义 `ModelProvider`。插件也可以通过 `DshServices.CONTEXT` 注册动态 `ContextProvider`，Provider 按优先级收集并受 `DSH_CONTEXT_MAX_PROVIDER_TOKENS` 限制，失败不会阻断聊天；`GET /api/v1/context/providers` 可查看已注册 Provider。
聊天历史还会保存 assistant 的 `tool_calls`、工具结果和 reasoning，恢复上下文时会按 OpenAI/DeepSeek 消息格式重新发送完整工具调用链。

聊天请求可选传 `reasoningEffort`（`none`、`minimal`、`low`、`medium`、`high`、`xhigh` 或 `max`）覆盖本次运行的模型推理强度；省略时沿用模型配置。所选值会贯穿工具调用及审批恢复，不修改模型 Profile。不同模型支持的值不同，须按供应商要求选择；DeepSeek 的 `none` 会关闭 thinking，其余档位会启用 thinking 并传入 `reasoning_effort`。

聊天中的会话待办会按待办、进行中和已完成显示；Agent 可通过 `todo_add`、`todo_start`、`todo_done` 更新状态，并通过 `todo_list` 查询。`GET /api/v1/conversations/{id}/todos` 返回当前会话的列表，`PATCH /api/v1/conversations/{id}/todos/{todoId}` 可用 `status` 设置 `pending`、`in_progress` 或 `completed`；旧的 `done` 布尔参数仍可使用。

启用 MariaDB 时需要保持 `DSH_SECRET_KEY` 不变。模型 API Key 和 MCP 凭证会使用 AES-GCM 封装后保存，接口不会回显原始密钥。IDEA 本地启动时，如果没有设置 `DSH_SECRET_KEY`，应用会读取项目根目录下被 Git 忽略的 `.dsh-secret-key`；生产环境建议显式设置 `DSH_SECRET_KEY` 或 `DSH_SECRET_KEY_FILE`，主密钥不会写入 Git。

数据库 schema 由 Flyway 管理。现有表结构通过 `V1__baseline.sql` 作为版本 1 基线记录；`spring.flyway.baseline-on-migrate` 会在已有数据库首次迁移时补写基线历史，新开发库或空库也能直接工作。后续结构变更应新增 `V2__...sql` 等版本化脚本，不要再修改基线 SQL。Flyway 可通过 `DSH_FLYWAY_ENABLED=false` 临时关闭。

轮换主密钥时，将 `DSH_SECRET_KEY` 设置为新密钥，同时通过 `DSH_PREVIOUS_SECRET_KEY` 提供旧密钥；应用会用新密钥加密后续写入，并能继续读取旧密文。已保存的数据不会自动重写，只有下一次更新对应记录时才会改用新密钥。确认没有遗留旧密文后，可以移除旧密钥。注意：早期 `enc:v1:` 密文仍使用同一主密钥可读；一旦主密钥变更且没有提供旧密钥，这些记录将无法解密。

生产环境也可以把主密钥托管到 AWS Secrets Manager。设置 `DSH_KMS_ENABLED=true`、`DSH_KMS_CURRENT_SECRET_ID` 和 `DSH_KMS_REGION` 后，应用会在初始化加密存储时通过 AWS 标准 credential chain 和 IAM 权限调用 `GetSecretValue`。Secret 值可以是原始字符串，也可以是 JSON 对象并用 `DSH_KMS_CURRENT_SECRET_FIELD` 指定字段；密钥轮换时把旧 Secret 配到 `DSH_KMS_PREVIOUS_SECRET_ID`。使用 KMS 时不需要再设置普通主密钥环境变量。

标准 OIDC Bearer JWT 也可用于认证。设置 `DSH_OIDC_ENABLED=true`、`DSH_OIDC_DISCOVERY_URL`、`DSH_OIDC_ISSUER` 和 `DSH_OIDC_AUDIENCE` 后，应用会从 HTTPS discovery 元数据获取 JWKS，校验 RS256 签名、issuer、audience、`exp` 和 `nbf`，再把 `sub`、租户 claim 和角色 claim 映射到运行时 Principal；API Key 认证和失败限速保持不变。Bearer 值包含两个点号时优先尝试 OIDC，未命中后仍会进入 API Key 认证。

如果 IdP 提供的是用户组而不是运行时角色，可通过 `DSH_OIDC_GROUP_ROLES` 配置映射，格式为 `group=role1,role2`，多组用分号分隔，例如 `platform-admins=admin;runtime-operators=operator`。映射后的角色会与原始 role claim 合并，并直接参与 `DSH_AUTHORIZATION_ROLE_TOOL_BINDINGS` 工具授权。

入站 HTTP 会先校验 `Host` 头，默认只允许 `localhost`、`127.0.0.1` 和 `[::1]`，命中允许列表后才进入认证和业务处理，可减少 DNS rebinding 和公网误暴露风险。部署在正式域名时，通过 `DSH_SECURITY_ALLOWED_HOSTS` 设置主机名列表，端口不需要写入；将该值设为空字符串可关闭校验，仅建议用于临时本地调试。

工具权限支持运行时角色绑定。`DSH_AUTHORIZATION_ROLE_TOOL_BINDINGS` 使用 `role:tool-name:effect` 格式，多个绑定用分号分隔，effect 可以是 `allow`、`deny`、`require_approval`；`tool-name` 可写 `*` 表示该角色的通配规则。绑定优先于 Agent Profile 的权限映射，具体工具优先于通配规则。把 `DSH_AUTHORIZATION_TOOLS_DEFAULT_DENY` 设为 `true` 后，已认证身份在没有任何规则命中时默认拒绝工具调用；未认证的兼容请求保持原有默认允许行为。

启用认证强制时，认证失败会按客户端地址聚合：默认 5 分钟内连续失败 10 次后拒绝 5 分钟，返回 `429 too-many-attempts` 和 `Retry-After`。成功认证或非强制模式下的匿名访问会重置该地址计数，`AUTH_FAILED` 和 `AUTH_RATE_LIMITED` 会进入审计事件。

匿名管理员兜底只适用于完全没有受管凭据的本地开发模式。一旦 `DSH_ADMIN_API_KEY` 注册成功，或持久化 Key Store 中已有启用凭据，未认证请求都会返回 `401`，不会退回匿名管理员；生产环境还应设置 `DSH_ENFORCE_AUTHENTICATION=true`。

Agent Profile 管理接口为 `GET/POST/PATCH/DELETE /api/v1/agents`，以及 `POST /api/v1/agents/{id}/activate`。Profile 支持 `mode`（`chat`、`planning`、`execution`）、`modelId`、`systemPrompt`、`maxTurns`、`maxToolCalls`、`timeoutSeconds`、`maxDepth`、`enabled` 和 `active`，这些执行预算会持久化。聊天请求可以传 `agentId` 和 `mode`；不传时使用当前 active Agent Profile。Planning 模式不会向模型暴露工具，并要求输出结构化的执行计划；Execution 模式允许使用已启用工具。

Sub-agent Profile 管理接口为 `GET/POST/PATCH/DELETE /api/v1/sub-agents`。每个子智能体可以独立配置 `mode`、`modelId`、`systemPrompt`、`maxTurns`、工具白名单 `allowedToolNames`、Skill 白名单 `skillIds`、`priority`、`costWeight`、`maxConcurrentRuns`、能力标签 `capabilityTags` 和 `enabled`。白名单会在模型请求和实际工具执行两处生效；并发上限会覆盖后台 Run、持续会话和恢复中的 Run。计划步骤可以填写 `subAgentId`，执行时由对应子智能体完成。`GET /api/v1/sub-agents/candidates?task=...` 会返回候选的可用性、当前负载、评分和命中原因，方便调试自适应分派。

可以通过 `POST /api/v1/sub-agents/{id}/runs` 启动后台执行，接口立即返回 `runId`；随后使用 `GET /api/v1/runs/{id}` 查询状态，或订阅 `GET /api/v1/runs/{id}/events/stream` 获取历史回放和实时事件。后台运行支持 `POST /api/v1/runs/{id}/cancel` 真实中断当前模型线程，也支持对 `WAITING_APPROVAL` 的运行调用现有审批接口。MariaDB 会持久化运行状态、事件和异步请求元数据；应用重启后会自动恢复 `RUNNING` 的 Sub-agent Run，恢复时不保存或恢复请求 API Key，而是重新使用模型 Profile 的 Key。

持续子智能体会话使用 `POST /api/v1/sub-agents/{id}/sessions` 创建，之后向 `POST /api/v1/sub-agents/sessions/{sessionId}/messages` 发送消息；会话消息复用同一个持久化 Conversation，每条消息仍然返回独立 `runId`，因此可以使用相同的 Run 查询、SSE、审批和取消接口。`GET /api/v1/sub-agents/sessions` 可列出会话，`POST /api/v1/sub-agents/sessions/{sessionId}/close` 关闭会话，关闭后的会话不能继续接收消息。

当存在启用的 `execution` 子智能体时，主 Agent 会自动获得 `delegate_to_subagent` 虚拟工具。模型可以提交 `profileId` 和独立 `task`，子任务会复用当前 API Key 和模型路由，结果作为工具消息回传；启用 Run 持久化时会记录父子运行树，并同时校验父、子智能体的最大深度。子智能体内部触发工具审批时，审批会代理回父委派运行，批准父运行即可继续子任务并回到主 Agent。

计划接口为 `GET /api/v1/plans`、`GET /api/v1/plans/{id}`、`POST /api/v1/plans`、`POST /api/v1/plans/{id}/approve`、`POST /api/v1/plans/{id}/execute` 和 `POST /api/v1/plans/{id}/cancel`。Plan 创建时提交有序步骤、`dependsOn` 步骤编号和 `maxConcurrency`；需要人工确认的计划先处于 `draft`，审批后进入 `approved`，执行过程中会持久化每个步骤的 `pending/running/completed/failed/cancelled` 状态，并支持单步骤重试和满足依赖后的并行执行。依赖步骤完成结果会作为后续步骤的证据上下文传入。应用重启后，仍为 `RUNNING` 的 Plan 会复用根 Run，取消失效的子 Run，将中断中的步骤重新排队并继续执行；已经等待工具审批的步骤会保持等待，不会绕过审批。

自适应计划接口为 `POST /api/v1/plans/adaptive`。它会调用 Planning Agent 生成严格 JSON 步骤，服务端限制最大步骤数、校验结构和步骤依赖，并根据子智能体的名称、说明、工具和 Skill 能力做确定性匹配；匹配不到时回退到父 Agent。生成结果直接进入同一套审批和执行状态机。调试页面也支持 `POST /api/v1/plans/adaptive/stream`，流式返回 `planning_delta`、`planning_reasoning_delta`、`plan_created` 和 `done` 事件；生成步骤的 `maxAttempts` 会传递给执行器。

自适应计划可以传 `allowDynamicSubAgents: true`。当已有 Worker 都无法匹配时，Planning Agent 可为步骤返回 Worker 描述，服务端会过滤不存在的工具/Skill，校验模型是否启用且支持工具调用，创建并持久化一个带优先级、成本权重、并发上限和能力标签的 `execution` Sub-agent Profile，再将步骤绑定到它。默认关闭，前端 Adaptive Planner 中可显式开启。已有 Worker 会按任务 Token、工具/Skill/能力命中、模型匹配、优先级、模型输入/输出价格、模型健康/成功率/延迟、Worker 成本和当前负载进行可解释评分；引用不存在或已禁用模型的 Worker 会被标记为不可用并保留诊断原因。

记忆接口为 `GET /api/v1/memories`、`GET /api/v1/memories/search`、`POST /api/v1/memories` 和 `DELETE /api/v1/memories/{id}`。记忆按 `namespace + subjectKey` 隔离，当前聊天会以 `conversation + conversationId` 自动检索相关记忆并注入系统上下文；前端 Memory Tab 可以显式添加和删除记忆。设置 `DSH_MEMORY_AUTO_EXTRACT_ENABLED=true` 后，每次完成聊天会用模型提取少量持久化事实/偏好，自动过滤疑似密钥、密码和短期任务信息并去重；提取失败不会影响聊天结果。

运行追踪接口为 `GET /api/v1/runs`、`GET /api/v1/runs/{id}`、`GET /api/v1/runs/{id}/snapshot`、`GET /api/v1/runs/{id}/events`、`GET /api/v1/runs/{id}/events/stream`、`GET /api/v1/runs/{id}/tree` 和 `POST /api/v1/runs/{id}/cancel`。启用 MariaDB 时，`dsh_run_display_item` 保存有序的展示步骤，流式文本以不超过 16 KiB 的 UTF-8 内容块存于 `dsh_run_content_block`；独立任务约每秒写入变更，步骤结束和终态时立即保存。SSE 增量只保存在有界进程内缓冲中，重连时先接收当前运行状态，再接收其后的增量；缓冲过期时重新获取状态。展示记录不作为模型上下文或 Agent 执行续体。旧版 `dsh_run_stream_chunk` 已停用，不迁移旧数据。`dsh_event_journal` 仍保存其他运行事件，但不再保存逐条模型文本增量。

当前恢复流程仅支持单应用实例：启动时会将残留的 `RUNNING` 聊天标记为中断，并保留已经提交的内容；不能在共享数据库上同时运行多个应用实例。网络重连从内存恢复最新内容及仍在产生的增量；进程中断后只能恢复最后一次成功保存的内容，正常情况下可能丢失约一秒，数据库写入异常时可能更多，也无法从原 token 恢复生成。机器断电保障取决于数据库和存储的同步落盘配置，尚需针对部署环境做断电测试。

`dsh_chat_turn` 记录请求 ID；新会话的用户消息可通过稳定 ID 关联运行。轮次、用户消息和 Run 尚未处于同一事务，故不能将其描述为完整的 exactly-once 保证。

同一个 `conversationId` 会复用最近的历史消息；不传时服务会创建新的会话 ID。会话管理接口为 `GET /api/v1/conversations`、`PATCH /api/v1/conversations/{id}`、`DELETE /api/v1/conversations/{id}` 和 `GET /api/v1/conversations/search?query=...`，支持列表、重命名、删除和跨会话搜索；删除会话时同时删除其消息。工具管理接口为 `GET /api/v1/tools` 和 `PATCH /api/v1/tools/{name}`，请求体示例为 `{"enabled":false}`。

自定义调试工具在启用 MariaDB 持久化时会保存名称、描述、JSON Schema、固定返回值和启用状态，重启后自动恢复；内置工具和已连接 MCP 工具仍由运行时负责注册。MCP Server 配置同样会保存，启用的 Server 会在应用启动后异步尝试恢复连接，失败不会阻塞应用启动；仍可显式调用 `POST /api/v1/mcp/servers/{id}/connect` 重试。

工作区文件工具是受控的真实执行适配器，默认关闭。启用后会注册 `workspace_list_files`、`workspace_read_file` 和 `workspace_write_file`；写工具是否真正可用由当前 Workspace Profile 的写入开关决定。Workspace Profile 保存名称、目录、启用/激活状态、读写字节上限、进程超时/输出上限和命令白名单，启用 MariaDB 后保存到 `dsh_workspace_profile`，页面的 Workspaces 面板可以新增、编辑、激活、禁用和删除。所有路径都必须位于当前 Profile 目录下；符号链接和绝对路径会被拒绝。写工具每次调用都会进入现有工具审批流程：

```bash
export DSH_WORKSPACE_TOOLS_ENABLED=true
export DSH_WORKSPACE_DIR=/path/to/sandbox
export DSH_WORKSPACE_WRITE_ENABLED=true
export DSH_WORKSPACE_MAX_READ_BYTES=1000000
export DSH_WORKSPACE_MAX_WRITE_BYTES=1000000
```

如果需要让 Agent 执行本地命令，可额外启用受控的 `workspace_exec` 工具。它只执行当前 Workspace Profile 命令白名单中的程序名，参数直接传给所选沙箱，不经过 shell 拼接；调用默认需要人工审批，并受 Profile 的超时和输出大小限制。默认 `host` 模式下，文件系统权限仍由操作系统用户决定，因此只应在专用工作区和低权限账户下开启。生产环境建议开启 Docker 沙箱模式，容器内关闭网络、禁止提升权限，并限制内存和 CPU：

```bash
export DSH_WORKSPACE_PROCESS_ENABLED=true
export DSH_WORKSPACE_PROCESS_COMMANDS=git,printf
export DSH_WORKSPACE_PROCESS_MAX_TIMEOUT_SECONDS=120
export DSH_WORKSPACE_PROCESS_MAX_OUTPUT_BYTES=1000000
export DSH_WORKSPACE_PROCESS_SANDBOX_ENABLED=true
export DSH_WORKSPACE_PROCESS_SANDBOX_IMAGE=debian:stable-slim
export DSH_WORKSPACE_PROCESS_SANDBOX_MEMORY=256m
export DSH_WORKSPACE_PROCESS_SANDBOX_CPUS=0.5
export DSH_WORKSPACE_PROCESS_SANDBOX_READ_ONLY_WORKSPACE=true
```

沙箱工作区默认允许进程写入。把 `DSH_WORKSPACE_PROCESS_SANDBOX_READ_ONLY_WORKSPACE` 设为 `true` 后，Docker 会以只读方式挂载 `/workspace`，适合只读分析命令；需要写入时保持默认 `false`。

`shell_exec` 默认启用，用于支持管道、重定向和完整 `sh -c` 语法的命令。执行目录必须位于当前激活的 Workspace Profile 内，且工作区需要开启写入；每次调用都需要审批（`FULL_ACCESS` 显式放行时例外），并受 Workspace 的超时和输出上限约束。可用 `DSH_SHELL_TOOL_ENABLED=false` 关闭。它直接运行在当前宿主进程所在环境，不等同于 Docker 隔离；需要强隔离时请使用 `workspace_exec` 的 Docker 沙箱。

工作区管理接口为 `GET/POST /api/v1/workspaces`、`PATCH/DELETE /api/v1/workspaces/{id}` 和 `POST /api/v1/workspaces/{id}/activate`。工作区工具不允许通过 HTTP 直接绕过 Agent 审批执行；插件和 MCP 工具也继续复用统一的 `ToolRegistry`、白名单、审批和 Run Trace 边界。

上下文窗口同时受 `DSH_MAX_HISTORY_MESSAGES` 和 `DSH_MAX_CONTEXT_TOKENS` 限制，按最新消息优先裁剪；长对话会在聊天前尝试生成滚动摘要，摘要独立保存于会话记录并在读取上下文时临时注入，不会改写原始消息。`POST /api/v1/conversations/{id}/compact` 可以手动触发压缩，`GET /api/v1/conversations/{id}/context` 可以查看当前消息数、估算 token 数和是否发生裁剪。摘要模型不可用时会回退到原有裁剪策略；默认使用兼容估算，Provider 可通过 `ModelTokenizer` 提供更精确的实现。会话还支持 `GET /api/v1/conversations/{id}/messages` 完整回放、`GET /api/v1/conversations/{id}/search?query=...` 文本搜索，以及 `POST /api/v1/conversations/{id}/fork` 分叉；分叉会复制消息和滚动摘要并生成新的持久化 Conversation ID。

前端右上角的 `Tools` 可以添加调试工具。启用 MariaDB 持久化后，自定义工具的名称、描述、JSON Schema、固定返回值、启用状态和审批策略会保存并在重启后恢复；真正的业务执行工具通过插件或 MCP 接入。

MCP Server 管理已经接入官方 Java SDK `0.17.0`，支持 `stdio`、`sse` 和 `streamable_http`。HTTP endpoint 填写服务地址，敏感参数使用 Credential Reference 或加密 Header/Environment 保存，不要把 Key 放进 URL。配置后通过 `POST /api/v1/mcp/servers/{id}/connect` 建立会话，工具会自动同步进统一的 ToolRegistry；`refresh`、`disconnect` 分别用于刷新工具和释放连接。MCP 还提供资源列表/读取、Prompt 列表/加载和 `GET /api/v1/mcp/servers/{id}/health` 健康接口，前端 MCP 面板可直接调试。资源订阅会保存到 `dsh_mcp_resource_subscription`，重启后连接恢复时会重新订阅；删除 Server 会级联清理订阅。MCP 工具会以 `mcp_<server-id>_<tool-name>` 暴露，名称只使用模型兼容的字母、数字、下划线和连字符，避免不同 Server 同名冲突；Server 级审批策略会持久化并应用到同步工具。

Skills 使用文件系统目录，默认扫描项目根目录 `skills/`，也可以通过 `DSH_SKILLS_DIR` 指定目录。每个 Skill 的入口文件是 `skills/<name>/SKILL.md`，支持简单 front matter；`version` 默认是 `0.1.0`，入口文件旁的普通文件会作为相对资源索引返回：

```markdown
---
name: Writing Style
description: Keep answers concise and structured.
version: 1.0.0
enabled: true
---

具体的 Agent 指令写在这里。启用后会追加到每次 Agent run 的 system prompt。
```

Skills 管理接口为 `GET /api/v1/skills`、`PATCH /api/v1/skills/{id}` 和 `POST /api/v1/skills/refresh`，前端的 `MCP`、`Skills` 入口也可以直接管理它们。

前端 `Skills` 入口还支持通过 `POST /api/v1/skills` 安装或更新受控的 `skills/<id>/SKILL.md`，以及通过 `DELETE /api/v1/skills/{id}` 卸载 Skill 包。ID 只允许安全目录名，正文上限为 1 MB；卸载会同时清理持久化启用状态。

启用 MariaDB 持久化后，Skill 的启用/禁用状态会保存到 `dsh_skill_state`；Skill 正文和附属资源仍从 `DSH_SKILLS_DIR` 读取，应用重启后不会自动执行远程或本地 Skill，只恢复配置状态。

调试前端可以在页面输入框临时填写 API Key。它只随当前请求提交，不保存到浏览器、本地配置或 Git；未填写时使用 `DEEPSEEK_API_KEY` 环境变量。

前端能力面板持续组件化。已拆分 `MemoryPanel`、`McpServerPanel`、`ModelPanel`、`SubAgentPanel`、`SkillPanel`、`ToolPanel`、`PlanPanel`、`WorkspacePanel`、`AgentPanel`、`ContextPanel` 和 `ConversationList`；各面板内部管理自己的配置、列表、表单和生命周期，并通过 `refresh()` 与变更事件同步主界面状态。MCP 工具注册表变化会继续通过 `tools-changed` 回流到统一工具列表，计划面板独立维护详情轮询、运行事件和审批交互，Agent 配置变化会同步主界面的当前 Agent，历史会话列表独立维护搜索、重命名、删除和选中。

当前默认使用 `deepseek-v4-flash`，内置了 `time_now` 工具。模型客户端是 OpenAI-compatible 的 DeepSeek Chat Completions 适配器，MCP 工具和本地工具都从同一个 `ToolRegistry` 边界进入 Agent Loop。

详细能力缺口和实施顺序见 [`docs/runtime-roadmap.md`](docs/runtime-roadmap.md)。

如果 IDEA 没有自动识别 JDK，项目 SDK 和 Gradle JVM 选择 Java 17 或更高版本。

## 设计边界

`DshRuntime` 是插件宿主，插件通过 `PluginContext` 注册服务、监听事件和登记清理动作。`AgentLoop` 编排模型与工具调用，Spring Boot 只负责启动宿主和暴露 API，不进入 Agent 核心。

后续实现顺序：

1. 增加工具审批策略、工作区文件工具和受控进程工具。
2. 为 MCP 配置和 Skills 增加持久化、凭据引用及重连策略。
3. 增加插件 JAR 版本、依赖排序和受控 reload。
4. 增加结构化 Run Event、指标和失败重放观测。

## License

MIT
