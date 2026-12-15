import { Suspense, lazy } from 'react'
import RemoteBoundary from './RemoteBoundary.tsx'

const TasksApp = lazy(() => import('tasks_mfe/TasksApp'))
const NotificationsApp = lazy(() => import('notifications_mfe/NotificationsApp'))

// Shell (host): owns layout and (later) authentication; composes the remote micro-frontends.
export default function App() {
  return (
    <main style={{ maxWidth: 960, margin: '0 auto', padding: 24, display: 'grid', gap: 16 }}>
      <h1>TODO Notifications App</h1>
      <RemoteBoundary name="tasks-mfe">
        <Suspense fallback={<p>Loading tasks…</p>}>
          <TasksApp />
        </Suspense>
      </RemoteBoundary>
      <RemoteBoundary name="notifications-mfe">
        <Suspense fallback={<p>Loading notifications…</p>}>
          <NotificationsApp />
        </Suspense>
      </RemoteBoundary>
    </main>
  )
}
