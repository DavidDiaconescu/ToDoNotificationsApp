import { login } from '../api.ts'
import type { Session } from '../types.ts'
import AuthForm from './AuthForm.tsx'

export default function LoginPage({ onLogin }: { onLogin: (session: Session) => void }) {
  return (
    <AuthForm
      title="Sign in"
      submitLabel="Sign in"
      onSubmit={async (username, password) => onLogin(await login(username, password))}
      footer={<>No account? <a href="#/register">Create one</a></>}
    />
  )
}
