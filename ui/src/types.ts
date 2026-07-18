export interface RetryPolicy {
  maxAttempts: number
  backoffMs: number
  multiplier: number
  maxBackoffMs: number
}

export interface NodeDef {
  id: string
  type: string
  when?: string
  retry?: RetryPolicy
  config: Record<string, unknown>
}

export interface PipelineView {
  id: string
  name: string
  description?: string
  sourceType: string
  source: NodeDef
  steps: NodeDef[]
  sinks: NodeDef[]
  yaml: string
}

export interface StepResult {
  nodeId: string
  nodeType: string
  kind: 'step' | 'sink'
  attempt: number
  status: string
  durationMs: number
  payloadAfter?: Record<string, unknown>
  detail?: string
  error?: string
  route?: string
  ts: number
}

export interface ExecutionRecord {
  eventId: string
  pipelineId: string
  sourceType: string
  idempotencyKey?: string
  ts: number
  replay: boolean
  payload: Record<string, unknown>
  status: string
  steps: StepResult[]
  finishedAt?: number
  error?: string
  dryRun?: boolean
  resumedFrom?: string
}

export interface EventSummary {
  eventId: string
  pipelineId: string
  sourceType: string
  status: string
  ts: number
  finishedAt?: number
  error?: string
  replay: boolean
  stepCount: number
  key?: string
  resumedFrom?: string
}

export interface DeadLetter {
  id: string
  event: { id: string; pipelineId: string; sourceType: string; payload: Record<string, unknown> }
  nodeIndex: number
  nodeId: string
  attempts: number
  error: string
  payload: Record<string, unknown>
  meta: Record<string, unknown>
  ts: number
  status: 'DEAD' | 'REPLAYED'
}

export interface NodeStat {
  ok: number
  error: number
  retry: number
  filtered: number
  ratePerMin: number
  health: 'green' | 'amber' | 'red'
}

export interface StatsMsg {
  type: 'stats'
  queue: { backend: string; size: number }
  dlqCount: number
  pipelines: Record<string, Record<string, NodeStat>>
}

export interface TransitMsg {
  type: 'transit'
  pipeline: string
  from: string
  to: string
  eventId: string
}

export type StreamMsg =
  | StatsMsg
  | TransitMsg
  | { type: 'hello' }
  | { type: 'ingest'; pipeline: string; eventId: string; duplicate: boolean }
  | { type: 'terminal'; pipeline: string; eventId: string; status: string }
  | { type: 'dlq'; id: string; pipeline: string; node: string; error: string }

export interface TimeTravelResult {
  original: ExecutionRecord
  modified: ExecutionRecord
}
