import { useState } from 'react'
import { useStats } from './stream'
import { PipelinesPage } from './pages/PipelinesPage'
import { EventsPage } from './pages/EventsPage'
import { DlqPage } from './pages/DlqPage'
import { TimeTravelPage } from './pages/TimeTravelPage'

const TABS = ['Pipelines', 'Events', 'Dead Letters', 'Time Travel'] as const
type Tab = (typeof TABS)[number]

export default function App() {
  const [tab, setTab] = useState<Tab>('Pipelines')
  const stats = useStats()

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
