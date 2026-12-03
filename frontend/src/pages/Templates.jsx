import { useState, useEffect } from 'react'
import { api } from '../api'
import RichTextEditor from '../components/RichTextEditor'

const s = {
  h1: { fontSize: 22, fontWeight: 700, marginBottom: 8 },
  sub: { color: '#64748b', fontSize: 14, marginBottom: 24 },
  toolbar: { display: 'flex', justifyContent: 'flex-end', marginBottom: 20 },
  btnPrimary: {
    background: '#2563eb', color: '#fff', border: 'none',
    padding: '9px 20px', borderRadius: 8, fontSize: 14, fontWeight: 600,
  },
  btnSm: (color = '#2563eb') => ({
    background: color, color: '#fff', border: 'none',
    padding: '5px 12px', borderRadius: 6, fontSize: 12, fontWeight: 600, marginRight: 6,
  }),
  table: { width: '100%', borderCollapse: 'collapse', background: '#fff', borderRadius: 12, overflow: 'hidden', boxShadow: '0 1px 4px rgba(0,0,0,0.08)' },
  th: { background: '#f1f5f9', padding: '12px 16px', textAlign: 'left', fontSize: 12, fontWeight: 700, color: '#64748b', textTransform: 'uppercase', letterSpacing: '0.05em' },
  td: { padding: '14px 16px', borderTop: '1px solid #f1f5f9', fontSize: 14, verticalAlign: 'top' },
  badge: (active) => ({
    display: 'inline-block', padding: '2px 10px', borderRadius: 20, fontSize: 11, fontWeight: 700,
    background: active ? '#dcfce7' : '#fee2e2', color: active ? '#16a34a' : '#dc2626',
  }),
  vars: { display: 'flex', flexWrap: 'wrap', gap: 4 },
  var: { background: '#eff6ff', color: '#1d4ed8', padding: '2px 8px', borderRadius: 4, fontSize: 11, fontFamily: 'monospace' },
  modal: {
    position: 'fixed', inset: 0, background: 'rgba(0,0,0,0.4)',
    display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 100,
  },
  modalBox: {
    background: '#fff', borderRadius: 12, padding: 32, width: '100%',
    maxWidth: 580, maxHeight: '90vh', overflowY: 'auto',
    boxShadow: '0 20px 60px rgba(0,0,0,0.2)',
  },
  modalTitle: { fontSize: 18, fontWeight: 700, marginBottom: 20 },
  label: { display: 'block', fontSize: 13, fontWeight: 600, color: '#374151', marginBottom: 6 },
  input: { width: '100%', padding: '9px 12px', border: '1px solid #d1d5db', borderRadius: 8, fontSize: 14, outline: 'none', marginBottom: 16 },
  row: { display: 'flex', gap: 12 },
  error: { padding: 12, background: '#fef2f2', border: '1px solid #fecaca', borderRadius: 8, fontSize: 13, color: '#dc2626', marginBottom: 16 },
}

const EMPTY = { type: '', name: '', subject: '', bodyHtml: '', variables: '', active: true }

