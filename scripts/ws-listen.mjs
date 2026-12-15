#!/usr/bin/env node
// Minimal STOMP-over-WebSocket client (no dependencies, Node 22+ built-in WebSocket).
// Connects with a JWT, subscribes to the user's notification topic and prints every notification.
//
//   node scripts/ws-listen.mjs <jwt> [--url ws://localhost/ws] [--count N] [--timeout SECONDS] [--topic /topic/...]
//
// Exit code: 0 when --count notifications were received, 1 on STOMP ERROR / timeout.

const args = process.argv.slice(2);
const token = args[0];
const opt = (name, def) => {
  const i = args.indexOf(`--${name}`);
  return i >= 0 ? args[i + 1] : def;
};
if (!token) {
  console.error('usage: node scripts/ws-listen.mjs <jwt> [--url ws://localhost/ws] [--count N] [--timeout S] [--topic T]');
  process.exit(2);
}

const url = opt('url', 'ws://localhost/ws');
const count = Number(opt('count', '0'));
const timeout = Number(opt('timeout', '0'));
// The user id is the JWT "sub" claim
const userId = JSON.parse(Buffer.from(token.split('.')[1], 'base64url').toString()).sub;
const topic = opt('topic', `/topic/notifications/${userId}`);

// A STOMP frame is: COMMAND \n headers \n\n body \0
const frame = (command, headers = {}, body = '') =>
  `${command}\n${Object.entries(headers).map(([k, v]) => `${k}:${v}`).join('\n')}\n\n${body}\0`;

let received = 0;
const ws = new WebSocket(url);

ws.onopen = () => ws.send(frame('CONNECT', {
  'accept-version': '1.2',
  host: 'localhost',
  'heart-beat': '0,0',
  Authorization: `Bearer ${token}`,
}));

ws.onmessage = (event) => {
  for (const raw of String(event.data).split('\0')) {
    if (!raw.trim()) continue;
    const [head, ...rest] = raw.split('\n\n');
    const command = head.split('\n')[0];
    const body = rest.join('\n\n');
    if (command === 'CONNECTED') {
      ws.send(frame('SUBSCRIBE', { id: 'sub-0', destination: topic }));
      console.log(`connected, subscribed to ${topic}`);
    } else if (command === 'MESSAGE') {
      console.log(`notification: ${body}`);
      if (count && ++received >= count) {
        ws.close();
        process.exit(0);
      }
    } else if (command === 'ERROR') {
      const message = head.split('\n').find((h) => h.startsWith('message:'));
      console.log(`STOMP ERROR ${message ?? ''} ${body}`.trim());
      process.exit(1);
    }
  }
};

ws.onclose = () => {
  if (count && received < count) {
    console.log('connection closed');
    process.exit(1);
  }
};

if (timeout) {
  setTimeout(() => {
    console.log(`timeout: received ${received}/${count} notifications`);
    process.exit(1);
  }, timeout * 1000);
}
