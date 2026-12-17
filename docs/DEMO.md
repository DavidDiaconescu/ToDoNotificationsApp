# Presentation runbook (10–12 minutes)

A script you can follow line by line. Every command was run on this machine before it was written here.
Each step has: **Do** (exact commands or clicks), **You should see**, **Say** (2–3 simple sentences).

All terminal commands are for zsh (the macOS default) and start in the project folder.

---

## Before the presentation (15 minutes before)

1. Start **Docker Desktop** and wait until it says "Engine running".
2. Start everything and run the end-to-end test:

   ```bash
   cd ~/Documents/GitHub/ToDoNotificationsApp
   docker compose --profile app up -d          # add --build if you changed code since the last build
   docker compose --profile app ps             # 13 services, the Spring ones "(healthy)"; wait ~1 min if "starting"
   ./scripts/smoke.sh                          # must end with: ALL CHECKS PASSED
   ```

3. Create the demo user (skip if it already exists; a 409 means it does):

   ```bash
   curl -s -X POST localhost/api/auth/register -H 'Content-Type: application/json' \
        -d '{"username":"demo","password":"demo1234"}'; echo
   ```

4. Open these tabs/windows:
   - Browser window A: http://localhost, logged in as `demo` / `demo1234`. Add 2–3 tasks (one due today, one in 2 days, one without a deadline).
   - Browser window B (a second window **side by side**): http://localhost, also logged in as `demo`.
   - http://localhost:15672 (RabbitMQ, user `guest`, password `guest`) → **Queues and Streams** tab.
   - `docs/images/container.png` opened in Preview.
   - https://github.com/DavidDiaconescu/jwt-auth-spring-boot-skill
   - Terminal 1 in the project folder, with the session variables prepared:

     ```bash
     cd ~/Documents/GitHub/ToDoNotificationsApp
     J='Content-Type: application/json'
     TOKEN=$(curl -s -X POST localhost/api/auth/login -H "$J" -d '{"username":"demo","password":"demo1234"}' \
             | python3 -c 'import sys,json;print(json.load(sys.stdin)["token"])')
     echo "${TOKEN:0:20}..."                    # eyJhbGciOiJIUzI1NiJ9...
     ```

   - Terminal 2 in the project folder (for Kafka).
5. Tokens expire after **60 minutes**. If you logged in more than an hour ago, log in again in both windows
   and re-run the `TOKEN=...` line. For a long rehearsal you can start with `JWT_EXPIRATION=4h docker compose --profile app up -d`.
6. Increase the terminal font size (Cmd +) so the room can read it.

---

## 1. Architecture (1 min)

**Do:** show `docs/images/container.png`.

**You should see:** the user → nginx → two gateways → internal services, RabbitMQ, Kafka, the function, and the
three frontends. The dashed "Internal only" box contains everything the browser can never reach directly.

**Say:**
- "It is a simple TODO app, but every request goes through a real microservice architecture."
- "nginx is the only entry point. It balances the API over two gateway instances. The gateway checks the user's token and calls the internal services."
- "Creating a task calls a serverless function for the priority. Then it sends a message through RabbitMQ for the live notification, and an event through Kafka for the statistics."

## 2. Login and JWT (1.5 min)

**Do** (Terminal 1):

```bash
curl -s -i localhost/api/tasks | grep -E '^HTTP|^WWW|^\{'
curl -s -o /dev/null -w '%{http_code}\n' localhost/api/tasks -H "Authorization: Bearer $TOKEN"
curl -s -o /dev/null -w '%{http_code}\n' localhost/api/tasks -H "Authorization: Bearer ${TOKEN%?}x"
python3 -c 'import sys,base64,json;p=sys.argv[1].split(".")[1];print(json.loads(base64.urlsafe_b64decode(p+"==")))' $TOKEN
```

**You should see:**
1. `HTTP/1.1 401`, `WWW-Authenticate: Bearer`, `{"title":"Unauthorized","status":401,"detail":"Authentication is required","instance":"/api/tasks"}`
2. `200`, with the token.
3. `401`, because the last character of the token was changed, so the signature no longer matches.
4. `{'sub': '…', 'username': 'demo', 'iat': …, 'exp': …}`. `exp - iat = 3600`, i.e. 60 minutes.

Then in browser window A: **DevTools (Cmd+Option+I) → Application → Local Storage → http://localhost → `todo.session`**
(token, expiresAt, userId, username). In the **Network** tab click any `tasks` request → Headers →
`Authorization: Bearer eyJ…`.

**Say:**
- "Without a token the API answers 401. With the token we get 200. If I change one character, the signature check fails and it is 401 again."
- "The token is signed with HS256. The payload is readable by anyone, but only the gateway can produce a valid signature. That is why it can trust the user id inside it."
- "The browser stores the token and sends it in the Authorization header on every call."

## 3. Load balancing and failover (1.5 min)

**Do** (Terminal 1):

```bash
for i in 1 2 3 4; do curl -s localhost/api/ping; echo; done
docker stop todo-notifications-gateway-1-1
for i in 1 2 3 4; do curl -s localhost/api/ping; echo; done
curl -s -o /dev/null -w '%{http_code}\n' localhost/api/tasks -H "Authorization: Bearer $TOKEN"
docker start todo-notifications-gateway-1-1
```

