# dsh-java 功能开发与完成路线图

> 文档状态：工作草案，不提交 Git
> 评估日期：2026-09-13
> 当前分支：`dev`
> 本地评估对象：当前工作区（包含尚未提交的修改）
> 官方对照基线：DeepSeek Harness `master`，提交 `c291e7961a515f6d7af9304e7fd1d257929aef26`（2026-09-10）

## 1. 执行摘要

`dsh-java` 已经从 Spring Boot 示例工程进入“可运行 Agent Kernel 原型”阶段。当前具备模型调用、流式输出、工具调用、MCP、Skills、Agent Profile、Plan、Sub-agent、上下文、记忆、会话持久化、Run 追踪和 Vue 调试界面，不应再按“骨架项目”评价。

但距离最终目标仍有三类明显差距：

1. **Kernel 语义差距**：插件运行时尚未完全达到 Cordis 式组合、替换和生命周期语义；Agent Loop 和 SessionEvent 仍有兼容路径。
2. **产品能力差距**：内置工具、附件、终端、代码检索、SDK、ACP、Webhook、Agent Team 等能力不完整。
3. **企业生产差距**：认证、多租户、资源授权、分布式调度、执行沙箱、KMS、审计、指标、告警、备份和升级体系尚未完成。

当前工程完成度估算：

| 评估口径 | 完成度 | 说明 |
| --- | ---: | --- |
| Kernel 概念能力 | **约 61%** | 已覆盖主要组件，但部分仍是兼容实现或服务包装 |
| 官方 DSH 产品能力对齐 | **约 43%** | 缺少较多官方内置能力和多种运行入口 |
| 企业 SaaS 生产就绪度 | **约 28%** | 多租户、分布式、安全和运维体系是主要缺口 |
| 面向最终 B 端 1.0 的综合完成度 | **约 49%** | 按本文定义的企业目标加权，不按代码行数计算 |

完成度是工程判断，不是测试覆盖率。每个里程碑完成后应按验收证据重新计算。

## 2. 最终产品目标

最终目标不是逐项复制官方 C 端 DSH，而是交付一个可以被企业作为 SaaS 或私有化平台使用的 **Java Agent Runtime 1.0**。

### 2.1 必须具备

- 基于 Java 17+ 的稳定 Agent Kernel。
- 所有核心能力均可通过 Runtime Plugin 提供、替换、卸载和观测。
- 类型安全、可取消、可重写、可拒绝、可持久化的事件系统。
- `SessionEvent` 作为会话和模型上下文的唯一事实源。
- Chat、Planning、Build 三种明确运行模式。
- 模型、工具、MCP、Skills、Context、Memory、Agent Profile 的租户级管理。
- 动态 Sub-agent、持久 Worker、Agent Team 和可审计任务协作。
- Plan 审阅、审批、依赖执行、重试、取消、恢复和结果汇总。
- Web Console、REST/SSE API、Java SDK 和 Webhook 接入。
- 多租户认证、RBAC/ABAC、配额、审批、审计、密钥管理和数据隔离。
- 多实例部署、任务租约、心跳、故障接管、幂等和水平扩展。
- 指标、日志、Trace、告警、成本核算、备份、恢复和升级迁移。

### 2.2 建议具备

- ACP 接入和外部 Agent Provider。
- Bash、PowerShell、持久终端、Git、LSP、Web Search、Web Fetch、文件与图片附件。
- 向量检索和企业知识库接入。
- Agent 模板市场、插件包签名和企业内部插件仓库。
- OpenTelemetry、Prometheus/Grafana 和企业审计平台集成。

### 2.3 不作为 1.0 阻塞项

- 逐像素复制官方 Web 或桌面端 UI。
- 一次性实现官方全部实验性插件。
- 在没有真实业务数据前引入复杂的学习型 Agent 路由。
- 自研容器、虚拟机或浏览器内核；优先集成成熟执行后端。
- 与官方 TypeScript 包保持源码或 API 二进制兼容。

## 3. 当前工程基线

当前工作区包含约 205 个主 Java 文件、39 个测试文件，核心包已经按领域拆分为：

- `core`、`plugin`、`service`、`scope`
- `event`、`session`、`context`、`memory`
- `agent`、`plan`、`run`
- `model`、`provider`
- `tool`、`workspace`
- `mcp`、`skill`
- `security`、`web`

