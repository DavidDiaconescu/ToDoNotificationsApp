# TODO Notifications App: architecture documentation

A deliberately simple TODO list (create, edit, complete, delete tasks) used to demonstrate a
service-oriented / microservices architecture. The domain is trivial on purpose; every architectural
piece (load balancer, gateway, JWT, FaaS, message broker, event streaming, WebSocket, micro-frontends,
containers) is real, runs locally in Docker Compose and is verified end to end by `scripts/smoke.sh`.

Diagram sources: `docs/c4/*.puml`, `docs/uml/*.puml`. Rendered PNG and SVG: `docs/images/`
(`./scripts/render-docs.sh`, uses the `plantuml/plantuml` Docker image).

---

## 1. Overview

![System context](images/system-context.png)

![Container diagram](images/container.png)

One request, end to end (create a task):

1. The browser sends `POST /api/tasks` with `Authorization: Bearer <jwt>` to **nginx** (port 80).
2. nginx forwards it round-robin to **gateway-1** or **gateway-2**.
3. The gateway verifies the JWT, takes the user id from it and calls **task-service** with `X-User-Id`.
4. task-service asks the **Azure Function** `computePriority` for the priority (2 s timeout, LOW if it fails),
   stores the task in **PostgreSQL**, then publishes:
   - a notification to **RabbitMQ** → **notification-service** → **WebSocket/STOMP** → browser (toast);
   - an event to **Kafka** `task-events` → **stats-service** (statistics panel).

## 2. Requirements mapping

| # | Graded item | Implementation | Files | How to demo |
|---|---|---|---|---|
| 1 | Web server exposing a **secured** REST API that uses > 2 microservices internally | API gateway (Spring Boot 4, Spring Security, JWT HS256, BCrypt). Behind it: task-service, stats-service, notification-service, priority-function (4 services; one create request touches all of them) | `backend/gateway/src/main/java/com/todo/gateway/{config,security,auth,web,client}` | `curl -i localhost/api/tasks` → 401 ProblemDetail + `WWW-Authenticate: Bearer`; log in → 200. `./scripts/smoke.sh` |
| 2 | Scalability: load balancer | nginx upstream `gateway` (round-robin, 1 worker), two instances of the same image, `proxy_next_upstream` failover, Docker DNS re-resolution | `nginx/nginx.conf`, `docker-compose.yml` (`gateway-1`, `gateway-2`) | `for i in 1 2 3 4; do curl -s localhost/api/ping; echo; done`; `docker stop todo-notifications-gateway-1-1` → still 200 |
| 3 | Message broker | RabbitMQ topic exchange `task.notifications`, routing keys `task.created/updated/completed/deleted`, queue `notifications.queue` bound with `task.#` | `task-service/.../messaging/{RabbitConfig,TaskEventPublisher}.java`, `notification-service/.../config/RabbitConfig.java`, `.../messaging/TaskNotificationListener.java` | http://localhost:15672 (guest/guest) → Queues → `notifications.queue` message rates while creating tasks |
| 4 | Event streaming | Kafka topic `task-events` (3 partitions, key = userId, unlimited retention, persistent volume); stats-service replays it from the beginning on every start | `task-service/.../messaging/{KafkaConfig,TaskEventPublisher}.java`, `stats-service/.../messaging/TaskEventsConsumer.java`, `.../stats/StatsStore.java` | `kafka-console-consumer.sh ... --from-beginning`; `docker restart todo-notifications-stats-service-1` → same numbers |
| 5 | FaaS | Azure Functions v4 (Node.js) HTTP trigger `computePriority(deadline)`: HIGH ≤ 1 day, MEDIUM ≤ 3 days, else LOW. Called by task-service with a 2 s timeout; LOW fallback + warning | `function/priority-function/src/functions/computePriority.js`, `task-service/.../client/PriorityClient.java` | Task due today → HIGH; `docker stop todo-notifications-priority-function-1` → LOW + `WARN ... falling back to LOW` |
| 6 | Web app consuming the REST services and receiving server-side notifications | React shell + micro-frontends call `/api/*` with the Bearer token; notifications arrive over STOMP on `/topic/notifications/{userId}` | `frontend/shell/src/api.ts`, `frontend/tasks-mfe/src/api.ts`, `frontend/notifications-mfe/src/useNotifications.ts` | Two browser windows, same user: create in one, toast appears in both |
| 7 | Micro-frontend architecture | Module Federation (`@module-federation/vite`): host `shell`, remotes `tasks-mfe` (`./TasksApp`) and `notifications-mfe` (`./NotificationsApp`); each built and deployed as its own container; window events `tasks:changed`, `auth:unauthorized` | `frontend/*/vite.config.ts`, `frontend/shell/src/components/Layout.tsx`, `frontend/shell/src/types.ts` | DevTools → Network → `remoteEntry.js` loaded from `/mfe/tasks/` and `/mfe/notifications/` |
| 8 | Containers | One Dockerfile per service and frontend (multi-stage), Docker Compose with infrastructure always on and the application under profile `app` | `*/Dockerfile`, `docker-compose.yml` | `docker compose --profile app ps` (13 containers) |
| 9 | Documentation: UML + C4 | C4 context, container, 2 component diagrams; UML sequence (login, create→notification, create→stats, load balancing/failover), deployment, class diagram | `docs/c4`, `docs/uml`, `docs/images`, this file | Section 8 below |

