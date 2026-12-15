import { useState } from 'react'
import { errorMessage, type TasksApi } from './api.ts'
import TaskForm from './TaskForm.tsx'
import type { Task } from './types.ts'

type Props = {
  task: Task
  api: TasksApi
  onChanged: () => void
}

function formatDeadline(deadline: string) {
  return new Date(`${deadline}T00:00:00`).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' })
}

function isOverdue(task: Task) {
  return !task.completed && !!task.deadline && task.deadline < new Date().toISOString().slice(0, 10)
}

export default function TaskItem({ task, api, onChanged }: Props) {
  const [editing, setEditing] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function run(action: () => Promise<unknown>) {
    setBusy(true)
    setError(null)
    try {
      await action()
      onChanged()
    } catch (err) {
      setError(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }

  if (editing) {
    return (
      <li className="tm-item">
        <TaskForm
          initial={{ title: task.title, description: task.description, deadline: task.deadline }}
          submitLabel="Save"
          onCancel={() => setEditing(false)}
          onSubmit={async (input) => {
            await api.update(task.id, input)
            setEditing(false)
            onChanged()
          }}
        />
      </li>
    )
  }

  return (
    <li className={`tm-item${task.completed ? ' tm-done' : ''}`} data-task-id={task.id}>
      <div className="tm-item-main">
        <div className="tm-item-title">
          <span className={`tm-badge tm-${task.priority.toLowerCase()}`}>{task.priority}</span>
          <span className="tm-title">{task.title}</span>
          {task.completed && <span className="tm-check">✓ done</span>}
        </div>
        {task.description && <p className="tm-desc">{task.description}</p>}
        <p className={`tm-meta${isOverdue(task) ? ' tm-overdue' : ''}`}>
          {task.deadline ? `Due ${formatDeadline(task.deadline)}${isOverdue(task) ? ' (overdue)' : ''}` : 'No deadline'}
        </p>
        {error && <p className="tm-error" role="alert">{error}</p>}
      </div>
      <div className="tm-actions">
        {!task.completed && (
          <button disabled={busy} onClick={() => run(() => api.complete(task.id))}>Complete</button>
        )}
        {!task.completed && <button disabled={busy} onClick={() => setEditing(true)}>Edit</button>}
        <button className="tm-danger" disabled={busy}
                onClick={() => window.confirm(`Delete "${task.title}"?`) && run(() => api.remove(task.id))}>
          Delete
        </button>
      </div>
    </li>
  )
}
