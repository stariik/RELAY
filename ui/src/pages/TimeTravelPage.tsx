import { useCallback, useEffect, useMemo, useState } from 'react'
import { api } from '../api'
import { StatusChip, fmtClock, fmtTime, shortId } from '../components/bits'
import { diffLines, hasChanges } from '../diff'
import { useStream } from '../stream'
import type { EventSummary, PipelineView, StepResult, TimeTravelResult } from '../types'

/**
 * The signature feature. Pick any historical event, edit the pipeline YAML
 * side-by-side, dry-run the original payload through the edited definition,
 * and read the old vs new execution as a per-node diff.
 */
export function TimeTravelPage() {
  const [events, setEvents] = useState<EventSummary[]>([])
  const [pipelines, setPipelines] = useState<PipelineView[]>([])
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [yaml, setYaml] = useState('')
  const [result, setResult] = useState<TimeTravelResult | null>(null)
  const [running, setRunning] = useState(false)
  const [applied, setApplied] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(() => {
    api.events(200).then((all) => setEvents(all.filter((e) => e.status !== 'DUPLICATE'))).catch(() => undefined)
  }, [])

  useEffect(() => {
    refresh()
    api.pipelines().then(setPipelines).catch(() => undefined)
  }, [refresh])

  // land on the newest event instead of an empty pane
  useEffect(() => {
    if (selectedId === null && events.length > 0 && pipelines.length > 0) {
      select(events[0])
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [events, pipelines])

  useStream(
    useCallback(
      (m) => {
        if (m.type === 'terminal') refresh()
      },
      [refresh],
    ),
  )

  const selected = events.find((e) => e.eventId === selectedId) ?? null

  const select = (e: EventSummary) => {
    setSelectedId(e.eventId)
    setResult(null)
    setApplied(false)
    setError(null)
    const pipeline = pipelines.find((p) => p.id === e.pipelineId)
    setYaml(pipeline?.yaml ?? '')
  }

  const run = async () => {
    if (!selected) return
    setRunning(true)
    setError(null)
    setApplied(false)
    try {
      setResult(await api.timeTravel(selected.eventId, yaml))
    } catch (e) {
      setResult(null)
      setError((e as Error).message)
    } finally {
      setRunning(false)
    }
  }

  const apply = async () => {
    if (!selected) return
    try {
      await api.updatePipeline(selected.pipelineId, yaml)
      setApplied(true)
      const fresh = await api.pipelines()
      setPipelines(fresh)
    } catch (e) {
      setError((e as Error).message)
    }
  }

  const lineCount = useMemo(() => yaml.split('\n').length, [yaml])

  return (
    <div className="tt-layout">
      <aside className="card tt-events">
        <div className="card-head">
          <h2>History</h2>
          <span className="mono muted">{events.length}</span>
        </div>
        <ul className="tt-event-list">
          {events.map((e) => (
            <li
              key={e.eventId}
              className={`tt-event ${e.eventId === selectedId ? 'active' : ''}`}
              onClick={() => select(e)}
            >
              <div className="tt-event-top">
                <span className="mono">{shortId(e.eventId)}</span>
                <StatusChip status={e.status} />
              </div>
              <div className="mono muted tt-event-sub">
                {e.pipelineId} · {fmtTime(e.ts)}
              </div>
            </li>
          ))}
        </ul>
      </aside>

      <section className="tt-main">
        {!selected ? (
          <div className="notice">select an event from the history panel — its original payload will be replayed through whatever you write in the editor</div>
        ) : (
          <>
            <div className="card tt-controls">
              <div className="tt-subject">
                <span className="tb-label">SUBJECT</span>
                <span className="mono">{selected.eventId}</span>
                <StatusChip status={selected.status} />
                <span className="mono muted">
                  {selected.pipelineId} · {fmtClock(selected.ts)}
                </span>
              </div>
              <div className="tt-actions">
                <button className="btn primary" onClick={run} disabled={running || !yaml}>
                  {running ? 'REPLAYING…' : '▸ DRY-RUN REPLAY'}
                </button>
                {result && (
                  <button className="btn" onClick={apply} disabled={applied}>
                    {applied ? '✓ APPLIED TO LIVE PIPELINE' : 'APPLY TO LIVE PIPELINE'}
                  </button>
                )}
              </div>
            </div>
            {error && <div className="notice err">{error}</div>}

            <div className="tt-panes">
              <div className="card tt-editor">
                <div className="card-head">
                  <h2>Pipeline definition (editable)</h2>
                  <span className="mono muted">{lineCount} lines</span>
                </div>
                <div className="editor-wrap">
                  <div className="editor-gutter mono">
                    {Array.from({ length: lineCount }, (_, i) => (
                      <div key={i}>{i + 1}</div>
                    ))}
                  </div>
                  <textarea
                    className="editor mono"
                    value={yaml}
                    onChange={(e) => setYaml(e.target.value)}
                    spellCheck={false}
                  />
                </div>
              </div>

              <div className="card tt-results">
                <div className="card-head">
                  <h2>Original vs dry-run</h2>
                  {result && (
                    <span className="mono muted">
                      <StatusChip status={result.original.status} /> →{' '}
                      <StatusChip status={result.modified.status} />
                    </span>
                  )}
                </div>
                {!result ? (
                  <div className="notice">edit the YAML, then run the dry-run replay — nothing is executed for real, sinks only describe what they would do</div>
                ) : (
                  <ResultDiff result={result} />
                )}
              </div>
            </div>
          </>
        )}
      </section>
    </div>
  )
}

interface Row {
  nodeId: string
  original: StepResult | null
  modified: StepResult | null
}

function buildRows(r: TimeTravelResult): Row[] {
  const lastByNode = (steps: StepResult[]) => {
    const m = new Map<string, StepResult>()
    steps.forEach((s) => m.set(s.nodeId, s))
    return m
  }
  const orig = lastByNode(r.original.steps)
  const rows: Row[] = []
  const seen = new Set<string>()
  r.modified.steps.forEach((s) => {
    if (seen.has(s.nodeId)) return
    seen.add(s.nodeId)
    rows.push({ nodeId: s.nodeId, original: orig.get(s.nodeId) ?? null, modified: s })
  })
  r.original.steps.forEach((s) => {
    if (seen.has(s.nodeId)) return
    seen.add(s.nodeId)
    rows.push({ nodeId: s.nodeId, original: s, modified: null })
  })
  return rows
}

function ResultDiff({ result }: { result: TimeTravelResult }) {
  return (
    <div className="tt-diff">
      <div className="tt-diff-header mono">
        <span>NODE</span>
        <span>ORIGINAL RUN ({fmtTime(result.original.ts)})</span>
        <span>DRY-RUN (edited pipeline)</span>
      </div>
      {buildRows(result).map((row) => (
        <DiffRow key={row.nodeId} row={row} />
      ))}
    </div>
  )
}

function DiffRow({ row }: { row: Row }) {
  const [showPayload, setShowPayload] = useState(false)
  const a = row.original
  const b = row.modified
  const payloadDiff = useMemo(() => {
    const aj = a?.payloadAfter ? JSON.stringify(a.payloadAfter, null, 2) : ''
    const bj = b?.payloadAfter ? JSON.stringify(b.payloadAfter, null, 2) : ''
    return diffLines(aj, bj)
  }, [a, b])
  const diverged = hasChanges(payloadDiff) || a?.status !== b?.status || a?.detail !== b?.detail

  return (
    <div className={`tt-row ${diverged ? 'diverged' : ''}`}>
      <div className="tt-row-node mono">
        {row.nodeId}
        {diverged && <span className="diverge-mark" title="output differs">Δ</span>}
      </div>
      <ResultCell result={a} missing="node not in original run" />
      <ResultCell result={b} missing="node removed in edit" />
      {(a?.payloadAfter || b?.payloadAfter) && (
        <div className="tt-row-payload">
          <button className="link-btn" onClick={() => setShowPayload(!showPayload)}>
            {showPayload ? '▾' : '▸'} payload diff
            {hasChanges(payloadDiff) && <span className="diverge-mark">Δ</span>}
          </button>
          {showPayload && (
            <pre className="diff-view mono">
              {payloadDiff.map((l, i) => (
                <div key={i} className={`diff-line ${l.t}`}>
                  <span className="diff-sign">{l.t === 'add' ? '+' : l.t === 'del' ? '-' : ' '}</span>
                  {l.text}
                </div>
              ))}
            </pre>
          )}
        </div>
      )}
    </div>
  )
}

function ResultCell({ result, missing }: { result: StepResult | null; missing: string }) {
  if (!result) return <div className="tt-cell muted">{missing}</div>
  return (
    <div className="tt-cell">
      <div>
        <StatusChip status={result.status} />
        {result.route && <span className="chip muted">→ {result.route}</span>}
        {result.attempt > 1 && <span className="chip retry">attempt {result.attempt}</span>}
      </div>
      {result.detail && <div className="tt-cell-detail">{result.detail}</div>}
      {result.error && <div className="step-error mono">{result.error}</div>}
    </div>
  )
}
