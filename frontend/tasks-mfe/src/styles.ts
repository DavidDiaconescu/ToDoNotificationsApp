// Styles are injected with a <style> element so they travel with the remote module.
// Class names are prefixed (tm-) to avoid clashing with the shell or other remotes;
// colours come from the shell's CSS variables, with fallbacks for standalone use.
export const css = `
.tm-root { display: grid; gap: 16px; }
.tm-card { background: var(--surface, #fff); border: 1px solid var(--border, #e2e5ea); border-radius: var(--radius, 10px); padding: 16px; }
.tm-header { display: flex; align-items: baseline; gap: 8px; margin-bottom: 12px; }
.tm-header h2 { margin: 0; }
.tm-muted { color: var(--muted, #6b7280); }
.tm-form { display: grid; gap: 8px; }
.tm-form input, .tm-form textarea { width: 100%; border: 1px solid var(--border, #e2e5ea); border-radius: 8px; padding: 8px 10px; font: inherit; }
.tm-form-row { display: flex; align-items: center; gap: 8px; }
.tm-form-row label { display: flex; align-items: center; gap: 8px; font-size: 14px; color: var(--muted, #6b7280); }
.tm-form-row label input { width: auto; }
.tm-spacer { flex: 1; }
.tm-root button { font: inherit; border: 1px solid var(--border, #e2e5ea); background: var(--surface, #fff); border-radius: 8px; padding: 6px 12px; cursor: pointer; }
.tm-root button:disabled { opacity: .6; cursor: default; }
.tm-root button.tm-primary { background: var(--primary, #4f46e5); border-color: var(--primary, #4f46e5); color: #fff; }
.tm-root button.tm-danger { color: var(--danger, #dc2626); }
.tm-list { list-style: none; margin: 0; padding: 0; display: grid; gap: 8px; }
.tm-item { display: flex; gap: 12px; align-items: flex-start; padding: 12px; border: 1px solid var(--border, #e2e5ea); border-radius: 8px; background: var(--surface, #fff); }
.tm-item .tm-form { flex: 1; }
.tm-item-main { flex: 1; min-width: 0; }
.tm-item-title { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.tm-title { font-weight: 600; overflow-wrap: anywhere; }
.tm-desc { margin: 6px 0 0; color: var(--text, #1f2933); white-space: pre-wrap; overflow-wrap: anywhere; }
.tm-meta { margin: 6px 0 0; font-size: 13px; color: var(--muted, #6b7280); }
.tm-overdue { color: var(--danger, #dc2626); font-weight: 600; }
.tm-actions { display: flex; gap: 6px; flex-shrink: 0; }
.tm-badge { font-size: 11px; font-weight: 700; letter-spacing: .04em; padding: 2px 8px; border-radius: 999px; }
.tm-high { background: #fee2e2; color: #b91c1c; }
.tm-medium { background: #fef3c7; color: #b45309; }
.tm-low { background: #dcfce7; color: #15803d; }
.tm-done { opacity: .6; }
.tm-done .tm-title { text-decoration: line-through; }
.tm-check { color: var(--success, #059669); font-size: 13px; }
.tm-error { color: var(--danger, #dc2626); margin: 6px 0 0; }
@media (max-width: 600px) { .tm-item { flex-direction: column; } }
`
