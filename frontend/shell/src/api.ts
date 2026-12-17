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
    // ApiError {message, fieldErrors} for business errors, RFC 9457 ProblemDetail {detail} for 401/403
    const body = await response.json().catch(() => null)
    const message = body?.message ?? body?.detail ?? `Request failed (${response.status})`
    throw new ApiError(response.status, message, body?.fieldErrors ?? {})
  }
  return (response.status === 204 ? undefined : await response.json()) as T
}

/** Returned by both register and login. */
type AuthResult = {
  token: string
  tokenType: 'Bearer'
  expiresIn: number // seconds
  user: { id: number; username: string }
}

function toSession(result: AuthResult): Session {
  return {
    token: result.token,
    expiresAt: Date.now() + result.expiresIn * 1000,
    userId: result.user.id,
    username: result.user.username,
  }
}

export async function login(username: string, password: string): Promise<Session> {
  const body = JSON.stringify({ username, password })
  return toSession(await apiFetch<AuthResult>('/api/auth/login', { method: 'POST', body }))
}

/** Registration also returns a token, so the user is signed in right away. */
export async function register(username: string, password: string): Promise<Session> {
  const body = JSON.stringify({ username, password })
  return toSession(await apiFetch<AuthResult>('/api/auth/register', { method: 'POST', body }))
}

export function me() {
  return apiFetch<{ id: number; username: string }>('/api/me')
}
