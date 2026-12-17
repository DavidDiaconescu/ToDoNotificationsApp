# CLAUDE.md

University microservices project: a deliberately simple TODO app with real-time notifications.
**The grade is on architecture, not features.** Keep the domain trivial, the code simple and explainable,
and every architectural piece visible. README.md has the user-facing docs, API table and the demo script.

## Architecture (implemented)

```
Browser ──► nginx :80 ──┬─ /                   ► shell (MF host)
                        ├─ /mfe/tasks/          ► tasks-mfe (MF remote)
                        ├─ /mfe/notifications/  ► notifications-mfe (MF remote)
                        ├─ /api/*  round-robin  ► gateway-1 | gateway-2  (JWT, users in Postgres app_user)
                        │                           ├─► task-service  /tasks  (X-User-Id)
                        │                           │      ├─► priority-function (Azure Functions, 2s timeout, LOW fallback)
                        │                           │      ├─► Postgres (tasks)
                        │                           │      ├─► RabbitMQ exchange task.notifications ─► notifications.queue ─► notification-service
                        │                           │      └─► Kafka topic task-events (key userId) ─► stats-service (in-memory, replayed on start)
                        │                           └─► stats-service /stats/{userId}
                        └─ /ws (STOMP)          ► notification-service ─► /topic/notifications/{userId}
```

Diagrams: `docs/c4/*.puml` (context, container, gateway + task-service components), `docs/uml/*.puml`
(login, create→notification, create→stats, load-balancing/failover sequences, deployment, task-service class diagram).
Render with `./scripts/render-docs.sh` → `docs/images/*.png|svg`. Write-up: `docs/DOCUMENTATION.md`; runbook: `docs/DEMO.md`. **Update the diagrams when the architecture changes.**

## Services

| Service | Path | Port | Key classes / notes |
|---|---|---|---|
| gateway (x2) | `backend/gateway` | 8080 | Applied skill `jwt-auth-spring-boot`: `config/SecurityConfig`, `security/JwtAuthenticationFilter`, `JwtService` (HS256, `app.jwt.expiration` default 60m, injectable `Clock`, sub=userId, claim username), `JwtProperties` (base64 secret ≥32 bytes, fail fast), `RestAuthenticationEntryPoint` (401 ProblemDetail + `WWW-Authenticate: Bearer`), `RestAccessDeniedHandler` (403), `AuthService` (BCrypt 10, dummy hash for unknown users, register and login both return `{token, tokenType, expiresIn, user}`), `TaskApiController`/`StatsApiController` → `ServiceClientSupport` (RestClient on JDK HttpClient, passes status/body through, sets `X-User-Id` from the JWT, never copies client headers), `GlobalExceptionHandler` (`ApiError`; login 401 as ProblemDetail). Public: `/api/auth/**`, `/api/ping`, `/actuator/health`. Tests: `./mvnw test` (20, H2, no infra needed). |
| task-service | `backend/task-service` | 8081 | layered: `web/TaskController` → `service/TaskService` → `repository/TaskRepository`, `mapper/TaskMapper`, `dto/*`, `client/PriorityClient`, `messaging/TaskEventPublisher` (Rabbit + Kafka, best effort). Other users' tasks → 404. No `@Transactional` on purpose: each save commits before events are published. |
| notification-service | `backend/notification-service` | 8082 | `RabbitConfig` (declares queue + binding `task.#`), `TaskNotificationListener` → `SimpMessagingTemplate`, `StompAuthChannelInterceptor` (JWT on CONNECT, own topic only on SUBSCRIBE, SEND rejected). Plain WebSocket, no SockJS. |
| stats-service | `backend/stats-service` | 8083 | `TaskEventsConsumer` (`ConsumerSeekAware` → seekToBeginning), `StatsStore` (per-user state, skips already-applied offsets per partition so replays are idempotent). |
| priority-function | `function/priority-function` | 7071 (host) / 80 | `GET/POST /api/computePriority`: HIGH ≤1 day, MEDIUM ≤3 days, else LOW. task-service sends the end of the deadline day (23:59:59Z). |
| shell | `frontend/shell` | 5173 | hash routes `#/login`, `#/register`; session in localStorage `todo.session`; `api.ts` (`apiFetch`); passes `{token, userId, apiBaseUrl}` to remotes. |
| tasks-mfe | `frontend/tasks-mfe` | 5174 | exposes `./TasksApp`. |
| notifications-mfe | `frontend/notifications-mfe` | 5175 | exposes `./NotificationsApp`; `useNotifications` (@stomp/stompjs, reconnect 3s), `StatsPanel`. |
| nginx | `nginx/nginx.conf` | 80 | 1 worker (visible round-robin), `resolver 127.0.0.11` + `resolve` (restarted containers keep working), `proxy_next_upstream` failover. |
| postgres / rabbitmq / kafka | compose | 5433 (host) / 5672, 15672 / 9092 (host), 19092 (docker) | Host port 5433 because a native PostgreSQL uses 5432 on the dev Mac. |