当前主要技术栈：

- Java 17 Toolchain
- Gradle
- Spring Boot 4 / Spring MVC
- MariaDB
- MCP Java SDK 0.17.0
- Vue 3 + Vite
- SSE 流式通信

当前验证状态：

- 前端 `npm run build` 可以通过。
- AgentLoop 定向测试可以通过。
- 最近一次全量测试共执行 203 项，其中 1 项 MariaDB MCP 密钥集成测试因测试库存在其他主密钥生成的历史密文而失败。
- 当前分支存在多项尚未提交修改，本路线图按工作区状态而非仅按 `HEAD` 评估。
- 全量测试基线尚未恢复为绿色，因此不能将当前状态标记为可发布。

## 4. 模块完成度

状态定义：

- **已完成**：主链路可用，有持久化或测试证据，剩余工作不改变核心语义。
- **部分完成**：主链路存在，但仍有兼容路径、边界缺失或生产风险。
- **未完成**：尚无可用实现，或仅有数据载体而没有运行时闭环。

| 模块 | 状态 | 完成度 | 当前已有 | 主要剩余工作 |
| --- | --- | ---: | --- | --- |
| Runtime Plugin | 部分完成 | 65% | JAR 发现、ServiceLoader、Scope、卸载、动态替换、Lease、版本对象 | Profile/Bundle/Patch 组合、能力协商、依赖图、配置热重载、全链路动态引用 |
| EventBus | 基本完成 | 80% | 类型安全 EventKey、waterfall、重写、拒绝、优先级、超时、取消、Journal | 事件 schema/version、死信与恢复、分布式事件、管理和观测 API |
| SessionEvent | 部分完成 | 60% | append-only 日志、MariaDB、投影、分页、订阅 | 去除 `dsh_message` 双轨、纯事件 Fork/Search/Summary、快照和版本迁移 |
| Agent Loop | 部分完成 | 58% | 多轮模型、流式、工具、审批、预算、取消、Run、恢复 | 正式 turn/step 状态机、inbox/steering、attempt、重试一致性、上下文不变量 |
| Model Management | 基本完成 | 75% | Provider、Profile、路由、Fallback、健康、Usage、成本、代理、参数扩展 | 精确 tokenizer、限流、并发池、路由策略、企业 Provider 凭据继承 |
| Tool Runtime | 部分完成 | 60% | Registry、schema 校验、白名单、审批、Workspace、受控 Process | 工具作用域、统一错误模型、结果裁剪、幂等声明、沙箱后端、更多内置工具 |
| MCP | 基本完成 | 75% | stdio/SSE/HTTP、加密配置、工具、资源、Prompt、订阅、重连、健康 | DNS 重绑定防护、OAuth、凭据轮换、诊断、租户隔离、连接池治理 |
| Skills | 部分完成 | 55% | SKILL.md、front matter、资源索引、启停持久化、Prompt 注入 | 包签名、依赖、版本约束、远程仓库、租户安装策略、运行时资源 API |
| Context | 部分完成 | 60% | 消息/token 预算、摘要、Provider、搜索、Fork、Replay | 纯事件投影、精确 token、引用溯源、缓存、知识库和权限过滤 |
| Memory | 初步完成 | 40% | 显式记忆、命名空间、关键词检索、注入、自动提取 | 用户/组织/项目层级、语义检索、遗忘规则、冲突合并、隐私和生命周期 |
| Planning | 部分完成 | 65% | Plan、Step、依赖、审批、并发、重试、取消、恢复、结构化审阅 | 计划版本、变更审阅、回滚节点、人工修改、执行证据和策略模板 |
| Sub-agent | 部分完成 | 60% | Profile、会话、后台 Run、白名单、并发、候选评分、父子 Run、审批传递 | Provider 抽象、临时 Worker、Mailbox、Team、远程 Agent、分布式配额 |
| Web Console | 部分完成 | 50% | 对话、SSE、Markdown/公式、Trace、配置管理、Plan 审阅 | 组件拆分、运行恢复、附件、Team 视图、租户管理、可访问性、E2E |
| API/SDK/ACP | 初步完成 | 20% | REST/SSE 管理和运行 API | OpenAPI、稳定 DTO、Java SDK、Webhook、ACP、版本兼容和客户端生成 |
| Authentication/Tenant | 未完成 | 5% | 少量 Profile permission 数据结构 | OIDC、TenantContext、成员、角色、资源归属、数据隔离、配额 |
| Security/Sandbox | 初步完成 | 35% | 审批、白名单、参数校验、AES-GCM、Secret scan、路径约束 | KMS、轮换、OS/容器沙箱、网络策略、审计事件、SSRF/DNS 防护 |
| Distributed Runtime | 未完成 | 15% | DB CAS、重启恢复、单进程异步执行 | Queue、owner/lease、heartbeat、takeover、幂等调度、多节点并发控制 |
| Observability/Ops | 初步完成 | 25% | Health、Run/Event、模型和 MCP 健康数据 | 结构化日志、Metrics、Trace、SLO、告警、管理任务、容量和成本看板 |
| QA/Release | 部分完成 | 40% | 主要单测和部分 MariaDB 集成测试 | 稳定绿线、迁移测试、契约/E2E/并发/故障/安全测试、CI 和发布流水线 |

