# Aster Studio

**简体中文** | [English](README.en.md)

Aster Studio 是一个基于 Java Agent Runtime 的本地智能体工作台，提供对话、模型与工具管理、运行记录和计划能力。

## 功能

- **智能对话**：流式回复、Markdown 渲染、推理和工具执行过程，以及历史会话。
- **工作模式**：Ask 回答问题，Plan 分析和规划，Build 按权限执行任务。
- **多模态**：支持图片和 UTF-8 文本附件；图片识别需要模型支持 Vision。
- **模型与扩展**：支持 DeepSeek、OpenAI 及兼容模型，以及 MCP、Skills 和插件。
- **运行与计划**：查看执行过程和统计，创建、审批和执行计划。
- **数据持久化**：使用 MariaDB 保存会话、配置和运行记录，支持流式重连。

前端使用 React、TypeScript 和 Vite，后端使用 Java 17、Spring Boot 和 Gradle。

## 环境要求

- JDK 17；项目自带 Gradle Wrapper。
- Node.js 22.12 或更高版本，以及 npm。
- Docker 和 Docker Compose，或可访问的 MariaDB。

## 快速开始

以下命令从项目根目录执行。数据库、后端和前端分别启动。

### 1. 启动数据库

```bash
docker compose up -d mariadb
```

默认地址为 `127.0.0.1:3307/aster`，本地开发账号和密码见 [docker-compose.yml](docker-compose.yml)。数据库默认存放在 `../venus/mariadb/aster-studio/data`。

### 2. 启动后端

```bash
./gradlew bootRun
```

后端默认监听 `18080` 端口，可访问 [健康检查](http://localhost:18080/api/v1/health)。如果 Gradle 使用了错误的 Java 版本，请将 `JAVA_HOME` 或 IDE 的 Gradle JVM 设置为 JDK 17。

### 3. 启动前端

在另一个终端执行：

```bash
cd frontend-react
npm ci
npm run dev
```

打开 [http://localhost:5174](http://localhost:5174)，在 **设置 → 模型** 中配置并启用模型，然后开始对话。

## 常用配置

配置示例见 [.env.example](.env.example)。该文件不会自动加载，需要将所需变量设置到后端进程环境中。

| 用途 | 配置 |
| --- | --- |
| 连接已有数据库 | `ASTER_DB_URL`、`ASTER_DB_USER`、`ASTER_DB_PASSWORD` |
| 修改后端端口 | `SERVER_PORT`，默认 `18080` |
| 修改前端代理目标 | `VITE_API_TARGET`，默认 `http://127.0.0.1:18080` |
| 配置默认模型 | `DEEPSEEK_API_KEY`、`DEEPSEEK_MODEL`、`DEEPSEEK_BASE_URL` |
| 关闭数据库持久化 | `ASTER_PERSISTENCE_ENABLED=false`；数据仅保存在内存中 |

启用持久化时请妥善保管主密钥，以便重启后读取加密的模型和 MCP 凭据。旧版数据库表不会自动迁移，请确认现有数据库结构与当前版本兼容。

## 测试与构建

```bash
# 后端测试
./gradlew test

# 前端构建
cd frontend-react
npm ci
npm run build
```

前端构建产物位于 `frontend-react/dist/`。

## 安全与恢复

默认配置面向本地开发，尚未提供完整的多用户数据隔离。通过公网或 Cloudflare Tunnel 开放访问前，请配置认证与授权，并检查会话数据和工具权限。Shell 及工作区工具可能访问或修改宿主环境。

流式内容通常约每秒持久化一次。网络断开后可尝试重连；进程异常退出时，只能恢复最后一次成功保存的内容。当前恢复流程仅支持单应用实例。更多细节见[运行时参考](docs/runtime-reference.md)。

## 文档

- [运行时参考](docs/runtime-reference.md)：模型、API、安全、持久化、工具和扩展配置。
- [架构说明](docs/architecture.md)：运行时、插件、Agent 和会话边界。
- [能力路线图](docs/runtime-roadmap.md)：当前能力及后续规划。
- [聊天持久化与恢复](docs/chat-resume-without-event-stream.md)：数据分工、断线和故障恢复边界。
- [内核审计](docs/kernel-audit.md)：已有实现和待验证事项。
- [功能开发计划](FUNCTIONAL_DEVELOPMENT_PLAN.md)：优先级和验收标准。

## 许可证

[Apache License 2.0](LICENSE)
