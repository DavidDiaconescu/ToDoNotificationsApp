/** Contract between the shell (host) and the remote micro-frontends. */
export type RemoteProps = {
  token: string
  userId: number
  /** '' = same origin (requests go to /api/... through nginx or the Vite dev proxy) */
  apiBaseUrl: string
}

/**
 * The client-side session: the JWT returned by login/register plus the user it belongs to.
 * The server trusts only the token's signature, never the userId stored here.
 */
export type Session = {
  token: string
  /** Epoch milliseconds after which the gateway no longer accepts the token. */
  expiresAt: number
  userId: number
  username: string
}

/**
 * Cross micro-frontend events (window CustomEvents):
 * - tasks:changed      fired by notifications-mfe when a notification arrives; tasks-mfe reloads its list
 * - auth:unauthorized  fired by any remote that gets a 401; the shell logs the user out
 */
export const EVENTS = {
  tasksChanged: 'tasks:changed',
  unauthorized: 'auth:unauthorized',
} as const