## 5. 已完成的核心能力

### 5.1 Kernel 与插件

- 根 Scope、插件子 Scope 和作用域释放。
- 服务注册和运行时解析。
- JAR 自动发现、隔离 ClassLoader 和 `ServiceLoader` 加载。
- 插件卸载与资源清理。
- 插件 Lease，避免使用中的插件被直接释放。
- 动态插件加载和替换基础测试。

### 5.2 Agent 执行

- Chat、Planning、Execution 模式。
- 同步和流式模型调用。
- Reasoning、文本 Delta、Tool Call 和 Tool Result 流式事件。
- 工具白名单、Skill 白名单、运行轮次、工具次数、时间和深度预算。
- 工具审批、拒绝、恢复和取消。
- Run、父子 Run、状态和事件持久化。
- Planning 模式只读工具过滤和独立轮次预算。

### 5.3 模型

- DeepSeek 和 OpenAI Compatible Provider。
- 模型 Profile 持久化、激活和请求级覆盖。
- API Key 加密保存和接口脱敏。
- 模型列表、连通性测试、健康统计和 Token/费用统计。
- Fallback 链、防循环和流式输出前故障切换。
- Provider 扩展参数和能力声明。

### 5.4 工具、MCP 与 Skills

- 内置、本地、自定义、插件和 MCP 工具统一进入 `ToolRegistry`。
- JSON Schema 参数校验和模型兼容工具命名。
- Workspace Profile 和目录边界。
- 只读文件工具、受控写入工具和命令白名单进程工具。
- MCP Server Profile 持久化、敏感 URL 参数剥离和加密。
- MCP 工具、资源、Prompt、订阅、重连和健康管理。
- Skills 文件加载、管理、资源索引和 Prompt 注入。

### 5.5 Session、Context 与 Memory

- Conversation 创建、列表、重命名、删除、搜索、Fork 和 Replay。
- Assistant tool calls、Reasoning 和工具结果持久化。
- append-only `SessionEvent` 和 MariaDB Event Log。
- 会话投影和事件订阅。
- 上下文消息数和 Token 双预算。
- 滚动摘要和手动压缩。
- ContextProvider 优先级、预算和失败隔离。
- 显式 Memory 和可选自动提取。

### 5.6 Plan 与多 Agent

- 手工计划和模型生成的自适应计划。
- 计划审批、结构化前端审阅和 Markdown 下载。
- 点击后自动进入 Build Mode。
- 步骤依赖、并发、重试、取消和重启恢复。
- Sub-agent Profile、独立模型/Prompt/工具/Skill 和并发限制。
- 后台 Run、持续会话、候选评分和动态委派工具。
- 父子 Agent 的审批传递和深度限制。

## 6. 剩余关键差距

### P0：发布阻塞项

1. **建立可重复的绿色测试基线**
   - 隔离 MariaDB 集成测试数据和加密主密钥。
   - 测试库使用独立 schema 或 Testcontainers。
   - 修复历史密文导致整个 Registry 初始化失败的问题。
   - CI 必须运行单测、集成测试、前端构建和 secret scan。

