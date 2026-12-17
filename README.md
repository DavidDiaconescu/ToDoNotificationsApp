# TODO Notifications App

A small TODO app with real-time notifications, built to demonstrate a **microservices architecture**:
a load balancer in front of two API gateway instances (JWT), three internal Spring Boot services,
a serverless function (Azure Functions), a message broker (RabbitMQ), event streaming (Kafka),
and a micro-frontend web app (Module Federation) that receives server-side notifications over WebSocket/STOMP.
Everything runs with Docker Compose.

![Web app](docs/images/app.png)

## Architecture

![Container diagram](docs/images/container.png)

| Flow | Path |
|---|---|
| Login | browser → nginx → gateway → Postgres (`app_user`, BCrypt) → JWT (HS256, 60 min) |
| Create task | browser → nginx → gateway (JWT → `X-User-Id`) → task-service → **Azure Function** `computePriority` → Postgres |
| Notification | task-service → **RabbitMQ** `task.notifications` → `notifications.queue` → notification-service → **WebSocket/STOMP** `/topic/notifications/{userId}` → browser |
| Statistics | task-service → **Kafka** `task-events` (key = userId) → stats-service (in-memory, replayed from the log on start) → `GET /api/stats` |

**Why both RabbitMQ and Kafka?** RabbitMQ delivers a *message* to a queue; it is consumed once and gone, which is exactly
what a "notify the user now" message needs. Kafka keeps an ordered, durable *log of events* that any consumer can
re-read. stats-service keeps no database: on every start it replays `task-events` from the beginning and rebuilds
its counters.

Full architecture documentation (requirements mapping, security and trust boundary, RabbitMQ vs Kafka, failure
behaviour, limitations): **[docs/DOCUMENTATION.md](docs/DOCUMENTATION.md)**. Presentation runbook: [docs/DEMO.md](docs/DEMO.md).

More diagrams (PlantUML sources in `docs/c4` and `docs/uml`, rendered as PNG and SVG in `docs/images`):
[system context](docs/images/system-context.png) ·
[containers](docs/images/container.png) ·
[gateway components](docs/images/component-gateway.png) ·
[task-service components](docs/images/component-task-service.png) ·
[login sequence](docs/images/seq-login.png) ·
[create task → notification](docs/images/seq-create-task-notification.png) ·
[create task → stats](docs/images/seq-create-task-stats.png) ·
[load balancing / failover](docs/images/seq-load-balancing.png) ·
[deployment](docs/images/deployment.png) ·
[task-service classes](docs/images/class-task-service.png)

## Run

Prerequisites: Docker Desktop. For development outside Docker you also need Java 17, Node 22+ and Azure Functions Core Tools 4.

### Full system (everything in Docker)

```bash
docker compose --profile app up -d --build     # first build takes a few minutes
open http://localhost                           # register, then add tasks
./scripts/smoke.sh                              # end-to-end test (38 checks)
docker compose --profile app down               # stop (data stays in the postgres volume)
```

### Development mode (infrastructure in Docker, services from the IDE)

```bash
docker compose up -d                            # Postgres, RabbitMQ, Kafka only
# run the Spring Boot apps from IntelliJ (or java -jar target/*.jar):
#   gateway 8080, task-service 8081, notification-service 8082, stats-service 8083
cd function/priority-function && func start     # Azure Function on :7071
cd frontend/tasks-mfe && npm run dev            # :5174
cd frontend/notifications-mfe && npm run dev    # :5175
cd frontend/shell && npm run dev                # :5173, proxies /api -> :8080 and /ws -> :8082
```

If port 8080 is taken on your machine, start the gateway with `--server.port=18080` and the shell with
`API_TARGET=http://localhost:18080 npm run dev`. To run the shell dev server against the full Docker system,
use `API_TARGET=http://localhost WS_TARGET=http://localhost npm run dev`.

## URLs

| URL | What |
|---|---|
| http://localhost | Web app (nginx → shell + micro-frontends) |
| http://localhost/api/... | REST API (nginx → gateway-1 / gateway-2) |
| ws://localhost/ws | STOMP endpoint (nginx → notification-service) |
| http://localhost:7071/api/computePriority?deadline=2026-12-31T12:00:00Z | Azure Function (direct) |
| http://localhost:15672 | RabbitMQ management UI (guest / guest) |
| localhost:5433 | PostgreSQL (db / user / password: `todo`). Host port 5433, override with `POSTGRES_PORT` |
| localhost:9092 | Kafka (from the host; containers use `kafka:19092`) |

## REST API (public, through nginx)

All endpoints except `auth`, `ping` and health need `Authorization: Bearer <token>`. Errors are JSON:
`{status, error, message, fieldErrors, timestamp}`; authentication errors (401/403) are RFC 9457 ProblemDetail
`{title, status, detail, instance}` with `WWW-Authenticate: Bearer` (or `Bearer error="invalid_token"` when a bad token was sent).

