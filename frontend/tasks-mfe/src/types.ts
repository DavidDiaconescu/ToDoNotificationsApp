/** Props passed by the shell (same contract as shell/src/types.ts). */
export type RemoteProps = {
  token: string
  userId: number
  apiBaseUrl: string
}

export type Priority = 'LOW' | 'MEDIUM' | 'HIGH'

export type Task = {
  id: number
  userId: number
  title: string
  description: string | null
  deadline: string | null // yyyy-MM-dd
  priority: Priority
  completed: boolean
  createdAt: string
  updatedAt: string
}

export type TaskInput = {
  title: string
  description: string | null
  deadline: string | null
}

export const EVENTS = {
  tasksChanged: 'tasks:changed',
  unauthorized: 'auth:unauthorized',
} as const