Optionally, while gateway-1 is stopped, create a task in browser window A: it still works.

**You should see:** `gateway-1, gateway-2, gateway-1, gateway-2`. After the stop: 4 × `gateway-2`, the first
answer a little slower (about 2 s), then `200` for the tasks. After `docker start` (about 15 s until healthy)
it alternates again.

**Say:**
- "nginx sends requests to the two gateways in turn: round-robin."
- "When I stop one gateway, nginx retries the request on the other one. The user only notices a short delay."
- "The same token works on both instances because they share the secret and keep no session. That is why JWT fits a load balancer: no sticky sessions."

## 4. RabbitMQ (1 min)

**Do:** RabbitMQ tab → **Queues and Streams** → click `notifications.queue`. Then add a task in browser window A
and complete another one.

**You should see:** `notifications.queue` with 1 consumer; in the queue page, the **Message rates** graph
shows a spike (publish / deliver / ack). **Exchanges** tab → `task.notifications` (type topic), bound to the
queue with routing key `task.#`.

**Say:**
- "task-service publishes a message to a topic exchange, with routing keys like task.created or task.completed."
- "notification-service consumes the queue and pushes the message to the browser over WebSocket."
- "A message is delivered once and then removed. That is what a notification needs."

## 5. Kafka (1.5 min)

**Do** (Terminal 2):

```bash
docker exec -it todo-notifications-kafka-1 /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:19092 --topic task-events --from-beginning \
  --property print.key=true --property key.separator=' | '
```

Create a task in browser window A: a new line appears. Stop with **Ctrl+C**. Then (Terminal 1):

```bash
curl -s localhost/api/stats -H "Authorization: Bearer $TOKEN"; echo
docker restart todo-notifications-stats-service-1
sleep 15; curl -s localhost/api/stats -H "Authorization: Bearer $TOKEN"; echo
```

**You should see:** lines like `5 | {"eventType":"TASK_CREATED","taskId":81,"userId":5,"priority":"HIGH",...}`
(the key before `|` is the user id). Stats before and after the restart are **identical**, e.g.
`{"userId":5,"created":4,"completed":1,"deleted":0,"active":3,...}`. If the second call fails, wait 5 seconds and retry.
The statistics panel in the browser shows the same numbers.

**Say:**
- "Kafka keeps every event in an ordered log that is never deleted. The key is the user id, so one user's events stay in order."
- "stats-service has no database: it keeps the counters in memory. When I restart it, the counters are lost. It reads the whole log again from the beginning, and the numbers come back the same."
- "That is the difference from RabbitMQ: Kafka events can be read again, by any number of consumers, at any time."

## 6. FaaS: priority and fallback (1 min)

**Do** (Terminal 1):

```bash
curl -s "localhost:7071/api/computePriority?deadline=$(date -u +%Y-%m-%d)T23:59:59Z"; echo
docker stop todo-notifications-priority-function-1
```

Create a task **due today** in browser window A, then:

```bash
docker compose logs task-service --since 2m | grep 'falling back'
docker start todo-notifications-priority-function-1
```

**You should see:** `{"deadline":"…T23:59:59Z","priority":"HIGH"}`. With the function stopped, the new task gets
a green **LOW** badge after about 2 seconds, and the log shows
`WARN … PriorityClient : Priority function unavailable (…), falling back to LOW`. Tasks created while it is up
get HIGH (today/tomorrow), MEDIUM (≤ 3 days) or LOW.

**Say:**
- "The priority is computed by an Azure Function: a small serverless function that does one thing."
- "task-service waits for it at most 2 seconds. If the function is down, the task is still created, with priority LOW, and a warning is logged."
- "A non-critical dependency must never break the main feature."

## 7. Live notifications and micro-frontends (1.5 min)

**Do:** put browser windows A and B side by side. In A: create a task, complete it, delete it.
Then in A: **DevTools → Network**, filter `remoteEntry`, reload the page (Cmd+R).

**You should see:** in **both** windows a toast and a new line in "Notifications" ("Task "…" created (priority
HIGH)"), the green **live** dot, and window B's task list updates by itself. In the Network tab:
`/mfe/tasks/remoteEntry.js` and `/mfe/notifications/remoteEntry.js` (status 200).

**Say:**
- "The server pushes notifications over WebSocket with STOMP. The browser does not ask for them. The WebSocket also checks the token, and a user can only subscribe to their own topic."
- "The page is made of three separate applications: the shell with login and layout, the tasks app, and the notifications app. Each is built and deployed as its own container."
- "The shell loads the other two at runtime with Module Federation: those are the two remoteEntry.js files. They share the token as a parameter and talk through browser events."

## 8. Containers (0.5 min)

**Do** (Terminal 1):

```bash
docker compose --profile app ps --format 'table {{.Service}}\t{{.Image}}\t{{.Status}}\t{{.Ports}}'
```

