import type { Task } from './types.ts'

/** Open tasks first, then by deadline (tasks without deadline last), then newest first. */
export function sortTasks(tasks: Task[]): Task[] {
  return [...tasks].sort((a, b) => {
    if (a.completed !== b.completed) return a.completed ? 1 : -1
    if (a.deadline !== b.deadline) {
      if (!a.deadline) return 1
      if (!b.deadline) return -1
      return a.deadline.localeCompare(b.deadline)
    }
    return b.createdAt.localeCompare(a.createdAt)
  })
}
