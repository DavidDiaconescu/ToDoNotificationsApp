# TODO Notifications App

A simple TODO app with real-time notifications, built to show a microservices architecture:
nginx load balancer → 2 API gateway instances (JWT) → task / notification / stats services,
RabbitMQ, Kafka, an Azure Function (FaaS), and a micro-frontend web app (Module Federation) with WebSocket/STOMP notifications.

See [CLAUDE.md](CLAUDE.md) for the architecture and conventions, and `docs/` for the C4 and UML diagrams (PlantUML).

## Prerequisites

Docker Desktop. For local development, you also need Java 17, Node 22+, and Azure Functions Core Tools 4.

## Run

```bash
# Full system
docker compose --profile app up -d --build
open http://localhost                                  # shell + both micro-frontends
curl http://localhost/api/ping                         # repeat: alternates gateway-1 / gateway-2
curl "http://localhost:7071/api/computePriority?deadline=2026-12-31T12:00:00Z"
docker compose --profile app down

# Infrastructure only (for running services from the IDE)
docker compose up -d
```

| URL | What |
|---|---|
| http://localhost | Web app (nginx) |
| http://localhost/api/... | REST API (via gateways) |
| ws://localhost/ws | STOMP endpoint |
| http://localhost:15672 | RabbitMQ UI (guest/guest) |
| localhost:5433 | PostgreSQL (todo/todo/todo) |
| localhost:9092 | Kafka |

## Diagrams

Render with the IntelliJ PlantUML plugin, or with Docker:

```bash
docker run --rm -v "$PWD/docs:/data" plantuml/plantuml -tpng "/data/**/*.puml"
```