2. **实现 TenantContext 和认证入口**
   - 接入 OIDC/OAuth2，建立 User、Tenant、Membership 和 Role。
   - 所有 API、Run 和配置操作必须携带 authenticated principal。
   - Conversation、Run、Memory、MCP、Tool、Model、Agent、Plan、Workspace 全部增加 tenant ownership。
   - Repository 查询必须默认附加 `tenant_id`，禁止依赖 Controller 手工过滤。

3. **完成 SessionEvent 单一事实源迁移**
   - 所有会话写入只追加 SessionEvent。
   - History、Search、Fork、Summary 和 Context 从投影读取。
   - 增加 projection checkpoint 和 rebuild。
   - 提供旧表到事件流的迁移及校验工具。
   - 稳定后移除 `dsh_message` 双写和兼容读取。

4. **补齐企业安全边界**
   - 主密钥接入 KMS/Vault，支持密钥版本和轮换。
   - MCP、Webhook、Web Fetch 增加 SSRF、DNS 重绑定和出站策略。
   - Workspace Process 使用真正的容器或远程沙箱，而非仅命令白名单。
   - 审批、权限决策、密钥读取和管理操作写入不可变审计日志。

### P1：Kernel 完整性

5. **完成真正可替换的 Runtime Plugin**
   - 消除 Controller、MCP Manager、Plan Executor 对长期对象的固定引用。
   - 引入运行时 Service Reference/Provider，调用时从当前 Scope 解析。
   - 完成插件能力声明、版本约束、依赖拓扑和冲突检测。
   - 支持 dry-run 配置校验、原子替换、失败回滚和可观测 reload。
   - Profile、Bundle、Patch 使用统一结构化模型，不复制 Cordis YAML 语法也可达到同等组合能力。

6. **将 AgentLoop 改造成正式状态机**
   - 明确定义 Turn、Step、Attempt 和 Tool Round。
   - 增加 inbox、queued message、steering 和 turn stopping。
   - 请求前冻结模型输入，并验证“模型可见即已记录”。
   - 流式失败、重试、取消和工具部分完成都形成可回放 Attempt。
   - 审批恢复、进程重启恢复与普通执行共用同一状态机。

7. **统一事件契约**
   - EventKey 增加 schema/version 和 owner。
   - 统一 Runtime、Agent、Tool、Session、Security 事件命名。
   - 持久事件增加幂等键、关联 ID、Tenant ID 和 Trace ID。
   - 增加失败事件、死信、重放策略和管理 API。

### P1：Agent 产品能力

8. **扩充一等工具能力**
   - 文件搜索、内容搜索、Patch 编辑、Git、HTTP Fetch、Web Search。
   - Bash/PowerShell、PTY 和持久 Terminal。
   - LSP diagnostics、symbol、reference 和 rename。
   - 文件、图片和结构化附件。
   - Todo、Job 和 Workflow 工具。
   - 工具结果裁剪、spill、引用和敏感数据脱敏。

9. **升级 Sub-agent 为 Provider 模型**
   - 定义 `SubAgentProvider`，支持 in-process、remote DSH、ACP、Codex/Claude 等适配器。
   - 支持模型根据任务动态创建临时 Worker，而非必须预建 Profile。
   - 临时 Worker 继承 Profile Patch，并受租户、预算、权限和并发约束。
   - 父 Agent 可查询、等待、停止、重试和汇总 Worker。

10. **实现 Agent Team**
    - 持久 Team、成员 roster、角色和共享目标。
    - 持久任务板、任务认领、依赖和状态。
    - Agent mailbox、广播和定向消息。
    - Team Run 树、成本聚合、失败隔离和人工介入。

11. **完善 Planning/Build 工作流**
    - 计划版本、diff、评论、人工编辑和再次审批。
    - 步骤级输入、输出、证据、验收命令和回滚方案。
    - Build Mode 严格绑定已批准计划版本。
    - 执行偏离计划时生成变更申请，而不是静默改变范围。

### P1：企业运行平台

12. **分布式 Run 调度**
    - 将执行请求写入可靠队列。
    - Run 增加 owner、lease、heartbeat、attempt 和 fencing token。
    - Worker 超时后可安全接管。
    - Tenant/Profile/Model/MCP 维度分布式并发和配额。
    - 幂等恢复，避免重复工具副作用。

