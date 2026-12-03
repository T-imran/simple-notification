import { useState, useEffect } from 'react'
import { api } from '../api'

const s = {
  card: {
    background: '#fff',
    borderRadius: 12,
    boxShadow: '0 1px 4px rgba(0,0,0,0.08)',
    padding: 32,
    maxWidth: 600,
  },
  h1: { fontSize: 22, fontWeight: 700, marginBottom: 8 },
  sub: { color: '#64748b', fontSize: 14, marginBottom: 28 },
  label: { display: 'block', fontSize: 13, fontWeight: 600, color: '#374151', marginBottom: 6 },
  input: {
    width: '100%', padding: '10px 12px', border: '1px solid #d1d5db',
    borderRadius: 8, fontSize: 14, outline: 'none', marginBottom: 18,
  },
  select: {
    width: '100%', padding: '10px 12px', border: '1px solid #d1d5db',
    borderRadius: 8, fontSize: 14, outline: 'none', marginBottom: 18,
    background: '#fff',
  },
  btn: {
    background: '#2563eb', color: '#fff', border: 'none',
    padding: '11px 28px', borderRadius: 8, fontSize: 15, fontWeight: 600,
    width: '100%', marginTop: 8,
  },
  varBox: {
    background: '#f8fafc', border: '1px solid #e2e8f0',
    borderRadius: 8, padding: '16px 20px', marginBottom: 18,
  },
  varTitle: { fontSize: 13, fontWeight: 600, color: '#64748b', marginBottom: 12 },
  varRow: { display: 'flex', alignItems: 'center', gap: 10, marginBottom: 10 },
  varKey: {
    minWidth: 140, fontSize: 13, fontWeight: 600, color: '#1e40af',
    background: '#eff6ff', padding: '8px 10px', borderRadius: 6,
  },
  varInput: {
    flex: 1, padding: '8px 12px', border: '1px solid #d1d5db',
    borderRadius: 6, fontSize: 14, outline: 'none',
  },
  success: {
    marginTop: 20, padding: 16, background: '#f0fdf4',
    border: '1px solid #bbf7d0', borderRadius: 8, fontSize: 14,
  },
  error: {
    marginTop: 20, padding: 16, background: '#fef2f2',
    border: '1px solid #fecaca', borderRadius: 8, fontSize: 14, color: '#dc2626',
  },
}

export default function SendNotification() {
  const [templates, setTemplates]   = useState([])
  const [type, setType]             = useState('')
  const [to, setTo]                 = useState('')
  const [variables, setVariables]   = useState({})
  const [result, setResult]         = useState(null)
  const [error, setError]           = useState(null)
  const [loading, setLoading]       = useState(false)
  const [tplVars, setTplVars]       = useState([])

  useEffect(() => {
    api.get('/templates').then(setTemplates).catch(() => {})
  }, [])

  useEffect(() => {
    if (!type) { setTplVars([]); return }
    const tpl = templates.find(t => t.type === type)
    if (tpl) {
      setTplVars(tpl.variables || [])
      setVariables({})
    }
  }, [type, templates])

  async function submit(e) {
    e.preventDefault()
    setResult(null); setError(null); setLoading(true)
    try {
      const toList = to.split(',').map(s => s.trim()).filter(Boolean)
      const res = await api.post('/notifications/send', { type, to: toList, variables })
      setResult(res)
    } catch (err) {
      setError(err?.message || JSON.stringify(err))
    } finally {
      setLoading(false)
    }
  }

  return (
    <div style={s.card}>
      <div style={s.h1}>Send Notification</div>
      <div style={s.sub}>Queue an email using a predefined template</div>

      <form onSubmit={submit}>
        <label style={s.label}>Template Type</label>
        <select style={s.select} value={type} onChange={e => setType(e.target.value)} required>
          <option value="">— Select template —</option>
          {templates.filter(t => t.active).map(t => (
            <option key={t.type} value={t.type}>{t.name} ({t.type})</option>
          ))}
        </select>

        <label style={s.label}>To (comma-separated emails)</label>
        <input style={s.input} type="text" value={to}
          onChange={e => setTo(e.target.value)}
          placeholder="user@example.com, another@example.com" required />

        {tplVars.length > 0 && (
          <div style={s.varBox}>
            <div style={s.varTitle}>Template Variables</div>
            {tplVars.map(v => (
              <div key={v} style={s.varRow}>
                <span style={s.varKey}>{`{{${v}}}`}</span>
                <input style={s.varInput} type="text"
                  placeholder={`Enter ${v}`}
                  value={variables[v] || ''}
                  onChange={e => setVariables(prev => ({ ...prev, [v]: e.target.value }))} />
              </div>
            ))}
          </div>
        )}

        <button style={s.btn} disabled={loading}>
          {loading ? 'Sending…' : 'Send Notification'}
        </button>
      </form>

      {result && (
        <div style={s.success}>
          <strong>✅ Queued successfully!</strong><br />
          Request ID: <code>{result.requestId}</code><br />
          Messages accepted: {result.accepted}
        </div>
      )}
      {error && <div style={s.error}>❌ {error}</div>}
    </div>
  )
}