## 3. Services

| Service | Tech | Port (in Docker) | Responsibility |
|---|---|---|---|
| nginx | nginx alpine | 80 (published) | Single entry point: `/` shell, `/mfe/tasks/`, `/mfe/notifications/`, `/api/` → gateways (round-robin), `/ws` → notification-service. **No route to internal services.** |
| gateway ×2 | Spring Boot 4.2, Security 7, jjwt 0.13 | 8080 | Register/login (users in Postgres `app_user`, BCrypt), JWT issuing and verification, public REST API, forwards to internal services |
| task-service | Spring Boot, JPA | 8081 | Task CRUD per user (`/tasks`, user from `X-User-Id`); calls the function; publishes to RabbitMQ and Kafka |
| notification-service | Spring Boot, WebSocket/STOMP, AMQP | 8082 | Consumes `notifications.queue`, pushes to `/topic/notifications/{userId}`; verifies the JWT on STOMP CONNECT |
| stats-service | Spring Boot, Spring Kafka | 8083 | Per-user counters in memory, rebuilt from `task-events` on start; `GET /stats/{userId}` |
| priority-function | Azure Functions v4, Node 20 | 80 (host 7071) | `GET/POST /api/computePriority` |
| shell | React 19, Vite 8 | 80 | Module Federation host: login/register, session, layout, loads the remotes |
| tasks-mfe | React 19 | 80 | Task list, create/edit/complete/delete, priority badges |
| notifications-mfe | React 19, @stomp/stompjs | 80 | Live notifications (toast + last 20), statistics panel |
| postgres / rabbitmq / kafka | PostgreSQL 16, RabbitMQ 3, Kafka 3.9 KRaft | 5432 / 5672 / 19092 | Infrastructure (host ports 5433, 5672 + 15672, 9092 for development) |

![Gateway components](images/component-gateway.png)

![Task service components](images/component-task-service.png)

![Task service classes](images/class-task-service.png)

## 4. Security

### 4.1 JWT (applied skill `jwt-auth-spring-boot`)

