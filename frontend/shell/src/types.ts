/** Contract between the shell (host) and the remote micro-frontends. */
export type RemoteProps = {
  token: string
  userId: number
  /** '' = same origin (requests go to /api/... through nginx or the Vite dev proxy) */
  apiBaseUrl: string
}

export type Session = {
  token: string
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
