import { useState } from 'react'
import SendNotification from './pages/SendNotification'
import Templates from './pages/Templates'
import EmailQueue from './pages/EmailQueue'

const TABS = [
  { id: 'send',      label: '✉ Send Notification' },
  { id: 'templates', label: '🗂 Templates' },
  { id: 'queue',     label: '📋 Email Queue' },
]

const s = {
  nav: {
    background: '#1e40af',
    padding: '0 32px',
    display: 'flex',
    alignItems: 'center',
    gap: 0,
  },
  brand: {
    color: '#fff',
    fontWeight: 700,
    fontSize: 18,
    marginRight: 32,
    letterSpacing: '-0.3px',
    whiteSpace: 'nowrap',
  },
  tab: (active) => ({
    padding: '16px 20px',
    color: active ? '#fff' : '#93c5fd',
    borderBottom: active ? '3px solid #fff' : '3px solid transparent',
    background: 'none',
    border: 'none',
    borderBottom: active ? '3px solid #fff' : '3px solid transparent',
    cursor: 'pointer',
    fontSize: 14,
    fontWeight: active ? 600 : 400,
    transition: 'all 0.15s',
  }),
  main: {
    maxWidth: 960,
    margin: '0 auto',
    padding: '32px 24px',
  },
}

export default function App() {
  const [tab, setTab] = useState('send')

  return (
    <div>
      <nav style={s.nav}>
        <span style={s.brand}>🔔 Notification Service</span>
        {TABS.map(t => (
          <button key={t.id} style={s.tab(tab === t.id)} onClick={() => setTab(t.id)}>
            {t.label}
          </button>
        ))}
      </nav>
      <main style={s.main}>
        {tab === 'send'      && <SendNotification />}
        {tab === 'templates' && <Templates />}
        {tab === 'queue'     && <EmailQueue />}
      </main>
    </div>
  )
}