export default function Templates() {
  const [templates, setTemplates] = useState([])
  const [editing, setEditing]     = useState(null)   // null = closed, {} = new, {id,...} = edit
  const [form, setForm]           = useState(EMPTY)
  const [err, setErr]             = useState(null)
  const [saving, setSaving]       = useState(false)

  function load() {
    api.get('/templates').then(setTemplates).catch(() => {})
  }

  useEffect(load, [])

  function openNew() {
    setForm(EMPTY); setEditing({}); setErr(null)
  }

  function openEdit(t) {
    setForm({ ...t, variables: (t.variables || []).join(', ') })
    setEditing(t); setErr(null)
  }

  function close() { setEditing(null); setErr(null) }

  function field(key) {
    return e => setForm(f => ({ ...f, [key]: e.target.value }))
  }

  async function save() {
    setSaving(true); setErr(null)
    const vars = form.variables.split(',').map(v => v.trim()).filter(Boolean)
    const payload = { type: form.type, name: form.name, subject: form.subject, bodyHtml: form.bodyHtml, variables: vars, active: form.active }
    try {
      if (editing?.id) {
        await api.put(`/templates/${editing.id}`, payload)
      } else {
        await api.post('/templates', payload)
      }
      load(); close()
    } catch (e) {
      setErr(e?.message || JSON.stringify(e))
    } finally {
      setSaving(false)
    }
  }

  async function del(t) {
    if (!confirm(`Delete template "${t.name}"?`)) return
    await api.del(`/templates/${t.id}`)
    load()
  }

  return (
    <div>
      <div style={s.h1}>Email Templates</div>
      <div style={s.sub}>Manage reusable templates. Use {'{{variable}}'} syntax in subject and body.</div>

      <div style={s.toolbar}>
        <button style={s.btnPrimary} onClick={openNew}>+ New Template</button>
      </div>

      <table style={s.table}>
        <thead>
          <tr>
            <th style={s.th}>Type</th>
            <th style={s.th}>Name</th>
            <th style={s.th}>Subject</th>
            <th style={s.th}>Variables</th>
            <th style={s.th}>Status</th>
            <th style={s.th}>Actions</th>
          </tr>
        </thead>
        <tbody>
          {templates.map(t => (
            <tr key={t.id}>
              <td style={s.td}><code style={{ background: '#f1f5f9', padding: '2px 6px', borderRadius: 4 }}>{t.type}</code></td>
              <td style={s.td}>{t.name}</td>
              <td style={s.td} title={t.subject}>{t.subject.length > 50 ? t.subject.slice(0, 50) + '…' : t.subject}</td>
              <td style={s.td}>
                <div style={s.vars}>
                  {(t.variables || []).map(v => <span key={v} style={s.var}>{`{{${v}}}`}</span>)}
                </div>
              </td>
              <td style={s.td}><span style={s.badge(t.active)}>{t.active ? 'Active' : 'Inactive'}</span></td>
              <td style={s.td}>
                <button style={s.btnSm()} onClick={() => openEdit(t)}>Edit</button>
                <button style={s.btnSm('#dc2626')} onClick={() => del(t)}>Delete</button>
              </td>
            </tr>
          ))}
          {templates.length === 0 && (
            <tr><td style={s.td} colSpan={6} style={{ textAlign: 'center', color: '#94a3b8', padding: 32 }}>No templates found</td></tr>
          )}
        </tbody>
      </table>

      {editing !== null && (
        <div style={s.modal} onClick={e => e.target === e.currentTarget && close()}>
          <div style={s.modalBox}>
            <div style={s.modalTitle}>{editing?.id ? 'Edit Template' : 'New Template'}</div>

            {err && <div style={s.error}>{err}</div>}

            <div style={s.row}>
              <div style={{ flex: 1 }}>
                <label style={s.label}>Type (unique key)</label>
                <input style={s.input} value={form.type} onChange={field('type')} placeholder="OTP" disabled={!!editing?.id} />
              </div>
              <div style={{ flex: 1 }}>
                <label style={s.label}>Name</label>
                <input style={s.input} value={form.name} onChange={field('name')} placeholder="One-Time Password" />
              </div>
            </div>

            <label style={s.label}>Subject (supports {'{{variables}}'})</label>
            <input style={s.input} value={form.subject} onChange={field('subject')} placeholder="Your OTP - {{app_name}}" />

            <label style={s.label}>Variables (comma-separated)</label>
            <input style={s.input} value={form.variables} onChange={field('variables')} placeholder="otp_value, expiry_minutes, app_name, user_name" />

            <label style={s.label}>Email Body</label>
            <RichTextEditor
              value={form.bodyHtml}
              onChange={html => setForm(f => ({ ...f, bodyHtml: html }))}
              placeholder="Write your email body here… Use {{variable}} placeholders e.g. {{otp_value}}"
            />

            <label style={{ ...s.label, display: 'flex', alignItems: 'center', gap: 8, marginBottom: 20 }}>
              <input type="checkbox" checked={form.active} onChange={e => setForm(f => ({ ...f, active: e.target.checked }))} />
              Active
            </label>

            <div style={{ display: 'flex', gap: 10 }}>
              <button style={{ ...s.btnPrimary, flex: 1 }} onClick={save} disabled={saving}>
                {saving ? 'Saving…' : 'Save Template'}
              </button>
              <button style={{ flex: 1, background: '#f1f5f9', border: 'none', borderRadius: 8, padding: '9px 20px', fontSize: 14, fontWeight: 600 }} onClick={close}>
                Cancel
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
