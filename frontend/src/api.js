const BASE = '/api/v1'

async function req(path, opts = {}) {
  const res = await fetch(BASE + path, {
    headers: { 'Content-Type': 'application/json', ...opts.headers },
    ...opts,
  })
  if (res.status === 204) return null
  const data = await res.json()
  if (!res.ok) throw data
  return data
}

export const api = {
  get:  (path)        => req(path),
  post: (path, body)  => req(path, { method: 'POST', body: JSON.stringify(body) }),
  put:  (path, body)  => req(path, { method: 'PUT',  body: JSON.stringify(body) }),
  del:  (path)        => req(path, { method: 'DELETE' }),
}