13. **企业授权和配额**
    - RBAC 管理产品权限，ABAC/Policy 管理运行时资源访问。
    - Model、MCP、Tool、Skill、Workspace 和 Secret 可按组织、项目、Agent 授权。
    - Token、费用、并发、运行时间、工具调用次数和存储配额。
    - 审批策略支持组织规则、风险等级和审批人路由。

14. **可观测与运营**
    - OpenTelemetry Trace 串联 HTTP、Run、模型、工具、MCP 和子 Agent。
    - Prometheus 指标覆盖延迟、错误率、队列、Token、成本和资源使用。
    - 结构化日志统一 correlation ID，默认脱敏。
    - 管理端提供 Run 搜索、失败重放、告警和成本看板。

### P2：平台生态和体验

15. **稳定 API 与 SDK**
    - OpenAPI 3 文档和 DTO 版本策略。
    - Java SDK，支持同步、异步、SSE、审批和 Run 查询。
    - Webhook 触发器、签名验证、重试和投递审计。
    - ACP 接入作为可选适配层。

16. **Skills 和插件分发**
    - 插件 manifest、能力列表、版本范围和校验和。
    - 签名验证和企业内部 Registry。
    - 安装前安全扫描、权限预览和审批。
    - 灰度启用、回滚和租户级版本锁定。

17. **前端工程化**
    - 将单体 `App.vue` 拆分为 Run、Conversation、Plan、Capability、Admin 等领域模块。
    - 引入路由、状态管理、API Client 和统一错误模型。
    - 完成运行恢复、断线重连、附件、Team、租户和审计界面。
    - 增加桌面和移动视口 E2E、键盘操作和可访问性检查。

## 7. 里程碑计划

### M0：稳定基线

目标：任何后续开发都建立在可重复验证的基础上。

- 全量单测和集成测试绿色。
- MariaDB 测试隔离，不读取开发环境历史密文。
- 固化数据库迁移工具和 schema 版本。
- 建立 CI：Java、前端、secret scan、依赖漏洞扫描。
- 输出 API 和数据库当前基线。

验收：干净环境执行一次命令即可完成构建和全部测试；重复执行结果一致。

预计：1～2 周。

### M1：纯事件 Session Kernel

目标：让事件日志成为会话、上下文和恢复的唯一事实源。

- 补齐 SessionEvent 类型和版本。
- 全部读路径切换到 Projection。
- 增加 checkpoint、rebuild 和数据迁移。
- 删除双写依赖。
- 建立事件不变量和故障恢复测试。

验收：删除所有会话物化视图后，可以仅从 Event Log 重建相同会话、摘要、Fork 和模型历史。

预计：3～5 周。

### M2：Runtime Plugin 1.0

目标：核心服务真正可以在运行时替换。

- Service Reference 动态解析。
- 插件能力和依赖 manifest。
- Profile/Bundle/Patch 组合模型。
- 原子安装、替换、回滚和配置热重载。
- 插件生命周期、兼容性和并发测试。

验收：在有并发 Run 的情况下替换无状态插件不会中断已开始 Run；新 Run 使用新版本；失败替换自动回滚。

预计：4～6 周。

### M3：Agent 状态机 1.0

目标：建立可恢复、可干预、可证明一致的执行语义。

- Turn/Step/Attempt 状态模型。
- Inbox 和 steering。
- 模型请求冻结和 SessionEvent 一致性断言。
- 流式失败、重试、取消和审批统一恢复。
- Run 与 SessionEvent 关联。

验收：任意生命周期节点终止进程，重启后要么安全继续，要么形成明确终态，不丢失已提交事实、不重复副作用。

预计：5～7 周。

### M4：一等工具与执行沙箱

目标：达到企业 Coding Agent 的基础执行能力。

- Search、Read、Patch、Git、Fetch、Shell、Terminal、LSP。
- 工具统一错误、结果保留和引用协议。
- 容器或远程执行后端。
- 网络和文件策略。
- 附件与大结果 spill。

验收：Agent 可以在隔离 Workspace 中完成“分析、修改、测试、提交建议”的闭环，宿主文件和网络权限受策略约束。

预计：5～8 周。

### M5：多 Agent 与 Plan 1.0

目标：支持临时 Worker 和可治理团队协作。

