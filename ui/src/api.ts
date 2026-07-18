import type {
  DeadLetter,
  EventSummary,
  ExecutionRecord,
  PipelineView,
  TimeTravelResult,
} from './types'

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const resp = await fetch(url, init)
  if (!resp.ok) {
    let message = `${resp.status} ${resp.statusText}`
    try {
      const body = await resp.json()
      if (body.error) message = body.error
    } catch {
      /* non-JSON error body */
    }
    throw new Error(message)
  }
  return resp.json() as Promise<T>
}

export const api = {
  pipelines: () => request<PipelineView[]>('/api/pipelines'),

  updatePipeline: (id: string, yaml: string) =>
    request<PipelineView>(`/api/pipelines/${id}`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ yaml }),
    }),

  events: (limit = 100) => request<EventSummary[]>(`/api/events?limit=${limit}`),

  event: (id: string) => request<ExecutionRecord>(`/api/events/${id}`),

  replayEvent: (id: string) =>
    request<{ eventId: string }>(`/api/events/${id}/replay`, { method: 'POST' }),

  dlq: () => request<DeadLetter[]>('/api/dlq'),

  replayDeadLetter: (id: string) =>
    request<{ eventId: string }>(`/api/dlq/${id}/replay`, { method: 'POST' }),

  timeTravel: (eventId: string, yaml: string) =>
    request<TimeTravelResult>('/api/timetravel/replay', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ eventId, yaml }),
    }),
}
