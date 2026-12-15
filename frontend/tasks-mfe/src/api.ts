import { EVENTS, type RemoteProps, type Task, type TaskInput } from './types.ts'

export class ApiError extends Error {
  readonly status: number
  readonly fieldErrors: Record<string, string>

  constructor(status: number, message: string, fieldErrors: Record<string, string> = {}) {
    super(message)
    this.status = status
    this.fieldErrors = fieldErrors
  }
}

/** REST client for /api/tasks. A 401 is reported to the shell via the auth:unauthorized event. */
export function createTasksApi({ token, apiBaseUrl }: RemoteProps) {
  async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
    const headers = new Headers(init.headers)
    headers.set('Authorization', `Bearer ${token}`)
    if (init.body) headers.set('Content-Type', 'application/json')
    const response = await fetch(`${apiBaseUrl}/api/tasks${path}`, { ...init, headers })
    if (response.status === 401) {
      window.dispatchEvent(new CustomEvent(EVENTS.unauthorized))
    }
    if (!response.ok) {
      const body = await response.json().catch(() => null)
      throw new ApiError(response.status, body?.message ?? `Request failed (${response.status})`, body?.fieldErrors ?? {})
    }
    return (response.status === 204 ? undefined : await response.json()) as T
  }

  return {
    list: () => request<Task[]>(''),
    create: (input: TaskInput) => request<Task>('', { method: 'POST', body: JSON.stringify(input) }),
    update: (id: number, input: TaskInput) => request<Task>(`/${id}`, { method: 'PUT', body: JSON.stringify(input) }),
    complete: (id: number) => request<Task>(`/${id}/complete`, { method: 'PATCH' }),
    remove: (id: number) => request<void>(`/${id}`, { method: 'DELETE' }),
  }
}

export type TasksApi = ReturnType<typeof createTasksApi>

export function errorMessage(err: unknown): string {
  if (err instanceof ApiError) {
    const fields = Object.entries(err.fieldErrors).map(([f, m]) => `${f} ${m}`)
    return fields.length ? fields.join(', ') : err.message
  }
  return 'Cannot reach the server'
}
