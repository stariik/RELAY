import { useCallback, useEffect, useState } from 'react'
import type { StatsMsg, StreamMsg } from './types'

/**
 * One shared EventSource for the whole app; components subscribe to the
 * message feed with a handler. EventSource reconnects automatically.
 */
const listeners = new Set<(m: StreamMsg) => void>()
let source: EventSource | null = null

function ensureConnected() {
  if (source) return
  source = new EventSource('/api/stream')
  source.onmessage = (ev) => {
    try {
      const msg = JSON.parse(ev.data) as StreamMsg
      listeners.forEach((l) => l(msg))
    } catch {
      /* malformed frame: ignore */
    }
  }
}

export function useStream(handler: (m: StreamMsg) => void) {
  useEffect(() => {
    ensureConnected()
    listeners.add(handler)
    return () => {
      listeners.delete(handler)
    }
  }, [handler])
}

/** Latest stats snapshot (pushed by the server every second). */
export function useStats(): StatsMsg | null {
  const [stats, setStats] = useState<StatsMsg | null>(null)
  useStream(
    useCallback((m) => {
      if (m.type === 'stats') setStats(m)
    }, []),
  )
  return stats
}