Messaging contract:
- RabbitMQ: topic exchange `task.notifications`, routing keys `task.created|updated|completed|deleted`, queue `notifications.queue` bound with `task.#`. Payload `TaskNotification {type, taskId, userId, title, message, timestamp}` as JSON (`JacksonJsonMessageConverter`).
- Kafka: topic `task-events` (3 partitions, RF 1, `retention.ms=-1`, declared by both producer and consumer with
  `spring.kafka.admin.modify-topic-configs=true`; broker auto-create disabled; log in volume `kafka-data`), key = userId, value `TaskEvent {eventType: TASK_CREATED|UPDATED|COMPLETED|DELETED, taskId, userId, priority, timestamp}` (`JacksonJsonSerializer`, no type headers). Consumer group `stats-service`.
- Cross-MFE window events: `tasks:changed` (notifications-mfe → tasks-mfe reloads), `auth:unauthorized` (any 401 → shell logs out).

## Tech stack (actual versions)

Java 17 (do **not** switch to 21), Spring Boot **4.2.0** (Spring 7, Security 7, **Jackson 3**: use `JacksonJson*` classes, not `Jackson2*`), jjwt 0.13.0, Maven 3.9 · Node 26 (node:26-alpine), Vite 8, React 19, TypeScript 6, `@module-federation/vite` 1.26, `@stomp/stompjs` 7 · Azure Functions Core Tools 4.17 (Homebrew), base image `mcr.microsoft.com/azure-functions/node:4-node20` is **amd64-only** (`platform: linux/amd64`) · PostgreSQL 16, RabbitMQ 3, Kafka 3.9.0 KRaft, nginx (alpine, 1.31). Dev machine: MacBook Air M3 — use arm64 images.

## How to run / verify

```bash
docker compose up -d                                  # infra only (dev from IntelliJ)
docker compose --profile app up -d --build            # full system → http://localhost
./scripts/smoke.sh                                    # E2E: 38 checks incl. JWT (401/expired/tampered/forged X-User-Id), FaaS, WebSocket, Kafka stats
docker compose --profile app down
```

- Backend build: `./backend/gateway/mvnw -q -DskipTests -f backend/pom.xml package` (no wrapper in `backend/` itself).
- Frontend: `npm run build` / `npm run lint` in each app. Dev: run the two remotes, then the shell (`API_TARGET`, `WS_TARGET` env override the proxy targets; port 8080 may be taken locally → run the gateway on 18080).
- Function locally: `cd function/priority-function && func start`.
- `scripts/ws-listen.mjs <jwt> [--url ws://localhost/ws]`: dependency-free STOMP client for testing notifications.
- Config: localhost defaults in `application.properties`; Docker overrides via env (relaxed binding): `SPRING_DATASOURCE_URL`, `SPRING_RABBITMQ_HOST`, `SPRING_KAFKA_BOOTSTRAP_SERVERS`, `SERVICES_TASK_URL`, `SERVICES_STATS_URL`, `FUNCTION_PRIORITY_URL`, `JWT_SECRET` (one anchor in compose for both gateways and notification-service).

## Conventions

- Java 17, package `com.todo.<service>`; sub-packages `config`, `web`, `service`, `repository`, `domain`, `dto`, `mapper`, `client`, `messaging`, `security`, `error`.
- Internal services are only reachable through the gateway or messaging; the user id always comes from the validated JWT (`X-User-Id` downstream), never from the client.
- Errors are JSON `ApiError {status, error, message, fieldErrors, timestamp}` in the gateway and task-service, except
  authentication errors (401/403), which are RFC 9457 ProblemDetail `{title, status, detail, instance}` as the skill prescribes.
- Non-critical dependencies degrade gracefully: FaaS → LOW, RabbitMQ/Kafka publish failures → log a warning, downstream service down → 503.
- Frontend remotes inject their CSS via `<style>` with a class prefix (`tm-`, `nm-`) and use the shell's CSS variables.
- Comments only where a concept is demonstrated (why Kafka vs RabbitMQ, JWT in STOMP CONNECT, replay on start...).
- Work in small steps: build → run → verify with real requests (`smoke.sh`, curl, browser) → commit. Do not push. Ask before deleting files.

## Skills

- `jwt-auth-spring-boot` (`.agents/skills/jwt-auth-spring-boot`, symlinked from `.claude/skills/`): the course "tutorial" skill,
  copied unmodified from https://github.com/DavidDiaconescu/jwt-auth-spring-boot-skill. Use it (Implement mode) for anything
  about JWT, login, 401/403 or password hashing. Its concept lives here in the gateway (`security/*`, `config/SecurityConfig`,
  `auth/AuthService`), in notification-service (`StompAuthChannelInterceptor`) and in the shell (`api.ts`, `auth/session.ts`).
  Do not edit the skill files here; change them in the skill repo and copy them again.

## Known limitations

- Spring `contextLoads` tests of task-, stats- and notification-service need running infrastructure, so builds use `-DskipTests`;
  the gateway tests (H2) and `StompAuthChannelInterceptorTest` run without it. Main verification is end-to-end (`smoke.sh`).
- `ddl-auto=update` instead of migrations; gateway and task-service share one database (separate tables) for simplicity.
- stats-service state is in memory (rebuilt from Kafka on start); a single stats-service instance is assumed.
- The JWT is kept in localStorage (simple; vulnerable to XSS in a real product); there are no refresh tokens and logout is client-side only.
- Dev secret defaults are in the config (the gateway logs a warning); set `JWT_SECRET=$(openssl rand -base64 48)` for anything beyond a local demo.
- The STOMP session is authenticated once at CONNECT: an open WebSocket stays open after the token expires.
