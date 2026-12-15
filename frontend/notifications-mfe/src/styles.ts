// Injected with a <style> element so styles travel with the remote; nm- prefix avoids clashes.
export const css = `
.nm-root { display: grid; gap: 16px; }
.nm-card { background: var(--surface, #fff); border: 1px solid var(--border, #e2e5ea); border-radius: var(--radius, 10px); padding: 16px; }
.nm-card h2 { margin: 0 0 12px; }
.nm-head { display: flex; align-items: center; justify-content: space-between; }
.nm-muted { color: var(--muted, #6b7280); }
.nm-small { font-size: 13px; margin: 12px 0 6px; }
.nm-error { color: var(--danger, #dc2626); }
.nm-status { font-size: 12px; display: inline-flex; align-items: center; gap: 6px; color: var(--muted, #6b7280); }
.nm-dot { width: 8px; height: 8px; border-radius: 50%; background: #f59e0b; }
.nm-dot.nm-connected { background: var(--success, #059669); }
.nm-list { list-style: none; margin: 0; padding: 0; display: grid; gap: 8px; max-height: 420px; overflow-y: auto; }
.nm-item { border-left: 3px solid var(--primary, #4f46e5); padding: 4px 0 4px 10px; }
.nm-item p { margin: 0; overflow-wrap: anywhere; }
.nm-item time { font-size: 12px; color: var(--muted, #6b7280); }
.nm-type-TASK_CREATED { border-color: var(--primary, #4f46e5); }
.nm-type-TASK_UPDATED { border-color: #f59e0b; }
.nm-type-TASK_COMPLETED { border-color: var(--success, #059669); }
.nm-type-TASK_DELETED { border-color: var(--danger, #dc2626); }
.nm-stats { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; text-align: center; }
.nm-stats div { background: var(--bg, #f4f5f7); border-radius: 8px; padding: 8px; display: grid; }
.nm-stats b { font-size: 22px; }
.nm-stats span { font-size: 12px; color: var(--muted, #6b7280); }
.nm-bar-row { display: grid; grid-template-columns: 70px 1fr 24px; align-items: center; gap: 8px; margin: 4px 0; }
.nm-bar { height: 8px; background: var(--bg, #f4f5f7); border-radius: 999px; overflow: hidden; }
.nm-bar-fill { height: 100%; transition: width .3s; }
.nm-bar-fill.nm-high { background: #ef4444; }
.nm-bar-fill.nm-medium { background: #f59e0b; }
.nm-bar-fill.nm-low { background: #22c55e; }
.nm-badge { font-size: 11px; font-weight: 700; padding: 2px 8px; border-radius: 999px; text-align: center; }
.nm-badge.nm-high { background: #fee2e2; color: #b91c1c; }
.nm-badge.nm-medium { background: #fef3c7; color: #b45309; }
.nm-badge.nm-low { background: #dcfce7; color: #15803d; }
.nm-toast { position: fixed; right: 20px; bottom: 20px; z-index: 1000; max-width: 360px; background: #111827; color: #fff;
  padding: 12px 16px; border-radius: 10px; box-shadow: 0 10px 30px rgba(0,0,0,.25); animation: nm-in .2s ease-out; }
@keyframes nm-in { from { transform: translateY(10px); opacity: 0 } to { transform: none; opacity: 1 } }
`
