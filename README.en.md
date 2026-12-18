# Aster Studio

[简体中文](README.md) | **English**

Aster Studio is a local AI agent workspace built on a Java Agent Runtime. It provides chat, model and tool management, run history, and planning.

## Features

- **Chat:** streaming responses, Markdown, reasoning and tool execution displays, and conversation history.
- **Modes:** Ask answers questions, Plan analyzes and plans, and Build executes tasks within configured permissions.
- **Multimodal input:** images and UTF-8 text attachments; image understanding requires a vision-capable model.
- **Models and extensions:** DeepSeek, OpenAI and compatible providers, MCP, Skills, and plugins.
- **Runs and plans:** inspect execution and statistics, and create, approve, and execute plans.
- **Persistence:** MariaDB stores conversations, configuration, and run records, with stream reconnection support.

The frontend uses React, TypeScript, and Vite; the backend uses Java 17, Spring Boot, and Gradle.

## Requirements

- JDK 17; the Gradle Wrapper is included.
- Node.js 22.12 or later and npm.
- Docker and Docker Compose, or an accessible MariaDB instance.

## Quick start

Run the following commands from the project root. Start the database, backend, and frontend separately.

### 1. Start the database

```bash
docker compose up -d mariadb
```

The default address is `127.0.0.1:3307/aster`; local development credentials are in [docker-compose.yml](docker-compose.yml). The default data directory is `../venus/mariadb/aster-studio/data`.

### 2. Start the backend

```bash
./gradlew bootRun
```

The backend listens on port `18080` by default. Check its [health endpoint](http://localhost:18080/api/v1/health). If Gradle uses the wrong Java version, set `JAVA_HOME` or the IDE's Gradle JVM to JDK 17.

### 3. Start the frontend

In another terminal:

```bash
cd frontend-react
npm ci
npm run dev
```

Open [http://localhost:5174](http://localhost:5174), configure and enable a model under **Settings → Models**, and start a conversation.

## Common configuration

See [.env.example](.env.example) for examples. This file is not loaded automatically; export the settings needed by the backend process.

| Purpose | Setting |
| --- | --- |
| Connect to an existing database | `ASTER_DB_URL`, `ASTER_DB_USER`, `ASTER_DB_PASSWORD` |
| Change backend port | `SERVER_PORT`, default `18080` |
| Change frontend proxy target | `VITE_API_TARGET`, default `http://127.0.0.1:18080` |
| Configure default model | `DEEPSEEK_API_KEY`, `DEEPSEEK_MODEL`, `DEEPSEEK_BASE_URL` |
| Disable database persistence | `ASTER_PERSISTENCE_ENABLED=false`; data remains in memory only |

Keep the master key safe when persistence is enabled so encrypted model and MCP credentials remain readable after a restart. Old database tables are not migrated automatically; check compatibility before using an existing database.

## Test and build

```bash
# Backend tests
./gradlew test

# Frontend build
cd frontend-react
npm ci
npm run build
```

Frontend build output is in `frontend-react/dist/`.

## Security and recovery

Defaults are intended for local development; complete multi-user isolation is not yet provided. Before exposing the application publicly or through Cloudflare Tunnel, configure authentication and authorization and review conversation data and tool permissions. Shell and workspace tools can access or modify the host.

Streaming content is normally persisted about once per second. A disconnected client can attempt to reconnect; after a process crash, only the last successfully saved content can be recovered. The current recovery flow supports one application instance. See the [runtime reference](docs/runtime-reference.en.md) for details.

## Documentation

- [Runtime reference](docs/runtime-reference.en.md): models, APIs, security, persistence, tools, and extensions.
- [Architecture](docs/architecture.en.md): runtime, plugins, agents, and session boundaries.
- [Runtime roadmap](docs/runtime-roadmap.en.md): current capabilities and plans.
- [Chat persistence and recovery](docs/chat-resume-without-event-stream.en.md): data ownership and recovery boundaries.
- [Kernel audit](docs/kernel-audit.en.md): implementations and outstanding verification.
- [Functional development plan](FUNCTIONAL_DEVELOPMENT_PLAN.en.md): priorities and acceptance criteria.

## License

[Apache License 2.0](LICENSE)
