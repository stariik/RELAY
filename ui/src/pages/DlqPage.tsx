import { useCallback, useEffect, useState } from 'react'
import { api } from '../api'
import { Collapsible, JsonView, fmtClock } from '../components/bits'
import { useStream } from '../stream'
import type { DeadLetter } from '../types'

export function DlqPage() {
  const [letters, setLetters] = useState<DeadLetter[]>([])
  const [replayed, setReplayed] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(() => {
    api.dlq().then(setLetters).catch((e) => setError(e.message))
  }, [])

  useEffect(refresh, [refresh])

  useStream(
    useCallback(
      (m) => {
        if (m.type === 'dlq') refresh()
      },
      [refresh],
    ),
  )

  const replay = async (id: string) => {
    try {
      const { eventId } = await api.replayDeadLetter(id)
      setReplayed((r) => ({ ...r, [id]: eventId }))
      refresh()
    } catch (e) {
      setError((e as Error).message)
    }
  }

  if (error) return <div className="notice err">{error}</div>
  if (letters.length === 0)
    return <div className="notice">dead-letter inbox is empty — the flaky demo endpoint will feed it eventually</div>

  return (
    <div className="dlq-list">
      {letters.map((dl) => (
        <div key={dl.id} className={`card dlq-card ${dl.status === 'REPLAYED' ? 'dlq-replayed' : ''}`}>
          <div className="card-head">
            <div>
              <h2>
                <span className="mono">{dl.event.pipelineId}</span>
                <span className="muted"> died at </span>
                <span className="mono">{dl.nodeId}</span>
              </h2>
              <span className="mono muted">
                {fmtClock(dl.ts)} · {dl.attempts} attempts · event {dl.event.id}
              </span>
            </div>
            {dl.status === 'DEAD' ? (
              <button className="btn primary" onClick={() => replay(dl.id)}>
                ▸ REPLAY
              </button>
            ) : (
              <span className="chip ok">
                REPLAYED{replayed[dl.id] ? ` → ${replayed[dl.id]}` : ''}
              </span>
            )}
          </div>
          <div className="dlq-error mono">{dl.error}</div>
          <Collapsible label="payload at failure (replay resumes with this)">
            <JsonView value={dl.payload} />
          </Collapsible>
        </div>
      ))}
    </div>
  )
}
