import { login, register } from '../api.ts'
import type { Session } from '../types.ts'
import AuthForm from './AuthForm.tsx'

export default function RegisterPage({ onLogin }: { onLogin: (session: Session) => void }) {
  return (
    <AuthForm
      title="Create account"
      submitLabel="Register"
      confirmPassword
      onSubmit={async (username, password) => {
        await register(username, password)
        onLogin(await login(username, password))
      }}
      footer={<>Already registered? <a href="#/login">Sign in</a></>}
    />
  )
}
