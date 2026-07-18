import { useEffect, useState } from 'react'
import { useStats } from './stream'
import { PipelinesPage } from './pages/PipelinesPage'
import { EventsPage } from './pages/EventsPage'
import { DlqPage } from './pages/DlqPage'
import { TimeTravelPage } from './pages/TimeTravelPage'

const TABS = ['Pipelines', 'Events', 'Dead Letters', 'Time Travel'] as const
type Tab = (typeof TABS)[number]

const HASHES: Record<Tab, string> = {
  Pipelines: 'pipelines',
  Events: 'events',
  'Dead Letters': 'dlq',
  'Time Travel': 'timetravel',
}

function tabFromHash(): Tab {
  const h = window.location.hash.replace('#', '')
  return (Object.keys(HASHES) as Tab[]).find((t) => HASHES[t] === h) ?? 'Pipelines'
}

export default function App() {
  const [tab, setTabState] = useState<Tab>(tabFromHash)
  const stats = useStats()

  useEffect(() => {
    const onHash = () => setTabState(tabFromHash())
    window.addEventListener('hashchange', onHash)
    return () => window.removeEventListener('hashchange', onHash)
  }, [])

  const setTab = (t: Tab) => {
    setTabState(t)
    window.location.hash = HASHES[t]
  }

  return (
    <div className="app">
      <header className="topbar">
        <div className="brand">
          <span className="wordmark">RELAY</span>
          <span className="brand-sub">LOCAL EVENT PIPELINE ENGINE</span>
        </div>
        <nav className="tabs">
          {TABS.map((t) => (
            <button key={t} className={`tab ${t === tab ? 'active' : ''}`} onClick={() => setTab(t)}>
              {t}
              {t === 'Dead Letters' && (stats?.dlqCount ?? 0) > 0 && (
                <span className="tab-badge">{stats!.dlqCount}</span>
              )}
            </button>
          ))}
        </nav>
        <div className="titleblock">
          <div className="tb-row">
            <span className="tb-label">QUEUE</span>
            <span className="tb-value">
              {stats ? `${stats.queue.backend.toUpperCase()} · ${stats.queue.size}` : 'CONNECTING…'}
            </span>
          </div>
          <div className="tb-row">
            <span className="tb-label">DOC</span>
            <span className="tb-value">RELAY-001 · REV A</span>
          </div>
        </div>
      </header>

      <main className="content">
        {tab === 'Pipelines' && <PipelinesPage stats={stats} />}
        {tab === 'Events' && <EventsPage />}
        {tab === 'Dead Letters' && <DlqPage />}
        {tab === 'Time Travel' && <TimeTravelPage />}
      </main>
    </div>
  )
}