- SubAgentProvider 和动态临时 Worker。
- Agent Team、任务板和 Mailbox。
- Plan 版本审阅和偏离审批。
- 团队成本、配额和 Run 树。
- 外部 ACP/Agent 适配器。

验收：一个复杂任务可由 Planner 创建计划、动态分配 Worker、并行执行、处理失败、汇总证据并等待最终人工确认。

预计：4～7 周。

### M6：企业 SaaS 基础

目标：安全服务多个组织和项目。

- OIDC、Tenant、Membership、RBAC/ABAC。
- 所有资源租户化和数据迁移。
- Secret/KMS、配额、审批路由和审计。
- 管理端组织、项目、成员、角色和资源授权。
- 租户隔离安全测试。

验收：跨租户 API、数据库查询、事件订阅、MCP、缓存和日志均无法泄漏资源；安全测试覆盖主要攻击路径。

预计：6～10 周。

### M7：分布式与运维

目标：支持多实例和生产故障恢复。

- Queue、Worker、Lease、Heartbeat、Takeover。
- 分布式限流、配额和幂等。
- OpenTelemetry、Metrics、日志、SLO 和告警。
- 备份、恢复、灾备和容量测试。
- 灰度发布和数据库滚动升级。

验收：任意单节点退出不会造成已提交任务丢失；系统在目标并发下满足 SLO，并能定位每次失败和成本来源。

预计：6～10 周。

### M8：1.0 产品化

目标：形成可交付、可升级、可支持的企业版本。

- 稳定 REST/SSE API、OpenAPI 和 Java SDK。
- Webhook 和可选 ACP。
- 插件/Skill Registry 和签名。
- 管理端、使用文档、部署手册、升级手册和故障手册。
- 性能、安全、兼容、E2E 和发布验收。

验收：完成至少一个真实企业试点，从安装、接入、运行、审计到升级全部走通，并关闭所有 P0 缺陷。

预计：4～6 周。

## 8. 推荐实施顺序

严格依赖顺序如下：

```text
M0 绿色基线
  -> M1 SessionEvent 单一事实源
  -> M2 Runtime Plugin 1.0
  -> M3 Agent 状态机 1.0
  -> M4 工具与沙箱
  -> M5 多 Agent 与 Plan
  -> M6 多租户与企业安全
  -> M7 分布式与运维
  -> M8 产品化发布
```

可并行工作：

- M1 后半段可开始 M6 的 Tenant 数据模型设计，但不要提前修改所有业务表。
- M2 Service Reference 稳定后，M4 工具插件可并行开发。
- M3 生命周期事件稳定后，M7 可观测性可提前接入。
- 前端组件拆分可以贯穿 M1～M6，但业务页面应等待对应 API 契约稳定。

## 9. 最近四周建议

### 第 1 周

- 修复 MariaDB 密钥集成测试污染。
- 为集成测试创建独立数据库/schema 和固定测试主密钥。
- 加入数据库迁移工具。
- 建立 CI 和统一验证命令。

### 第 2 周

- 绘制所有 Conversation 读写路径。
- 定义 SessionEvent v1 完整类型表。
- 增加 Projection rebuild 和一致性测试。
- 禁止新增直接写入旧消息表的代码。

### 第 3 周

- 将 list、replay、search、fork、summary 逐项切换到事件投影。
- 增加 checkpoint 和投影版本。
- 准备旧数据迁移和校验报告。

### 第 4 周

- 完成旧数据迁移演练。
- 关闭会话双写。
- 开始 Service Reference 设计和 Spring 长期引用清单。
- 更新本文完成度和下一阶段风险。

## 10. 工程验收门槛

每个里程碑必须同时满足：

- 有明确的 API、事件或持久化契约。
- 有单元测试和至少一条跨模块集成测试。
- 并发、取消、失败和恢复路径有测试。
- 不在日志、事件、异常、URL 或 API 返回中泄漏密钥。
- 数据库变更包含向前迁移、回滚说明和兼容窗口。
- 新能力进入 Runtime Plugin/Service 边界，不直接堆入 Controller。
- 前端可恢复真实后端状态，不依赖本地临时状态伪造完成。
- 文档、配置示例和运行命令同步更新。
- `git diff --check`、前端构建、后端全量测试和 secret scan 全部通过。

## 11. 企业 1.0 Definition of Done

