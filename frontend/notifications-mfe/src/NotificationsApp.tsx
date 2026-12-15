import { useCallback, useEffect, useState } from 'react'
import { fetchStats } from './api.ts'
import StatsPanel from './StatsPanel.tsx'
import { css } from './styles.ts'
import { EVENTS, type RemoteProps, type Stats, type TaskNotification } from './types.ts'
import { useNotifications } from './useNotifications.ts'

const MAX_NOTIFICATIONS = 20
const TOAST_MS = 4000

/** Notifications micro-frontend (exposed as notifications_mfe/NotificationsApp): live notifications + statistics. */
export default function NotificationsApp(props: RemoteProps) {
  const { token, userId, apiBaseUrl } = props
  const [notifications, setNotifications] = useState<TaskNotification[]>([])
  const [toast, setToast] = useState<TaskNotification | null>(null)
  const [stats, setStats] = useState<Stats | null>(null)
  const [statsError, setStatsError] = useState<string | null>(null)

  const loadStats = useCallback(async () => {
    try {
      setStats(await fetchStats({ token, userId, apiBaseUrl }))
      setStatsError(null)
    } catch (err) {
      setStatsError(err instanceof Error ? err.message : 'Statistics unavailable')
    }
  }, [token, userId, apiBaseUrl])

  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect -- initial data load
    loadStats()
  }, [loadStats])

  const onNotification = useCallback((n: TaskNotification) => {
    setNotifications((list) => [n, ...list].slice(0, MAX_NOTIFICATIONS))
    setToast(n)
    // Cross-MFE communication: tell the tasks micro-frontend to reload
    window.dispatchEvent(new CustomEvent(EVENTS.tasksChanged, { detail: n }))
    // stats-service consumes Kafka asynchronously, give it a moment before reading the counters
    setTimeout(loadStats, 500)
  }, [loadStats])

  const status = useNotifications(props, onNotification)

  useEffect(() => {
    if (!toast) return
    const timer = setTimeout(() => setToast(null), TOAST_MS)
    return () => clearTimeout(timer)
  }, [toast])

  return (
    <div className="nm-root">
      <style>{css}</style>
      <StatsPanel stats={stats} error={statsError} />
      <section className="nm-card">
        <div className="nm-head">
          <h2>Notifications</h2>
          <span className="nm-status" data-status={status}>
            <span className={`nm-dot${status === 'connected' ? ' nm-connected' : ''}`} />
            {status === 'connected' ? 'live' : status}
          </span>
        </div>
        {notifications.length === 0 && <p className="nm-muted">No notifications yet.</p>}
        <ul className="nm-list">
          {notifications.map((n, i) => (
            <li key={`${n.timestamp}-${i}`} className={`nm-item nm-type-${n.type}`}>
              <p>{n.message}</p>
              <time>{new Date(n.timestamp).toLocaleTimeString()}</time>
            </li>
          ))}
        </ul>
      </section>
      {toast && <div className="nm-toast" role="status">{toast.message}</div>}
    </div>
  )
}
