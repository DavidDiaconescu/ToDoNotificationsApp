import TasksApp from './TasksApp.tsx'

// Standalone entry (http://localhost:5174): the remote normally runs inside the shell, which provides the props.
// For standalone testing, paste a session into localStorage under "todo.session".
export default function App() {
  const raw = localStorage.getItem('todo.session')
  if (!raw) {
    return <p style={{ padding: 24 }}>Tasks micro-frontend. Open it through the shell: http://localhost:5173</p>
  }
  const session = JSON.parse(raw)
  return <TasksApp token={session.token} userId={session.userId} apiBaseUrl="" />
}
