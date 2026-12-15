import { Suspense, lazy } from 'react'
import { API_BASE_URL } from '../api.ts'
import type { RemoteProps, Session } from '../types.ts'
import RemoteBoundary from '../RemoteBoundary.tsx'

// Loaded at runtime from the remotes' remoteEntry.js (Module Federation)
const TasksApp = lazy(() => import('tasks_mfe/TasksApp'))
const NotificationsApp = lazy(() => import('notifications_mfe/NotificationsApp'))

/** Protected layout: header + one area per remote micro-frontend. */
export default function Layout({ session, onLogout }: { session: Session; onLogout: () => void }) {
  const remoteProps: RemoteProps = { token: session.token, userId: session.userId, apiBaseUrl: API_BASE_URL }

  return (
    <>
      <header className="app-header">
        <strong>TODO Notifications</strong>
        <span className="spacer" />
        <span className="muted">Signed in as <b>{session.username}</b></span>
        <button onClick={onLogout}>Log out</button>
      </header>
      <main className="app-main">
        <section className="area area-tasks">
          <RemoteBoundary name="Tasks">
            <Suspense fallback={<div className="card muted">Loading tasks…</div>}>
              <TasksApp {...remoteProps} />
            </Suspense>
          </RemoteBoundary>
        </section>
        <aside className="area area-notifications">
          <RemoteBoundary name="Notifications">
            <Suspense fallback={<div className="card muted">Loading notifications…</div>}>
              <NotificationsApp {...remoteProps} />
            </Suspense>
          </RemoteBoundary>
        </aside>
      </main>
    </>
  )
}