The course skill (`.agents/skills/jwt-auth-spring-boot`, public repo
https://github.com/DavidDiaconescu/jwt-auth-spring-boot-skill) was applied in Implement mode to this system.

| Concern | Value in this system |
|---|---|
| Algorithm | HS256 (jjwt 0.13, `verifyWith(key)` + `parseSignedClaims`: unsigned and foreign tokens rejected) |
| Claims | `sub` = user id, `username`, `iat`, `exp` |
| Expiry | `app.jwt.expiration`, default **60 min** (`JWT_EXPIRATION`); checked with an injectable `Clock` |
| Secret | `JWT_SECRET`: base64, ≥ 32 bytes after decoding; validated at startup (`JwtProperties`), warning logged when the dev default is used. One YAML anchor in `docker-compose.yml` gives the **same** value to gateway-1, gateway-2 and notification-service |
| Passwords | `BCryptPasswordEncoder(10)`; stored as `$2a$10$...` (60 chars) in `app_user.password_hash` |
| Issuing | `POST /api/auth/register` (201) and `POST /api/auth/login` (200) both return `{token, tokenType: "Bearer", expiresIn, user: {id, username}}` |
| Login failure | 401 ProblemDetail "Invalid username or password", **identical** for unknown user and wrong password; both paths run one BCrypt check (dummy hash), so timing does not reveal which usernames exist |
| Validation | `JwtAuthenticationFilter` (`OncePerRequestFilter`, before `UsernamePasswordAuthenticationFilter`, not a bean); stateless chain, CSRF/form/basic/logout disabled |
| Public routes | `/api/auth/**`, `/api/ping`, `/actuator/health`, `/error`; everything else authenticated |
| 401 | RFC 9457 `application/problem+json` `{title, status, detail, instance}` + `WWW-Authenticate: Bearer`, or `Bearer error="invalid_token"` when a (tampered, expired, foreign) token was sent |
| 403 | `RestAccessDeniedHandler`, same ProblemDetail format (no roles yet) |
| WebSocket | notification-service verifies the same token in the STOMP `CONNECT` frame (browsers cannot set headers on the WebSocket handshake); `SUBSCRIBE` only to `/topic/notifications/{own id}`; `SEND` rejected |
| Frontend | Session `{token, expiresAt, userId, username}` in localStorage `todo.session`; expired = logged out (plus a timer); every API call sends `Authorization: Bearer`; any 401 fires `auth:unauthorized` → the shell clears the session and shows the login page; the token is passed to the remotes as a prop |

![Login sequence](images/seq-login.png)

**Tests** (all real runs):

- `backend/gateway`: `./mvnw test` → 20 tests, 0 failures (H2, no infrastructure needed):
  `JwtSecurityTest` (no token → 401 + `WWW-Authenticate`; malformed, tampered, other key, expired → 401
  `invalid_token`; valid → 200 and the forwarded user id is the token's; public routes open even with a garbage
  token; forged `X-User-Id` ignored), `AuthControllerTest` (token on register/login, BCrypt hash `$2a$10$`,
  identical 401 for unknown user and wrong password, 409, 400), `JwtServiceTest` (expiry with a mutable clock,
  `alg: none` rejected, short/missing secret fails fast).
- `backend/notification-service`: `StompAuthChannelInterceptorTest` → 5 tests (CONNECT without / tampered /
  expired / foreign token rejected; own topic only; SEND rejected).
- `scripts/smoke.sh` through nginx: 38 checks, including expired token signed with the real secret (and the same
  token unexpired → 200, which proves the 401 is caused by the expiry) and STOMP subscribe to another user's topic.

### 4.2 Trust boundary

```
 Internet / browser ──► nginx :80 ──► /api/** ──► gateway (verifies JWT) ──► task-service, stats-service
                                 └──► /ws ──────► notification-service (verifies JWT on CONNECT)
                       ─────────────────────────────────────────────────────────────────────────────
                       internal Docker network only: task-service, stats-service, priority-function,
                       postgres, rabbitmq, kafka (no nginx route)
```

- **Only the gateway and notification-service accept requests from outside**, and both verify the JWT.
- The gateway builds each downstream request from scratch (`ServiceClientSupport`): it sets `X-User-Id` from the
  verified principal and copies **no** client header. A browser that sends `X-User-Id: 2` with user 1's token still
  gets user 1's data (smoke check "forged X-User-Id is ignored", test `forgedUserIdHeaderIsIgnored`).
- task-service and stats-service trust `X-User-Id` **because nginx cannot reach them**: `/tasks`, `/stats/1` and
  `/actuator/health` on port 80 are answered by the shell (`text/html`), and the Spring services publish no host port
  (`docker compose port task-service 8081` finds no published port). The smoke test checks this.
- In production the boundary would also be enforced by the network (separate internal network, mTLS or a
  service mesh) instead of only by not routing to it.

### 4.3 Where and why this system deviates from the skill

The skill is written for one Spring Boot application. The adaptations for the microservice architecture:

| Skill says | Here | Why |
|---|---|---|
| Remove `X-User-Id` entirely and use `@AuthenticationPrincipal` everywhere | The **gateway** uses `@AuthenticationPrincipal`; internal services still read `X-User-Id` | The JWT stops at the gateway (single verification point). The header now carries the *verified* id on the internal hop and can no longer come from the client (see 4.2) |
| One application verifies its own tokens | notification-service verifies tokens too, with the same HS256 secret | The WebSocket goes directly to notification-service (not through the gateway). The skill's note applies: with RS256 it could verify without being able to issue; HS256 was kept for simplicity |
| Public routes `/api/public/**`, `/api/auth/**`, `/error` | `/api/auth/**`, `/api/ping`, `/actuator/health`, `/error` | `/api/ping` is the load-balancing demo, `/actuator/health` the Docker healthcheck |
| All errors as ProblemDetail (skill's `GlobalExceptionHandler`) | 401/403 (filter and login) are ProblemDetail; business errors stay `ApiError` | `ApiError` is the project-wide format, also produced by task-service and passed through unchanged by the gateway; the shell reads both (`message` or `detail`) |
| `SecurityConfig` in the `security` package | `config/SecurityConfig` | Project package convention |
| Register → redirect to login | Register signs the user in directly | Both return a token; the skill says either is valid |
| `api.ts` clears the session on 401 | Any 401 (shell or remote) fires the window event `auth:unauthorized`; the shell clears the session | The remotes are separate apps and do not own the session |
| Password migration step | Not needed | Passwords were already BCrypt hashes; only previously issued tokens became invalid (new secret format), so users log in again |
| Disable the H2 console | Not applicable (PostgreSQL); the analogous dev tools (RabbitMQ UI, host ports of Postgres/Kafka/function) stay open for the demo | Listed under limitations |
| Tests with a real todo controller | Gateway tests mock `TaskServiceClient`/`StatsServiceClient` (`@MockitoBean`) | The gateway has no tasks of its own; the mock lets the test assert exactly which user id is forwarded |

## 5. Communication

| From → to | Protocol | Style | Why |
|---|---|---|---|
| Browser → nginx → gateway | HTTP REST + JWT | synchronous request/response | The user waits for the result |
| Gateway → task-service / stats-service | HTTP REST + `X-User-Id` | synchronous | Status and body passed through; 503 if a service is down |
| task-service → priority-function | HTTP (FaaS) | synchronous, 2 s timeout | Non-critical: LOW on failure, the task is still created |
| task-service → RabbitMQ → notification-service | AMQP | asynchronous message | Fire-and-forget "tell the user now" |
| task-service → Kafka → stats-service | Kafka | asynchronous event stream | Durable, replayable history |
| notification-service → browser | WebSocket + STOMP | server push | Real-time, no polling |
| shell → remotes | Module Federation (`remoteEntry.js` over HTTP) + window `CustomEvent`s | runtime composition | Independent build and deploy of each UI part |

**Why both RabbitMQ and Kafka?** They solve different problems.

- **RabbitMQ** delivers a *message* to a queue. A consumer takes it, acknowledges it, and it is gone.
  Routing by key (`task.#`) decides who gets what. That fits a notification: it matters now, once, to one consumer.
- **Kafka** appends an *event* to an ordered, durable log (`task-events`, unlimited retention, on a volume).
  Consumers keep their own position and can re-read from the start. stats-service has no database: on every start
  it seeks to the beginning and rebuilds its counters, and the result is identical (verified by restarting it, and
  by re-creating the Kafka container). The key `userId` keeps all events of one user in one partition, in order.
  `StatsStore` skips already-applied offsets, so a replay never counts twice.

![Create task → notification](images/seq-create-task-notification.png)

![Create task → stats](images/seq-create-task-stats.png)

## 6. Scalability and failure behaviour

| Failure | What happens | Verified |
|---|---|---|
| One gateway stops | nginx gets a connect error/timeout (2 s), retries the other instance (`proxy_next_upstream`), then skips the dead one; tokens stay valid because both share the secret and keep no session | `docker stop` gateway-1: 4/4 pings 200 from gateway-2, smoke 38/38 |
| Gateway restarts with a new IP | nginx re-resolves service names through Docker DNS (`resolver 127.0.0.11` + `resolve`) | `docker start` gateway-1: round-robin resumes |
| priority-function down | task-service logs a warning and uses LOW after ≤ 2 s | task due today → LOW, function back → HIGH |
| RabbitMQ or Kafka down | publish failure is logged, the REST call still succeeds (best effort) | by design (`TaskEventPublisher`) |
| stats-service restarts | state rebuilt from Kafka | same numbers before/after |
| task-service or stats-service down | gateway answers 503 `ApiError` | `GlobalExceptionHandler` |

![Load balancing and failover](images/seq-load-balancing.png)

## 7. Deployment

![Deployment](images/deployment.png)

```bash
docker compose up -d                              # infrastructure only (postgres, rabbitmq, kafka)
docker compose --profile app up -d --build        # everything → http://localhost
./scripts/smoke.sh                                # 38 end-to-end checks
docker compose --profile app down                 # stop; data stays in volumes postgres-data, kafka-data
```

- Spring services: multi-stage Dockerfile (Maven build → `eclipse-temurin:17-jre`), healthcheck on `/actuator/health`.
- Frontends: Node 26 build → nginx; the remotes are built with their public base path (`/mfe/tasks/`, `/mfe/notifications/`).
- Azure Function: `mcr.microsoft.com/azure-functions/node:4-node20`, amd64 only (runs under Rosetta on Apple Silicon).
- Start order: `depends_on` with `condition: service_healthy`.
- Configuration through environment variables (Spring relaxed binding): `SPRING_DATASOURCE_URL`, `SPRING_RABBITMQ_HOST`,
  `SPRING_KAFKA_BOOTSTRAP_SERVERS`, `SERVICES_TASK_URL`, `SERVICES_STATS_URL`, `FUNCTION_PRIORITY_URL`, `JWT_SECRET`,
  `JWT_EXPIRATION`, `INSTANCE_NAME`.

## 8. API (public, through nginx)

All endpoints except `auth`, `ping` and health need `Authorization: Bearer <token>`.

| Method | Path | Body | Responses |
|---|---|---|---|
| POST | `/api/auth/register` | `{username, password}` | 201 `{token, tokenType, expiresIn, user: {id, username}}`, 400, 409 |
| POST | `/api/auth/login` | `{username, password}` | 200 same shape, 400, 401 (identical for unknown user and wrong password) |
| GET | `/api/me` | | 200 `{id, username}`, 401 |
| GET | `/api/ping` | | 200 `{status, instance}` (which gateway answered) |
| GET | `/api/tasks` | | 200 list |
| GET | `/api/tasks/{id}` | | 200, 404 (also for other users' tasks) |
| POST | `/api/tasks` | `{title, description?, deadline?: "yyyy-MM-dd"}` | 201 (priority from the function), 400 |
| PUT | `/api/tasks/{id}` | `{title, description?, deadline?}` | 200, 400, 404 (priority recomputed when the deadline changes) |
| PATCH | `/api/tasks/{id}/complete` | | 200, 404 |
| DELETE | `/api/tasks/{id}` | | 204, 404 |
| GET | `/api/stats` | | 200 `{userId, created, completed, deleted, active, byPriority}` |
| WS | `/ws` | STOMP `CONNECT` with `Authorization: Bearer <token>`, `SUBSCRIBE /topic/notifications/{userId}` | `MESSAGE` `{type, taskId, userId, title, message, timestamp}` |

Errors: `ApiError {status, error, message, fieldErrors, timestamp}`; 401/403 as ProblemDetail
`{title, status, detail, instance}`. A backend service that is down → 503.

## 9. Limitations

- **No server-side logout or revocation**: a stolen token is valid until it expires (60 min). Logout only deletes the
  browser copy. Refresh tokens or a deny-list would be separate work.
- **Token in localStorage**: readable by any XSS bug (React escapes output; no `dangerouslySetInnerHTML` is used).
  An `HttpOnly` cookie would need CSRF protection.
- **Shared HS256 secret** in three services: notification-service could also *issue* tokens. RS256 (private key only
  in the gateway) would fix that.
- **WebSocket is authenticated once** at CONNECT: an open connection survives the token's expiry.
- **Internal services trust `X-User-Id`**: safe only because nothing outside the Docker network can reach them.
  Host ports of Postgres, RabbitMQ (incl. the management UI with guest/guest), Kafka and the function are published
  for development and the demo and would be closed in production; the function itself is anonymous.
- **Dev secret default** in the configuration (a warning is logged); set `JWT_SECRET=$(openssl rand -base64 48)`.
- No rate limiting on login; registration's 409 reveals taken usernames.
- stats-service state is in memory and assumes a single instance; `ddl-auto=update` instead of migrations;
  gateway and task-service share one database (separate tables).
- Plain HTTP on localhost; TLS would terminate at nginx in a real deployment.