| Method | Path | Body | Responses |
|---|---|---|---|
| POST | `/api/auth/register` | `{username, password}` | 201 `{token, tokenType, expiresIn, user: {id, username}}`, 400, 409 |
| POST | `/api/auth/login` | `{username, password}` | 200 `{token, tokenType, expiresIn, user: {id, username}}`, 400, 401 (same body for unknown user and wrong password) |
| GET | `/api/me` | | 200 `{id, username}`, 401 |
| GET | `/api/ping` | | 200 `{status, instance}` (shows which gateway answered) |
| GET | `/api/tasks` | | 200 list (open first, then by deadline) |
| GET | `/api/tasks/{id}` | | 200, 404 |
| POST | `/api/tasks` | `{title, description?, deadline?: "yyyy-MM-dd"}` | 201 (priority computed by the FaaS), 400 |
| PUT | `/api/tasks/{id}` | `{title, description?, deadline?}` | 200, 400, 404 (priority recomputed if the deadline changes) |
| PATCH | `/api/tasks/{id}/complete` | | 200, 404 |
| DELETE | `/api/tasks/{id}` | | 204, 404 |
| GET | `/api/stats` | | 200 `{created, completed, deleted, active, byPriority}` |

Tasks of other users answer 404. If a backend service is down, the gateway answers 503.

WebSocket: connect to `/ws`, send STOMP `CONNECT` with header `Authorization: Bearer <token>`, then
`SUBSCRIBE /topic/notifications/{userId}` (only your own topic is allowed). Try it with
`node scripts/ws-listen.mjs <token>`.

## 5-minute demo script

Start with `docker compose --profile app up -d --build` before the presentation.

1. **Containers (30s)**: `docker compose --profile app ps` shows 13 containers: nginx, 2 gateways, 3 services, the function, 3 frontends, Postgres, RabbitMQ, Kafka.
2. **Web app and micro-frontends (1 min)**: open http://localhost and register. The shell (host) handles login and layout. The Tasks and Notifications panels are separately built and deployed apps loaded at runtime: in DevTools → Network you can see `/mfe/tasks/remoteEntry.js` and `/mfe/notifications/remoteEntry.js`.
3. **Secured REST (30s)**:
   ```bash
   curl -i http://localhost/api/tasks                      # 401
   TOKEN=$(curl -s -H 'Content-Type: application/json' -d '{"username":"<user>","password":"<pw>"}' \
     http://localhost/api/auth/login | python3 -c 'import sys,json;print(json.load(sys.stdin)["token"])')
   curl -s -H "Authorization: Bearer $TOKEN" http://localhost/api/tasks
   ```
4. **FaaS (45s)**: add a task due today → **HIGH**, in 2 days → **MEDIUM**, next week → **LOW**. Call the function directly: `curl "http://localhost:7071/api/computePriority?deadline=2026-12-31T12:00:00Z"`. Resilience: `docker compose --profile app stop priority-function`, add a task → LOW (fallback, see `docker compose logs task-service`), then `start` it again.
5. **RabbitMQ + WebSocket notifications (45s)**: open the app in two browser windows with the same user. Create or complete a task in one, and the other shows a toast, the notification list and the reloaded task list. RabbitMQ UI (http://localhost:15672 → Exchanges → `task.notifications`, Queues → `notifications.queue`) shows the message rates.
6. **Kafka (45s)**: the statistics panel updates after each change. Restart the consumer and show that the state is rebuilt from the event log:
   ```bash
   docker compose --profile app restart stats-service
   curl -s -H "Authorization: Bearer $TOKEN" http://localhost/api/stats   # same numbers as before
   docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:19092 \
     --topic task-events --from-beginning --property print.key=true --timeout-ms 3000
   ```
7. **Load balancer (30s)**:
   ```bash
   for i in 1 2 3 4 5 6; do curl -s http://localhost/api/ping; echo; done   # gateway-1, gateway-2, ...
   docker compose --profile app stop gateway-1                              # the app keeps working
   for i in 1 2 3; do curl -s http://localhost/api/ping; echo; done         # only gateway-2
   docker compose --profile app start gateway-1
   ```
8. **Documentation (15s)**: `docs/images` has the C4 diagrams (context, containers, gateway and task-service components), the sequence diagrams and the class diagram. Finish with `./scripts/smoke.sh`.

## Project structure

```
backend/           Spring Boot 4 (Java 17) services: gateway, task-service, notification-service, stats-service
function/          Azure Functions (Node) priority-function
frontend/          shell (host), tasks-mfe, notifications-mfe (React + Vite + Module Federation)
nginx/nginx.conf   load balancer / reverse proxy
docs/              C4 + UML (PlantUML) and rendered PNGs
scripts/           smoke.sh (E2E test), ws-listen.mjs (STOMP client), render-docs.sh (diagrams -> PNG)
```

Re-render the diagrams after changing them: `./scripts/render-docs.sh` (uses the `plantuml/plantuml` Docker image).
