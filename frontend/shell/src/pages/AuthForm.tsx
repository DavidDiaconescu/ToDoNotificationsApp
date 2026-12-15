import { useState, type FormEvent } from 'react'
import { ApiError } from '../api.ts'

type Props = {
  title: string
  submitLabel: string
  confirmPassword?: boolean
  onSubmit: (username: string, password: string) => Promise<void>
  footer: React.ReactNode
}

/** Shared form for the login and register pages. */
export default function AuthForm({ title, submitLabel, confirmPassword, onSubmit, footer }: Props) {
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function handleSubmit(e: FormEvent) {
    e.preventDefault()
    if (confirmPassword && password !== confirm) {
      setError('Passwords do not match')
      return
    }
    setBusy(true)
    setError(null)
    try {
      await onSubmit(username.trim(), password)
    } catch (err) {
      if (err instanceof ApiError) {
        const fields = Object.entries(err.fieldErrors).map(([f, m]) => `${f} ${m}`)
        setError(fields.length ? fields.join(', ') : err.message)
      } else {
        setError('Cannot reach the server')
      }
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="auth-page">
      <form className="card auth-card" onSubmit={handleSubmit}>
        <h1>{title}</h1>
        <label>
          Username
          <input name="username" value={username} onChange={(e) => setUsername(e.target.value)} autoComplete="username" required />
        </label>
        <label>
          Password
          <input name="password" type="password" value={password} onChange={(e) => setPassword(e.target.value)}
                 autoComplete={confirmPassword ? 'new-password' : 'current-password'} required />
        </label>
        {confirmPassword && (
          <label>
            Confirm password
            <input name="confirm" type="password" value={confirm} onChange={(e) => setConfirm(e.target.value)}
                   autoComplete="new-password" required />
          </label>
        )}
        {error && <p className="error" role="alert">{error}</p>}
        <button type="submit" className="primary" disabled={busy}>{busy ? 'Please wait…' : submitLabel}</button>
        <p className="muted">{footer}</p>
      </form>
    </div>
  )
}
