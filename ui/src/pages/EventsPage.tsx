import { useCallback, useEffect, useRef, useState } from 'react'
import { api } from '../api'
import { Collapsible, JsonView, StatusChip, fmtTime, shortId } from '../components/bits'
import { useStream } from '../stream'
import type { EventSummary, ExecutionRecord } from '../types'

export function EventsPage() {
  const [events, setEvents] = useState<EventSummary[]>([])
  const [selected, setSelected] = useState<ExecutionRecord | null>(null)
  const refreshTimer = useRef<number>()

  const refresh = useCallback(() => {
    api.events(150).then(setEvents).catch(() => undefined)
  }, [])

  useEffect(refresh, [refresh])

  useStream(
    useCallback(
      (m) => {
        if (m.type === 'terminal' || m.type === 'ingest') {
          window.clearTimeout(refreshTimer.current)
          refreshTimer.current = window.setTimeout(refresh, 350)
        }
      },
      [refresh],
    ),
  )

  const open = (id: string) => {
    if (selected?.eventId === id) {
      setSelected(null)
      return
    }
    api.event(id).then(setSelected).catch(() => undefined)
  }

  return (
    <div className="events-layout">
      <div className="card table-card">
        <div className="card-head">
          <h2>Event Journal</h2>
          <span className="mono muted">{events.length} recent · full history on disk in ./data/journal</span>
        </div>
        <table className="data-table">
          <thead>
            <tr>
              <th>TIME</th>
              <th>EVENT</th>
              <th>PIPELINE</th>
              <th>SOURCE</th>
              <th>STATUS</th>
              <th>STEPS</th>
              <th>NOTE</th>
            </tr>
          </thead>
          <tbody>
            {events.map((e) => (
              <tr
                key={e.eventId}
                className={`row-click ${selected?.eventId === e.eventId ? 'row-active' : ''}`}
                onClick={() => open(e.eventId)}
              >
                <td className="mono">{fmtTime(e.ts)}</td>
                <td className="mono">
                  {shortId(e.eventId)}
                  {e.replay && <span className="chip muted">REPLAY</span>}
                </td>
                <td className="mono">{e.pipelineId}</td>
                <td className="mono">{e.sourceType}</td>
                <td>
                  <StatusChip status={e.status} />
                </td>
                <td className="mono">{e.stepCount}</td>
                <td className="note-cell">{e.error ?? (e.resumedFrom ? `resumed @ ${e.resumedFrom}` : '')}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {selected && (
        <div className="card detail-card">
          <div className="card-head">
            <h2>
              <span className="mono">{selected.eventId}</span> <StatusChip status={selected.status} />
            </h2>
            <button className="btn" onClick={() => setSelected(null)}>
              CLOSE
            </button>
          </div>
          <Collapsible label="original payload">
            <JsonView value={selected.payload} />
          </Collapsible>
          <ol className="step-timeline">
            {selected.steps.map((s, i) => (
              <li key={i} className="step-row">
                <div className="step-head">
                  <span className="mono step-node">{s.nodeId}</span>
                  <span className="mono muted">{s.nodeType} · {s.kind}</span>
                  <StatusChip status={s.status} />
                  {s.attempt > 1 && <span className="chip retry">attempt {s.attempt}</span>}
                  {s.route && <span className="chip muted">→ {s.route}</span>}
                  <span className="mono muted">{s.durationMs} ms</span>
                </div>
                {s.detail && <div className="step-detail">{s.detail}</div>}
                {s.error && <div className="step-error mono">{s.error}</div>}
                {s.payloadAfter && (
                  <Collapsible label="payload after">
                    <JsonView value={s.payloadAfter} />
                  </Collapsible>
                )}
              </li>
            ))}
          </ol>
        </div>
      )}
    </div>
  )
}
