import { EVENTS, type RemoteProps, type Stats } from './types.ts'

export async function fetchStats({ token, apiBaseUrl }: RemoteProps): Promise<Stats> {
  const response = await fetch(`${apiBaseUrl}/api/stats`, { headers: { Authorization: `Bearer ${token}` } })
  if (response.status === 401) {
    window.dispatchEvent(new CustomEvent(EVENTS.unauthorized))
  }
  if (!response.ok) {
    throw new Error(`Statistics unavailable (${response.status})`)
  }
  return response.json()
}

/** '' (same origin) -> ws(s)://<current host>/ws ; 'http://host' -> 'ws://host/ws' */
export function webSocketUrl(apiBaseUrl: string): string {
  if (!apiBaseUrl) {
    return `${window.location.protocol === 'https:' ? 'wss' : 'ws'}://${window.location.host}/ws`
  }
  return `${apiBaseUrl.replace(/^http/, 'ws')}/ws`
}
