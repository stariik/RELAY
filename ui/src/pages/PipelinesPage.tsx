import { useEffect, useState } from 'react'
import { api } from '../api'
import { FlowGraph } from '../components/FlowGraph'
import type { PipelineView, StatsMsg } from '../types'

export function PipelinesPage({ stats }: { stats: StatsMsg | null }) {
  const [pipelines, setPipelines] = useState<PipelineView[]>([])
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    api.pipelines().then(setPipelines).catch((e) => setError(e.message))
  }, [])

  if (error) return <div className="notice err">engine unreachable: {error}</div>
  if (pipelines.length === 0) return <div className="notice">no pipelines loaded — drop a YAML file into ./pipelines and restart</div>

  return (
    <div className="pipeline-list">
      {pipelines.map((p) => {
        const pStats = stats?.pipelines[p.id]
        const totalOk = Object.values(pStats ?? {}).reduce((a, s) => a + s.ok, 0)
        const rate = pStats?.['source']?.ratePerMin ?? 0
        return (
          <section key={p.id} className="card pipeline-card">
            <div className="card-head">
              <div>
                <h2>{p.name}</h2>
                <span className="pipeline-id mono">{p.id}</span>
                {p.description && <p className="pipeline-desc">{p.description}</p>}
              </div>
              <div className="pipeline-meters mono">
                <span className="meter">
                  <span className="meter-label">SOURCE</span> {p.sourceType}
                </span>
                <span className="meter">
                  <span className="meter-label">PROCESSED</span> {totalOk}
                </span>
                <span className="meter">
                  <span className="meter-label">RATE</span> {rate}/min
                </span>
              </div>
            </div>
            <FlowGraph pipeline={p} stats={pStats} />
          </section>
        )
      })}
    </div>
  )
}