**You should see:** 13 services: nginx, gateway-1, gateway-2 (same image `todo/gateway`), task-service,
notification-service, stats-service, priority-function, shell, tasks-mfe, notifications-mfe, postgres,
rabbitmq, kafka. Only nginx (80) and the dev tools have host ports; the Spring services have none.

**Say:**
- "Every part runs in its own container, started with one docker compose command."
- "The two gateways are the same image, started twice. Scaling means adding another instance."
- "The internal services have no public port. The only way in is nginx."

## 9. Diagrams (1 min)

**Do:** open `docs/DOCUMENTATION.md` (or the images in `docs/images/`): `seq-login.png`,
`seq-create-task-notification.png`, `seq-load-balancing.png`, `deployment.png`, `component-gateway.png`.

**You should see:** C4 context, container and component diagrams; UML sequence, deployment and class diagrams.

**Say:**
- "The C4 diagrams go from the whole system down to the classes inside the gateway."
- "The sequence diagrams show the flows I just demonstrated: login, creating a task through all the services, and failover."
- "All diagrams are PlantUML text in the repository, so they are versioned with the code."

## 10. The skill (1.5 min)

**Do:**
1. GitHub tab: https://github.com/DavidDiaconescu/jwt-auth-spring-boot-skill → open `.agents/skills/jwt-auth-spring-boot/SKILL.md`.
   Point at: front matter (`name`, `description`), the three modes (Learn / Propose / Implement), the
   "Design at a glance" table, the Implement steps 1–12, the test checklist, the `references/` folder.
2. In the skill repo, the commit that added the skill:

   ```bash
   git -C ~/Documents/GitHub/ToDoClaudeSkill show --stat 78d4558
   ```

3. In this repo, the same concept applied to the microservices (the commit made by following the skill):

   ```bash
   git log --oneline -1 bf0b7ca
   git show --stat bf0b7ca | head -45
   ls .claude/skills/ && head -4 .agents/skills/jwt-auth-spring-boot/SKILL.md
   ```

**You should see:** `SKILL.md` + 3 reference files (+2132 lines). Then commit `bf0b7ca Secure gateway and WebSocket
with JWT (applied jwt-auth-spring-boot skill)` with `security/JwtProperties`, `JwtService`,
`JwtAuthenticationFilter`, `RestAuthenticationEntryPoint`, the tests, `StompAuthChannelInterceptorTest`, the shell
session files. The symlink `.claude/skills/jwt-auth-spring-boot`.

**Say:**
- "The skill teaches an AI assistant to explain, design and implement JWT authentication in Spring Boot. It has three modes: learn, propose and implement."
- "I applied it here in Implement mode. The gateway issues and verifies the tokens, the WebSocket service verifies them too, and the shell stores and sends them."
- "Where the skill was written for one application, I adapted it: the token stops at the gateway, and the internal services receive only the verified user id. DOCUMENTATION.md lists every deviation."

---

## Reset after the demo

```bash
docker compose --profile app up -d       # restarts anything you stopped
./scripts/smoke.sh                       # ALL CHECKS PASSED
```

## Likely professor questions

**Why both RabbitMQ and Kafka?**
They do different jobs. RabbitMQ delivers a message once to a consumer and then deletes it, which is right for a
notification. Kafka keeps an ordered log of events that can be read again. stats-service rebuilds its state from
that log after every restart.

**Why does stateless JWT work behind a load balancer?**
The token carries the user id and a signature. Any gateway with the same secret can check it without a database or a
session, so it does not matter which instance gets the request. With server sessions we would need sticky sessions or
a shared session store.

**What happens if the function or a gateway is down?**
Function down: task-service waits at most 2 s, uses priority LOW and logs a warning; the task is still created.
One gateway down: nginx retries on the other instance (`proxy_next_upstream`); users only see a short delay.
task-service or stats-service down: the gateway answers 503 with a JSON error.

**Why micro-frontends?**
Each part of the UI (shell, tasks, notifications) is built and deployed on its own, like the backend services.
A team can change the notifications app without rebuilding the others. The shell loads them at runtime
(Module Federation) and passes them the token.

**Why is the internal X-User-Id header safe?**
The browser cannot reach task-service or stats-service: nginx only routes `/api` to the gateway and `/ws` to
notification-service, and the internal services have no public port. The gateway builds every internal request
itself and sets X-User-Id from the verified token. A header sent by the client is never forwarded. The smoke test
checks this: a forged X-User-Id is ignored.

**What are the limitations of JWT here?**
There is no server-side logout: a stolen token is valid until it expires (60 minutes); logout only deletes the
browser copy. The token is in localStorage, so an XSS bug could read it. All three services share one HS256 secret;
RS256 would let notification-service verify tokens without being able to create them. An open WebSocket stays
connected after the token expires.

**Why is notification-service checking the token itself?**
The WebSocket goes directly from nginx to notification-service, not through the gateway. Browsers cannot add an
Authorization header to the WebSocket handshake, so the token is sent in the STOMP CONNECT frame and checked there.

**How do you know it works?**
`./scripts/smoke.sh` runs 38 end-to-end checks through nginx, including the security checks. The gateway has 20
automated tests and notification-service 5 for the token rules.
