import { loadSession } from './auth/session.ts'
import { EVENTS, type Session } from './types.ts'

export const API_BASE_URL = ''

export class ApiError extends Error {
  readonly status: number
  readonly fieldErrors: Record<string, string>

  constructor(status: number, message: string, fieldErrors: Record<string, string> = {}) {
    super(message)
    this.status = status
    this.fieldErrors = fieldErrors
  }
}

/**
 * fetch wrapper: JSON in/out, adds "Authorization: Bearer <jwt>" when logged in,
 * and on 401 for an authenticated call fires auth:unauthorized (the shell then shows the login page).
 */
export async function apiFetch<T>(path: string, init: RequestInit = {}): Promise<T> {
  const session = loadSession()
  const headers = new Headers(init.headers)
  if (init.body) headers.set('Content-Type', 'application/json')
  if (session) headers.set('Authorization', `Bearer ${session.token}`)

  const response = await fetch(`${API_BASE_URL}${path}`, { ...init, headers })
  if (response.status === 401 && session) {
    window.dispatchEvent(new CustomEvent(EVENTS.unauthorized))
  }
  if (!response.ok) {
    const body = await response.json().catch(() => null)
    throw new ApiError(response.status, body?.message ?? `Request failed (${response.status})`, body?.fieldErrors ?? {})
  }
  return (response.status === 204 ? undefined : await response.json()) as T
}

export function login(username: string, password: string) {
  return apiFetch<Session>('/api/auth/login', { method: 'POST', body: JSON.stringify({ username, password }) })
}

export function register(username: string, password: string) {
  return apiFetch<{ userId: number; username: string }>('/api/auth/register', {
    method: 'POST',
    body: JSON.stringify({ username, password }),
  })
}

export function me() {
  return apiFetch<{ userId: number; username: string }>('/api/me')
}
