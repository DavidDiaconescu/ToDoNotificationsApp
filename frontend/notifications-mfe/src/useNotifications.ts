import { Client } from '@stomp/stompjs'
import { useEffect, useRef, useState } from 'react'
import { webSocketUrl } from './api.ts'
import { EVENTS, type RemoteProps, type TaskNotification } from './types.ts'

export type ConnectionStatus = 'connecting' | 'connected' | 'reconnecting'

/**
 * STOMP over WebSocket: connect to /ws with the JWT in the CONNECT frame (browsers cannot add headers
 * to the WebSocket handshake), subscribe to this user's topic, reconnect automatically.
 */
export function useNotifications({ token, userId, apiBaseUrl }: RemoteProps, onNotification: (n: TaskNotification) => void) {
  const [status, setStatus] = useState<ConnectionStatus>('connecting')
  const callback = useRef(onNotification)

  useEffect(() => {
    callback.current = onNotification
  }, [onNotification])

  useEffect(() => {
    const client = new Client({
      brokerURL: webSocketUrl(apiBaseUrl),
      connectHeaders: { Authorization: `Bearer ${token}` },
      reconnectDelay: 3000,
      onConnect: () => {
        setStatus('connected')
        client.subscribe(`/topic/notifications/${userId}`, (message) => {
          callback.current(JSON.parse(message.body) as TaskNotification)
        })
      },
      onStompError: (frame) => {
        // The server rejects the CONNECT when the JWT is invalid or expired -> end the session
        if (frame.headers.message?.includes('token')) {
          window.dispatchEvent(new CustomEvent(EVENTS.unauthorized))
        }
      },
      onWebSocketClose: () => setStatus('reconnecting'),
    })
    client.activate()
    return () => {
      client.deactivate()
    }
  }, [token, userId, apiBaseUrl])

  return status
}
