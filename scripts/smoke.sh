#!/usr/bin/env bash
# End-to-end smoke test through nginx (the single public entry point).
#   register -> login -> create -> list -> complete -> stats -> delete -> stats
#   + JWT checks from the jwt-auth-spring-boot skill (401 without / with tampered / with expired token,
#     same 401 for unknown user and wrong password, forged X-User-Id ignored, internal services unreachable)
#   + WebSocket handshake, and (if Node.js is installed) a live STOMP notification and the own-topic rule
# Usage: scripts/smoke.sh [base-url]        (default http://localhost)
# Requires: curl, python3; optional: node 22+ (WebSocket checks)
# The expired-token check signs a token itself, so it needs the same JWT_SECRET as the gateways
# (defaults to the development secret from docker-compose.yml).
set -uo pipefail
SCRIPT_DIR=$(cd "$(dirname "$0")" && pwd)

BASE=${1:-http://localhost}
USER_NAME="smoke$(date +%s)"
PASSWORD="secret123"
FAILURES=0

green() { printf '\033[32m%s\033[0m\n' "$*"; }
red() { printf '\033[31m%s\033[0m\n' "$*"; }
json() { python3 -c "import sys, json; d = json.load(sys.stdin); print($1)"; }

# check <description> <expected> <actual>
check() {
  if [ "$2" == "$3" ]; then green "  PASS  $1 ($3)"; else red "  FAIL  $1: expected '$2', got '$3'"; FAILURES=$((FAILURES + 1)); fi
}

# call <method> <path> [json-body] [extra curl args...] -> sets STATUS, BODY and HEADERS
call() {
  local args=(-s -D /tmp/smoke-headers.$$ -o /tmp/smoke-body.$$ -w '%{http_code}' -X "$1" "$BASE$2")
  [ -n "${TOKEN:-}" ] && args+=(-H "Authorization: Bearer $TOKEN")
  [ -n "${3:-}" ] && args+=(-H 'Content-Type: application/json' -d "$3")
  STATUS=$(curl "${args[@]}" "${@:4}")
  BODY=$(cat /tmp/smoke-body.$$ 2>/dev/null)
  HEADERS=$(tr -d '\r' < /tmp/smoke-headers.$$ 2>/dev/null)
}
# with_token <jwt> <call args...>: one call with a different token (bash dynamic scoping of "local")
with_token() { local TOKEN=$1; shift; call "$@"; }
header() { echo "$HEADERS" | grep -i "^$1:" | head -1 | cut -d' ' -f2-; }

# sign_jwt <user-id> <exp-offset-seconds>: an HS256 token signed with JWT_SECRET (to test expiry)
JWT_SECRET=${JWT_SECRET:-ZGV2LW9ubHktand0LXNlY3JldC1ETy1OT1QtVVNFLUlOLVBST0RVQ1RJT04hIQ==}
sign_jwt() {
  python3 - "$JWT_SECRET" "$1" "$2" <<'PY'
import base64, hashlib, hmac, json, sys, time
key, sub, offset = base64.b64decode(sys.argv[1]), sys.argv[2], int(sys.argv[3])
b64 = lambda raw: base64.urlsafe_b64encode(raw).rstrip(b"=").decode()
now = int(time.time())
head = b64(json.dumps({"alg": "HS256"}).encode())
body = b64(json.dumps({"sub": sub, "username": "smoke", "iat": now - 7200, "exp": now + offset}).encode())
sig = b64(hmac.new(key, f"{head}.{body}".encode(), hashlib.sha256).digest())
print(f"{head}.{body}.{sig}")
PY
}

# Stats are updated asynchronously (Kafka) -> poll until the expected value appears
wait_stat() {
  local field=$1 expected=$2 value=""
  for _ in $(seq 1 20); do
    call GET /api/stats
    value=$(echo "$BODY" | json "d['$field']" 2>/dev/null)
    [ "$value" == "$expected" ] && break
    sleep 0.5
  done
  check "stats.$field" "$expected" "$value"
}

echo "Smoke test against $BASE (user $USER_NAME)"

echo "1. ping (public, load balanced)"
call GET /api/ping
check "GET /api/ping status" 200 "$STATUS"

echo "2. protected endpoint without token"
call GET /api/tasks
check "GET /api/tasks without JWT" 401 "$STATUS"
check "401 header WWW-Authenticate" "Bearer" "$(header WWW-Authenticate)"
check "401 body is ProblemDetail" "application/problem+json" "$(header Content-Type)"
call GET /api/tasks "" -H 'Authorization: Bearer abc.def.ghi'
check "GET /api/tasks with garbage JWT" 401 "$STATUS"
check "401 header for a bad token" 'Bearer error="invalid_token"' "$(header WWW-Authenticate)"
call GET /api/ping "" -H 'Authorization: Bearer abc.def.ghi'
check "public route ignores a bad token" 200 "$STATUS"

echo "3. register"
call POST /api/auth/register "{\"username\":\"$USER_NAME\",\"password\":\"$PASSWORD\"}"
check "POST /api/auth/register" 201 "$STATUS"
call POST /api/auth/register "{\"username\":\"$USER_NAME\",\"password\":\"$PASSWORD\"}"
check "duplicate register" 409 "$STATUS"

echo "4. login"
call POST /api/auth/login "{\"username\":\"$USER_NAME\",\"password\":\"wrong-password\"}"
check "login with wrong password" 401 "$STATUS"
WRONG_PASSWORD_BODY=$BODY
call POST /api/auth/login "{\"username\":\"nobody$USER_NAME\",\"password\":\"wrong-password\"}"
check "login with unknown user" 401 "$STATUS"
check "same 401 body for unknown user and wrong password" "$WRONG_PASSWORD_BODY" "$BODY"
call POST /api/auth/login "{\"username\":\"$USER_NAME\",\"password\":\"$PASSWORD\"}"
check "POST /api/auth/login" 200 "$STATUS"
TOKEN=$(echo "$BODY" | json "d['token']")
USER_ID=$(echo "$BODY" | json "d['user']['id']")
check "token type" Bearer "$(echo "$BODY" | json "d['tokenType']")"

echo "4b. token checks (signature + expiry)"
call GET /api/tasks
check "GET /api/tasks with valid JWT" 200 "$STATUS"
with_token "${TOKEN%?}x" GET /api/tasks
check "tampered signature" 401 "$STATUS"
with_token "$(sign_jwt "$USER_ID" -60)" GET /api/tasks
check "expired token (valid signature)" 401 "$STATUS"
with_token "$(sign_jwt "$USER_ID" 600)" GET /api/tasks
check "same self-signed token, not expired (proves the 401 above is the expiry)" 200 "$STATUS"

echo "5. WebSocket"
WS_STATUS=$(curl -s -o /dev/null -w '%{http_code}' --http1.1 --max-time 3 -H 'Connection: Upgrade' -H 'Upgrade: websocket' \
  -H 'Sec-WebSocket-Version: 13' -H 'Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==' "$BASE/ws")
check "WebSocket handshake /ws" 101 "$WS_STATUS"
WS_LOG=/tmp/smoke-ws.$$
if command -v node >/dev/null; then
  # listen for 1 notification in the background (RabbitMQ -> notification-service -> STOMP)
  node "$SCRIPT_DIR/ws-listen.mjs" "$TOKEN" --url "$(echo "$BASE" | sed 's/^http/ws/')/ws" --count 1 --timeout 15 > "$WS_LOG" 2>&1 &
  WS_PID=$!
  sleep 1.5
fi

echo "6. create task (deadline today -> FaaS computes HIGH)"
call POST /api/tasks "{\"title\":\"Smoke test task\",\"description\":\"created by smoke.sh\",\"deadline\":\"$(date +%F)\"}"
check "POST /api/tasks" 201 "$STATUS"
TASK_ID=$(echo "$BODY" | json "d['id']")
check "priority from Azure Function" HIGH "$(echo "$BODY" | json "d['priority']")"
call POST /api/tasks '{"title":""}'
check "validation error" 400 "$STATUS"
if [ -n "${WS_PID:-}" ]; then
  wait "$WS_PID"; WS_EXIT=$?
  check "live notification received over WebSocket" 0 "$WS_EXIT"
  grep notification: "$WS_LOG" | sed 's/^/        /'
  rm -f "$WS_LOG"
fi

echo "7. list"
call GET /api/tasks
check "GET /api/tasks" 200 "$STATUS"
check "list contains the task" 1 "$(echo "$BODY" | json "len([t for t in d if t['id'] == $TASK_ID])")"

echo "7b. trust boundary"
OTHER_TOKEN=$(curl -s -X POST "$BASE/api/auth/register" -H 'Content-Type: application/json' \
  -d "{\"username\":\"other$USER_NAME\",\"password\":\"$PASSWORD\"}" | json "d['token']")
with_token "$OTHER_TOKEN" GET /api/tasks "" -H "X-User-Id: $USER_ID"
check "forged X-User-Id is ignored (other user sees none of our tasks)" 0 "$(echo "$BODY" | json "len([t for t in d if t['id'] == $TASK_ID])")"
with_token "$OTHER_TOKEN" GET "/api/tasks/$TASK_ID" "" -H "X-User-Id: $USER_ID"
check "other user cannot read our task, even with forged X-User-Id" 404 "$STATUS"
call GET /tasks "" -H "X-User-Id: $USER_ID"
check "task-service not reachable through nginx (/tasks is the web app)" "text/html" "$(header Content-Type)"
if command -v node >/dev/null; then
  node "$SCRIPT_DIR/ws-listen.mjs" "$TOKEN" --url "$(echo "$BASE" | sed 's/^http/ws/')/ws" \
    --topic "/topic/notifications/999999" --count 1 --timeout 5 > "$WS_LOG" 2>&1
  check "STOMP subscribe to another user's topic is rejected" 1 "$(grep -c 'STOMP ERROR' "$WS_LOG")"
  rm -f "$WS_LOG"
fi

echo "8. complete"
call PATCH "/api/tasks/$TASK_ID/complete"
check "PATCH /api/tasks/{id}/complete" 200 "$STATUS"
check "task completed" True "$(echo "$BODY" | json "d['completed']")"

echo "9. stats (Kafka -> stats-service)"
wait_stat created 1
wait_stat completed 1
wait_stat active 0

echo "10. delete"
call DELETE "/api/tasks/$TASK_ID"
check "DELETE /api/tasks/{id}" 204 "$STATUS"
call GET "/api/tasks/$TASK_ID"
check "deleted task is gone" 404 "$STATUS"
wait_stat deleted 1

rm -f /tmp/smoke-body.$$ /tmp/smoke-headers.$$
echo
if [ "$FAILURES" -eq 0 ]; then green "ALL CHECKS PASSED"; else red "$FAILURES CHECK(S) FAILED"; exit 1; fi
