/** Props passed by the shell (same contract as shell/src/types.ts). */
export type RemoteProps = {
  token: string
  userId: number
  apiBaseUrl: string
}

/** Pushed by notification-service on /topic/notifications/{userId}. */
export type TaskNotification = {
  type: 'TASK_CREATED' | 'TASK_UPDATED' | 'TASK_COMPLETED' | 'TASK_DELETED'
  taskId: number
  userId: number
  title: string
  message: string
  timestamp: string
}

/** GET /api/stats (stats-service, rebuilt from Kafka). */
export type Stats = {
  userId: number
  created: number
  completed: number
  deleted: number
  active: number
  byPriority: Record<'HIGH' | 'MEDIUM' | 'LOW', number>
}

export const EVENTS = {
  tasksChanged: 'tasks:changed',
  unauthorized: 'auth:unauthorized',
} as const
