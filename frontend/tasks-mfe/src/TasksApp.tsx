import { useCallback, useEffect, useMemo, useState } from 'react'
import { createTasksApi, errorMessage } from './api.ts'
import { sortTasks } from './sortTasks.ts'
import { css } from './styles.ts'
import TaskForm from './TaskForm.tsx'
import TaskItem from './TaskItem.tsx'
import { EVENTS, type RemoteProps, type Task } from './types.ts'

/** Tasks micro-frontend (exposed as tasks_mfe/TasksApp): list, create, edit, complete, delete. */
export default function TasksApp(props: RemoteProps) {
  const { token, apiBaseUrl } = props
  const api = useMemo(() => createTasksApi({ token, userId: props.userId, apiBaseUrl }), [token, props.userId, apiBaseUrl])
  const [tasks, setTasks] = useState<Task[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const reload = useCallback(async () => {
    try {
      setTasks(await api.list())
      setError(null)
    } catch (err) {
      setError(errorMessage(err))
    } finally {
      setLoading(false)
    }
  }, [api])

  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect -- initial data load
    reload()
    // Another micro-frontend (notifications) tells us that tasks changed, e.g. in another browser tab
    window.addEventListener(EVENTS.tasksChanged, reload)
    return () => window.removeEventListener(EVENTS.tasksChanged, reload)
  }, [reload])

  const sorted = useMemo(() => sortTasks(tasks), [tasks])
  const open = tasks.filter((t) => !t.completed).length

  return (
    <div className="tm-root">
      <style>{css}</style>
      <section className="tm-card">
        <h2>New task</h2>
        <TaskForm submitLabel="Add task" onSubmit={async (input) => { await api.create(input); await reload() }} />
      </section>
      <section className="tm-card">
        <div className="tm-header">
          <h2>My tasks</h2>
          {!loading && <span className="tm-muted">{open} open · {tasks.length} total</span>}
        </div>
        {loading && <p className="tm-muted">Loading tasks…</p>}
        {error && (
          <p className="tm-error" role="alert">
            {error} <button onClick={reload}>Retry</button>
          </p>
        )}
        {!loading && !error && tasks.length === 0 && <p className="tm-muted">No tasks yet. Add your first one above.</p>}
        <ul className="tm-list">
          {sorted.map((task) => <TaskItem key={task.id} task={task} api={api} onChanged={reload} />)}
        </ul>
      </section>
    </div>
  )
}
