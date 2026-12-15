#!/usr/bin/env bash
# End-to-end smoke test through nginx (the single public entry point).
#   register -> login -> create -> list -> complete -> stats -> delete -> stats
#   + WebSocket handshake, and (if Node.js is installed) a live STOMP notification
# Usage: scripts/smoke.sh [base-url]        (default http://localhost)
# Requires: curl, python3 (JSON parsing); optional: node 22+ (notification check)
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

# call <method> <path> [json-body] -> sets STATUS and BODY
call() {
  local args=(-s -o /tmp/smoke-body.$$ -w '%{http_code}' -X "$1" "$BASE$2")
  [ -n "${TOKEN:-}" ] && args+=(-H "Authorization: Bearer $TOKEN")
  [ -n "${3:-}" ] && args+=(-H 'Content-Type: application/json' -d "$3")
  STATUS=$(curl "${args[@]}")
  BODY=$(cat /tmp/smoke-body.$$ 2>/dev/null)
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

echo "3. register"
call POST /api/auth/register "{\"username\":\"$USER_NAME\",\"password\":\"$PASSWORD\"}"
check "POST /api/auth/register" 201 "$STATUS"
call POST /api/auth/register "{\"username\":\"$USER_NAME\",\"password\":\"$PASSWORD\"}"
check "duplicate register" 409 "$STATUS"

echo "4. login"
call POST /api/auth/login "{\"username\":\"$USER_NAME\",\"password\":\"wrong-password\"}"
check "login with wrong password" 401 "$STATUS"
call POST /api/auth/login "{\"username\":\"$USER_NAME\",\"password\":\"$PASSWORD\"}"
check "POST /api/auth/login" 200 "$STATUS"
TOKEN=$(echo "$BODY" | json "d['token']")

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

rm -f /tmp/smoke-body.$$
echo
if [ "$FAILURES" -eq 0 ]; then green "ALL CHECKS PASSED"; else red "$FAILURES CHECK(S) FAILED"; exit 1; fi
