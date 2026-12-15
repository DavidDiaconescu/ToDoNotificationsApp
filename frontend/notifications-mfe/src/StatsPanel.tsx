import type { Stats } from './types.ts'

const PRIORITIES = ['HIGH', 'MEDIUM', 'LOW'] as const

export default function StatsPanel({ stats, error }: { stats: Stats | null; error: string | null }) {
  return (
    <section className="nm-card">
      <h2>Statistics</h2>
      {error && <p className="nm-error">{error}</p>}
      {!stats && !error && <p className="nm-muted">Loading…</p>}
      {stats && (
        <>
          <div className="nm-stats">
            <div><b data-stat="created">{stats.created}</b><span>created</span></div>
            <div><b data-stat="completed">{stats.completed}</b><span>completed</span></div>
            <div><b data-stat="active">{stats.active}</b><span>active</span></div>
          </div>
          <p className="nm-muted nm-small">Active tasks by priority</p>
          {PRIORITIES.map((p) => (
            <div key={p} className="nm-bar-row">
              <span className={`nm-badge nm-${p.toLowerCase()}`}>{p}</span>
              <div className="nm-bar">
                <div className={`nm-bar-fill nm-${p.toLowerCase()}`}
                     style={{ width: `${stats.active ? (100 * stats.byPriority[p]) / stats.active : 0}%` }} />
              </div>
              <b data-stat={p}>{stats.byPriority[p]}</b>
            </div>
          ))}
        </>
      )}
    </section>
  )
}
