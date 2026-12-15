# CLAUDE.md

University microservices project: a deliberately simple TODO app with real-time notifications.
**The grade is on architecture, not features.** Keep the domain trivial and every architectural piece visible.

## Architecture

```
Browser ──► nginx :80 ──┬─ /                  ► shell (MF host, static on nginx)
                        ├─ /mfe/tasks/         ► tasks-mfe (MF remote)
                        ├─ /mfe/notifications/ ► notifications-mfe (MF remote)
                        ├─ /api/**  round-robin► gateway-1 | gateway-2 (JWT)
                        │                         ├─► task-service ──► priority-function (FaaS, HTTP)
                        │                         │        ├─► PostgreSQL (tasks)
                        │                         │        ├─► RabbitMQ  task.notifications ──► notification-service
                        │                         │        └─► Kafka     task-events        ──► stats-service
                        │                         └─► stats-service
                        └─ /ws  (WebSocket/STOMP) ► notification-service ──► browser (/topic/notifications)
```

Diagrams (PlantUML, C4 via the bundled stdlib `!include <C4/...>`): `docs/c4/` (context, container, gateway components), `docs/uml/` (sequence diagrams). Keep them in sync with the code when the architecture changes.

## Services and ports

| Service | Path | Port (local / container) | Notes |
|---|---|---|---|
| gateway (x2 in Docker) | `backend/gateway` | 8080 | Public REST API, Spring Security + jjwt. `/api/ping` shows the instance. |
| task-service | `backend/task-service` | 8081 | JPA/Postgres, calls FaaS, publishes to RabbitMQ + Kafka |
| notification-service | `backend/notification-service` | 8082 | RabbitMQ consumer, STOMP endpoint `/ws`, broker `/topic` |
| stats-service | `backend/stats-service` | 8083 | Kafka consumer (group `stats-service`), counters |
| priority-function | `function/priority-function` | 7071 (host) / 80 | Azure Functions v4 Node, `GET/POST /api/computePriority` |
| shell | `frontend/shell` | 5173 | Module Federation host |
| tasks-mfe | `frontend/tasks-mfe` | 5174 | remote, exposes `./TasksApp` |
| notifications-mfe | `frontend/notifications-mfe` | 5175 | remote, exposes `./NotificationsApp` |
| nginx | `nginx/nginx.conf` | 80 | load balancer / single entry point |
| postgres | — | **5433** host / 5432 container | db/user/password `todo`. Host port 5433 because a native PostgreSQL uses 5432 on the dev Mac (`POSTGRES_PORT` overrides). |
| rabbitmq | — | 5672, UI 15672 (guest/guest) | |
| kafka | — | 9092 host (`localhost:9092`), 19092 in Docker (`kafka:19092`) | KRaft single node, controller 9093 |

Messaging names: RabbitMQ exchange `task.exchange`, queue `task.notifications`; Kafka topic `task-events` (`TaskCreated`, `TaskCompleted`).

## Flows

1. **Login**: `POST /api/auth/login` → gateway issues JWT (HS256, `security.jwt.secret` / env `JWT_SECRET`).
2. **Create task**: browser → nginx → gateway (JWT check) → task-service → `computePriority(deadline)` (HIGH ≤1 day, MEDIUM ≤3 days, else LOW) → save in Postgres → publish to RabbitMQ (→ notification-service → STOMP `/topic/notifications` → browser) and `TaskCreated` to Kafka (→ stats-service counters).
3. **Complete task**: same path, publishes `TaskCompleted` to Kafka.
4. **Stats**: `GET /api/stats` → gateway → stats-service.

## Tech stack (actual installed versions)

- Java 17 (do **not** switch to 21), Spring Boot **4.2.0** (Spring Framework 7 / Security 7, Jackson 3, split starters such as `spring-boot-starter-webmvc`, `-kafka`, `-rabbitmq`), Maven 3.9 in Docker, jjwt 0.13.0.
- Node 26 locally (node:26-alpine in Docker), Vite 8 (rolldown), React 19, TypeScript 6, `@module-federation/vite` 1.26, `@stomp/stompjs` 7.
- Azure Functions Core Tools 4.x (`brew install azure-functions-core-tools@4`), v4 Node programming model, base image `mcr.microsoft.com/azure-functions/node:4-node20` (**amd64-only**: runs under emulation with `platform: linux/amd64`).
- PostgreSQL 16, RabbitMQ 3 (management), Apache Kafka 3.9.0 (KRaft), nginx:alpine. All other images are arm64-native (MacBook Air M3).

## How to run

```bash
# Infra only (Postgres, RabbitMQ, Kafka): run Spring services from IntelliJ against localhost
docker compose up -d

# Full system (everything in Docker), then open http://localhost
docker compose --profile app up -d --build
docker compose --profile app down
```

Local development:
- Backend: `./gateway/mvnw -q -DskipTests -f backend/pom.xml package` builds all four modules (aggregator has no wrapper of its own). Run a service with its `*Application` class or `java -jar target/*.jar`. Note: host port 8080 may be taken by other local tools; use `--server.port=...` if needed.
- Function: `cd function/priority-function && func start` → `http://localhost:7071/api/computePriority?deadline=2026-12-31T12:00:00Z`.
- Frontend: run `npm run dev` in all three apps (`tasks-mfe`, `notifications-mfe`, then `shell`), open http://localhost:5173. `npm run build && npm run preview` also works. Remote entry URLs/base are build-time env vars (`TASKS_MFE_ENTRY`, `NOTIFICATIONS_MFE_ENTRY`, `MFE_BASE`); in Docker the remotes are served same-origin under `/mfe/...`.

Configuration: every Spring property has a localhost default in `application.properties`; Docker overrides it via env vars using relaxed binding (`SPRING_DATASOURCE_URL`, `SPRING_RABBITMQ_HOST`, `SPRING_KAFKA_BOOTSTRAP_SERVERS`, `SERVICES_TASK_URL`, `FUNCTION_PRIORITY_URL`, ...). Never hard-code container hostnames in code.

## Conventions

- Java 17, Maven, package `com.todo.<service>` (`com.todo.gateway`, `com.todo.taskservice`, `com.todo.notificationservice`, `com.todo.statsservice`); sub-packages `config`, `web`, `security`, `client`, `messaging`, `domain`.
- Internal services are only reached through the gateway (or via messaging); only the gateway is exposed to the browser through nginx.
- Every app service has an actuator healthcheck used by compose `depends_on`.
- Work incrementally: small step → build/verify → **commit after each working step** with a clear message. Do not push.
- Ask before deleting files or doing anything destructive outside the repo.

## Status / next steps

Setup is complete: everything builds and runs, but business logic is placeholders (classes marked `TODO`).
**Business features come next, in small, separately verified and committed steps**, e.g.:
1. Task entity + repository + REST in task-service.
2. JWT login + filter in the gateway, gateway → task-service routing.
3. Priority client (task-service → function).
4. RabbitMQ publish + notification-service listener → STOMP push; notifications-mfe subscribes.
5. Kafka events + stats-service counters + `/api/stats`.
6. Tasks MFE UI (list/create/complete) and login in the shell.
