import { useState } from 'react'

export function StatusChip({ status }: { status: string }) {
  const cls =
    status === 'COMPLETED' || status === 'OK'
      ? 'ok'
      : status === 'DEAD' || status === 'FAILED'
        ? 'err'
        : status === 'RETRY_SCHEDULED' || status === 'RETRYING'
          ? 'retry'
          : status === 'FILTERED' || status === 'DUPLICATE' || status === 'SKIPPED'
            ? 'muted'
            : 'run'
  return <span className={`chip ${cls}`}>{status.replace('_SCHEDULED', '')}</span>
}

export function HealthDot({ health }: { health: 'green' | 'amber' | 'red' }) {
  return <span className={`health-dot ${health}`} title={`health: ${health}`} />
}

export function JsonView({ value }: { value: unknown }) {
  return <pre className="json-view">{JSON.stringify(value, null, 2)}</pre>
}

export function Collapsible({ label, children }: { label: string; children: React.ReactNode }) {
  const [open, setOpen] = useState(false)
  return (
    <div className="collapsible">
      <button className="link-btn" onClick={() => setOpen(!open)}>
        {open ? '▾' : '▸'} {label}
      </button>
      {open && children}
    </div>
  )
}

export function fmtTime(ts?: number | null): string {
  if (!ts) return '—'
  const d = new Date(ts)
  return d.toLocaleTimeString([], { hour12: false }) + '.' + String(d.getMilliseconds()).padStart(3, '0')
}

export function fmtClock(ts?: number | null): string {
  if (!ts) return '—'
  return new Date(ts).toLocaleString([], { hour12: false })
}

export function shortId(id: string): string {
  return id.length > 12 ? id.slice(0, 12) : id
}
