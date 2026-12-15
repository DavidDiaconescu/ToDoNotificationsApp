import { useState, type FormEvent } from 'react'
import { errorMessage } from './api.ts'
import type { TaskInput } from './types.ts'

type Props = {
  initial?: TaskInput
  submitLabel: string
  onSubmit: (input: TaskInput) => Promise<void>
  onCancel?: () => void
}

/** Used for both "new task" and inline editing. */
export default function TaskForm({ initial, submitLabel, onSubmit, onCancel }: Props) {
  const [title, setTitle] = useState(initial?.title ?? '')
  const [description, setDescription] = useState(initial?.description ?? '')
  const [deadline, setDeadline] = useState(initial?.deadline ?? '')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function handleSubmit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await onSubmit({ title: title.trim(), description: description.trim() || null, deadline: deadline || null })
      if (!initial) {
        setTitle('')
        setDescription('')
        setDeadline('')
      }
    } catch (err) {
      setError(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className="tm-form" onSubmit={handleSubmit}>
      <input name="title" placeholder="What needs to be done?" value={title} maxLength={100} required
             onChange={(e) => { setTitle(e.target.value); setError(null) }} />
      <textarea name="description" placeholder="Description (optional)" rows={2} value={description}
                onChange={(e) => setDescription(e.target.value)} />
      <div className="tm-form-row">
        <label>
          Deadline
          <input name="deadline" type="date" value={deadline} onChange={(e) => setDeadline(e.target.value)} />
        </label>
        <span className="tm-spacer" />
        {onCancel && <button type="button" onClick={onCancel}>Cancel</button>}
        <button type="submit" className="tm-primary" disabled={busy}>{busy ? 'Saving…' : submitLabel}</button>
      </div>
      {error && <p className="tm-error" role="alert">{error}</p>}
    </form>
  )
}