满足以下条件后，综合完成度才可以标记为 100%：

1. 核心服务可按声明的依赖和版本安装、替换、卸载、回滚。
2. SessionEvent 是会话唯一事实源，可从空投影完整重建。
3. Agent Turn/Step/Attempt 在流式失败、取消、审批和重启后保持一致。
4. Chat、Planning、Build 和多 Agent 团队任务均可端到端运行。
5. 工具执行位于受控沙箱中，文件、进程和网络权限可策略化。
6. MCP、Model、Tool、Skill、Workspace 和 Secret 完整租户隔离。
7. 所有 API 认证授权，所有高风险操作可审批、可审计、可追踪。
8. 多实例 Worker 可以安全领取、续租、接管和幂等完成任务。
9. 关键 SLI/SLO、日志、Trace、告警、成本和容量数据可用。
10. 备份恢复、密钥轮换、数据库升级和插件升级完成演练。
11. Java SDK、REST/SSE 和 Webhook 契约有版本兼容保证。
12. 通过性能、安全、故障注入、跨租户、E2E 和升级测试。
13. 至少一个企业试点持续运行并完成发布验收。
14. 全部 P0 缺陷关闭，P1 缺陷有明确发布决策。

## 12. 人力和周期估算

以下估算假设需求相对稳定，并使用成熟的 OIDC、队列、容器、KMS 和可观测组件，而不是全部自研：

| 团队 | 预计周期 | 说明 |
| --- | --- | --- |
| 1 名全职高级工程师 | 10～14 个月 | 后端、前端、基础设施串行，风险较高 |
| 3 名工程师 | 5～7 个月 | Kernel、平台安全/调度、前端可并行 |
| 5 名工程师 | 4～5 个月 | 需要明确模块负责人和稳定产品决策 |

建议最小团队配置：

- 1 名 Kernel/Agent Runtime 工程师。
- 1 名企业平台/安全/分布式工程师。
- 1 名前端与产品工程师。
- 测试、安全和运维资源按里程碑介入。

## 13. 主要风险

| 风险 | 影响 | 应对 |
| --- | --- | --- |
| 官方 DSH 快速迭代 | 对齐目标持续移动 | 每月固定官方提交基线，不追逐每次提交 |
| 先做 UI、后补语义 | 历史状态和执行状态反复不一致 | 优先完成 SessionEvent 和 Agent 状态机 |
| 多租户后置 | 所有表和 API 二次改造 | 在新增业务表前先落 TenantContext |
| 自研沙箱 | 安全成本不可控 | 集成容器/Kubernetes/远程执行平台 |
| Agent 工具副作用重复 | 重试和接管造成数据破坏 | 工具声明幂等性，执行使用 fencing token |
| 密钥轮换缺失 | 历史密文不可读或泄漏 | 密钥版本化，接入 KMS，提供重加密任务 |
| 单体 Controller 和前端 | 改动互相影响，难以测试 | 按稳定领域边界渐进拆分，不做一次性重写 |
| 过度复制官方能力 | B 端核心交付延迟 | 以企业 1.0 DoD 为准，官方能力按价值引入 |

## 14. 评估依据

本地依据：

- `README.md`
- `docs/architecture.md`
- `docs/kernel-audit.md`
- `docs/runtime-roadmap.md`
- `src/main/java/io/github/git13166956007/dsh/**`
- `src/test/java/io/github/git13166956007/dsh/**`
- `frontend/src/App.vue`

官方对照：

- https://github.com/deepseek-ai/deepseek-harness
- https://github.com/deepseek-ai/deepseek-harness/blob/master/docs/architecture.zh.md
- https://github.com/deepseek-ai/deepseek-harness/blob/master/docs/subsystems/core.zh.md
- https://github.com/deepseek-ai/deepseek-harness/blob/master/docs/subsystems/agent-team.zh.md

## 15. 维护规则

- 每完成一个里程碑，更新模块完成度、验证证据和剩余风险。
- 完成度只能在对应验收标准通过后提高。
- 新增需求必须归入现有最终目标；无法归类的需求默认不进入 1.0。
- 官方对照基线按月更新一次，并记录提交 SHA，避免比较对象漂移。
- 生产缺陷、数据一致性、安全和租户隔离问题优先级高于新 UI 功能。
