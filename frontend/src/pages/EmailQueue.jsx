import { useState } from 'react'
import { api } from '../api'

const STATUS_COLORS = {
  PENDING:    { bg: '#fef9c3', color: '#854d0e' },
  PROCESSING: { bg: '#dbeafe', color: '#1e40af' },
  SENT:       { bg: '#dcfce7', color: '#166534' },
  FAILED:     { bg: '#fee2e2', color: '#991b1b' },
}

const s = {
  h1: { fontSize: 22, fontWeight: 700, marginBottom: 8 },
  sub: { color: '#64748b', fontSize: 14, marginBottom: 28 },
  card: { background: '#fff', borderRadius: 12, boxShadow: '0 1px 4px rgba(0,0,0,0.08)', padding: 24, marginBottom: 24 },
  row: { display: 'flex', gap: 12, marginBottom: 0 },
  input: { flex: 1, padding: '10px 14px', border: '1px solid #d1d5db', borderRadius: 8, fontSize: 14, outline: 'none', fontFamily: 'monospace' },
  btn: { background: '#2563eb', color: '#fff', border: 'none', padding: '10px 24px', borderRadius: 8, fontSize: 14, fontWeight: 600 },
  statsRow: { display: 'flex', flexWrap: 'wrap', gap: 12, marginTop: 20 },
  stat: (status) => ({
    flex: '1 1 100px', textAlign: 'center', padding: '14px 10px',
    borderRadius: 8, background: STATUS_COLORS[status]?.bg || '#f1f5f9',
  }),
  statN: { fontSize: 28, fontWeight: 800 },
  statLabel: (status) => ({ fontSize: 12, fontWeight: 700, color: STATUS_COLORS[status]?.color || '#475569' }),
  table: { width: '100%', borderCollapse: 'collapse' },
  th: { background: '#f8fafc', padding: '10px 14px', textAlign: 'left', fontSize: 12, fontWeight: 700, color: '#64748b', textTransform: 'uppercase' },
  td: { padding: '12px 14px', borderTop: '1px solid #f1f5f9', fontSize: 13, verticalAlign: 'top' },
  badge: (status) => ({
    display: 'inline-block', padding: '2px 10px', borderRadius: 20, fontSize: 11, fontWeight: 700,
    background: STATUS_COLORS[status]?.bg || '#f1f5f9',
    color: STATUS_COLORS[status]?.color || '#475569',
  }),
  error: { padding: 14, background: '#fef2f2', border: '1px solid #fecaca', borderRadius: 8, fontSize: 13, color: '#dc2626', marginTop: 16 },
}

export default function EmailQueue() {
  const [requestId, setRequestId] = useState('')
  const [status, setStatus]       = useState(null)
  const [messages, setMessages]   = useState([])
  const [error, setError]         = useState(null)
  const [loading, setLoading]     = useState(false)

  async function lookup(e) {
    e.preventDefault()
    if (!requestId.trim()) return
    setLoading(true); setError(null); setStatus(null); setMessages([])
    try {
      const [st, msgs] = await Promise.all([
        api.get(`/emails/requests/${requestId.trim()}`),
        api.get(`/emails/requests/${requestId.trim()}/messages?size=50`),
      ])
      setStatus(st)
      setMessages(msgs)
    } catch (e) {
      setError(e?.message || 'Request not found')
    } finally {
      setLoading(false)
    }
  }

  const statusKeys = status ? Object.keys(status.countsByStatus || {}) : []

  return (
    <div>
      <div style={s.h1}>Email Queue</div>
      <div style={s.sub}>Look up the status of a notification request by its ID</div>

      <div style={s.card}>
        <form onSubmit={lookup} style={s.row}>
          <input style={s.input} value={requestId} onChange={e => setRequestId(e.target.value)}
            placeholder="Enter Request ID (UUID)…" />
          <button style={s.btn} disabled={loading}>{loading ? 'Loading…' : 'Look Up'}</button>
        </form>

        {error && <div style={s.error}>❌ {error}</div>}

        {status && (
          <>
            <div style={s.statsRow}>
              {['PENDING','PROCESSING','SENT','FAILED'].map(k => (
                <div key={k} style={s.stat(k)}>
                  <div style={s.statN}>{status.countsByStatus?.[k] ?? 0}</div>
                  <div style={s.statLabel(k)}>{k}</div>
                </div>
              ))}
              <div style={{ ...s.stat(''), flex: '1 1 100px' }}>
                <div style={s.statN}>{status.total}</div>
                <div style={{ fontSize: 12, fontWeight: 700, color: '#475569' }}>TOTAL</div>
              </div>
            </div>
            <p style={{ marginTop: 12, fontSize: 13, color: '#64748b' }}>
              Completed: <strong>{status.completed ? 'Yes ✅' : 'No ⏳'}</strong>
              &nbsp;· Created: {new Date(status.createdAt).toLocaleString()}
            </p>
          </>
        )}
      </div>

      {messages.length > 0 && (
        <div style={s.card}>
          <table style={s.table}>
            <thead>
              <tr>
                <th style={s.th}>ID</th>
                <th style={s.th}>To</th>
                <th style={s.th}>Subject</th>
                <th style={s.th}>Status</th>
                <th style={s.th}>Attempts</th>
                <th style={s.th}>Sent At</th>
              </tr>
            </thead>
            <tbody>
              {messages.map(m => (
                <tr key={m.id}>
                  <td style={s.td}><code>{m.id}</code></td>
                  <td style={s.td}>{(m.to || []).join(', ')}</td>
                  <td style={s.td} title={m.subject}>{m.subject?.length > 40 ? m.subject.slice(0, 40) + '…' : m.subject}</td>
                  <td style={s.td}><span style={s.badge(m.status)}>{m.status}</span></td>
                  <td style={s.td}>{m.attempts}</td>
                  <td style={s.td}>{m.sentAt ? new Date(m.sentAt).toLocaleString() : '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}
