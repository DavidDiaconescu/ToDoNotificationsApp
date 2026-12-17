import type { Session } from '../types.ts'

/**
 * Stored in localStorage so it survives reloads. Trade-off: any script running on the page
 * (an XSS bug) can read it. The alternative is an httpOnly cookie, which needs CSRF protection.
 */
const KEY = 'todo.session'

/** The stored session, or null when there is none, it is corrupt, or the token has expired. */
export function loadSession(): Session | null {
  try {
    const raw = localStorage.getItem(KEY)
    const s = raw ? (JSON.parse(raw) as Partial<Session>) : null
    if (
      s &&
      typeof s.token === 'string' &&
      typeof s.expiresAt === 'number' &&
      typeof s.userId === 'number' &&
      typeof s.username === 'string' &&
      s.expiresAt > Date.now() // an expired token is useless: the gateway would answer 401
    ) {
      return s as Session
    }
  } catch {
    // corrupt value: treat as logged out
  }
  return null
}

export function saveSession(session: Session) {
  localStorage.setItem(KEY, JSON.stringify(session))
}

export function clearSession() {
  localStorage.removeItem(KEY)
}
