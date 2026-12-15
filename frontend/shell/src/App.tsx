import { useCallback, useEffect, useState } from 'react'
import { me } from './api.ts'
import { clearSession, loadSession, saveSession } from './auth/session.ts'
import Layout from './components/Layout.tsx'
import LoginPage from './pages/LoginPage.tsx'
import RegisterPage from './pages/RegisterPage.tsx'
import { EVENTS, type Session } from './types.ts'
import { useHashRoute } from './useHashRoute.ts'

/** Shell (Module Federation host): owns authentication and layout, composes the remote micro-frontends. */
export default function App() {
  const [session, setSession] = useState<Session | null>(loadSession)
  const [route, navigate] = useHashRoute()

  const logout = useCallback(() => {
    clearSession()
    setSession(null)
    window.location.hash = '/login'
  }, [])

  const handleLogin = (s: Session) => {
    saveSession(s)
    setSession(s)
    navigate('/')
  }

  // Any 401 (from the shell or a remote) ends the session
  useEffect(() => {
    window.addEventListener(EVENTS.unauthorized, logout)
    return () => window.removeEventListener(EVENTS.unauthorized, logout)
  }, [logout])

  // Validate a stored token once at startup (e.g. expired after 24h)
  useEffect(() => {
    if (loadSession()) me().catch(() => undefined)
  }, [])

  if (!session) {
    return route === '/register' ? <RegisterPage onLogin={handleLogin} /> : <LoginPage onLogin={handleLogin} />
  }
  return <Layout session={session} onLogout={logout} />
}
