import { useCallback, useEffect, useState } from 'react'
import Logo from '../components/Logo'
import { api, getPanelServer, setPanelServer, defaultPanelServer, normalizeServer } from '../api'
import './panel.css'

const fmtDate = (t) => (t ? new Date(t).toLocaleString('es-AR', { dateStyle: 'short', timeStyle: 'short' }) : '—')

export default function Panel() {
  const [token, setToken] = useState(() => localStorage.getItem('ff-admin') || '')
  const [status, setStatus] = useState(null)
  const [tab, setTab] = useState('repos')
  const [adminUser, setAdminUser] = useState(() => localStorage.getItem('ff-admin-user') || '')

  const saveToken = (t, user) => {
    if (t) localStorage.setItem('ff-admin', t)
    else localStorage.removeItem('ff-admin')
    if (user) { localStorage.setItem('ff-admin-user', user); setAdminUser(user) }
    setToken(t)
  }

  useEffect(() => {
    api('/api/admin/status', { token }).then(setStatus).catch((e) => setStatus({ error: e.message }))
  }, [token])

  if (!status) return <div className="pn-center"><div className="spinner" /></div>
  if (status.error || status.needsSetup || !status.loggedIn) {
    return (
      <AdminLogin
        initialError={status.error}
        setup={!status.error && status.needsSetup}
        reset={status.reset}
        onDone={(t, user) => { saveToken(t, user); setStatus(null) }}
      />
    )
  }

  const logout = async () => {
    try { await api('/api/admin/logout', { method: 'POST', token }) } catch { /* nada */ }
    saveToken('')
  }

  return (
    <div className="pn">
      <aside className="pn-side">
        <div className="pn-brand"><Logo size={24} /><small>Panel de control</small></div>
        {[['repos', 'Repositorios'], ['accounts', 'Cuentas y códigos'], ['settings', 'Ajustes']].map(([id, label]) => (
          <button key={id} className={tab === id ? 'on' : ''} onClick={() => setTab(id)}>{label}</button>
        ))}
        <div className="pn-side__foot">
          <small className="pn-muted pn-server" title={getPanelServer() || defaultPanelServer()}>{adminUser ? adminUser + ' · ' : ''}{getPanelServer() || defaultPanelServer()}</small>
          {!getPanelServer() && <a href="#/">Abrir la app ↗</a>}
          <button onClick={logout}>Cerrar sesión</button>
        </div>
      </aside>
      <main className="pn-main">
        {tab === 'repos' && <Repos token={token} onAuthError={() => saveToken('')} />}
        {tab === 'accounts' && <Accounts token={token} onAuthError={() => saveToken('')} />}
        {tab === 'settings' && <Settings token={token} user={adminUser} onUser={(u) => saveToken(token, u)} />}
      </main>
    </div>
  )
}

// Ingreso al panel: dirección del servidor, usuario y contraseña.
function AdminLogin({ setup: initialSetup, reset, initialError, onDone }) {
  const [server, setServer] = useState(() => getPanelServer() || defaultPanelServer())
  const [user, setUser] = useState(() => localStorage.getItem('ff-admin-user') || 'admin')
  const [password, setPassword] = useState('')
  const [repeat, setRepeat] = useState('')
  const [setup, setSetup] = useState(!!initialSetup)
  const [error, setError] = useState(initialError || '')
  const [info, setInfo] = useState(reset ? 'Recuperación activada: elegí un usuario y una contraseña nuevos. Tus cuentas y repositorios se conservan.' : '')
  const [busy, setBusy] = useState(false)

  const submit = async (e) => {
    e.preventDefault()
    setError('')
    setInfo('')
    const url = normalizeServer(server)
    if (!url) return setError('Escribí la dirección del servidor, por ejemplo http://francotv.lat/francoflix')
    setServer(url)
    setPanelServer(url)
    setBusy(true)
    try {
      // Primero se comprueba que en esa dirección haya un servidor de FrancoFlix.
      const st = await api('/api/admin/status')
      if (st.needsSetup && !setup) {
        setSetup(true)
        setInfo(st.reset
          ? 'Recuperación activada: elegí un usuario y una contraseña nuevos. Tus cuentas y repositorios se conservan.'
          : 'Conectado. Todavía no hay administrador en este servidor: elegí usuario y contraseña y repetí la contraseña.')
        return
      }
      if (!st.needsSetup && setup) setSetup(false)
      if (st.needsSetup && password !== repeat) return setError('Las contraseñas no coinciden.')
      const r = await api(st.needsSetup ? '/api/admin/setup' : '/api/admin/login', { method: 'POST', body: { user: user.trim(), password } })
      onDone(r.token, r.user || user.trim())
    } catch (err) {
      setError(err.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="pn-center">
      <form className="pn-card pn-login" onSubmit={submit} noValidate>
        <Logo size={32} />
        <h1>{setup ? 'Crear administrador' : 'Panel de control'}</h1>
        <p className="pn-muted">{setup ? 'Elegí el usuario y la contraseña del administrador.' : 'Ingresá la dirección de tu servidor, tu usuario y tu contraseña.'}</p>
        <label className="pn-field">
          <span>Dirección del servidor (URL)</span>
          <input type="text" name="server" inputMode="url" autoCapitalize="none" autoCorrect="off" spellCheck={false} placeholder="http://francotv.lat/francoflix"
            value={server} onChange={(e) => setServer(e.target.value)} />
        </label>
        <label className="pn-field">
          <span>Usuario</span>
          <input autoCapitalize="none" autoCorrect="off" spellCheck={false} autoComplete="username" placeholder="admin" value={user} onChange={(e) => setUser(e.target.value)} />
        </label>
        <label className="pn-field">
          <span>Contraseña</span>
          <input type="password" autoComplete={setup ? 'new-password' : 'current-password'} placeholder="Contraseña" value={password} onChange={(e) => setPassword(e.target.value)} autoFocus />
        </label>
        {setup && (
          <label className="pn-field">
            <span>Repetir contraseña</span>
            <input type="password" autoComplete="new-password" placeholder="Repetir contraseña" value={repeat} onChange={(e) => setRepeat(e.target.value)} />
          </label>
        )}
        {info && <p className="pn-ok">{info}</p>}
        {error && <p className="pn-error">{error}</p>}
        <button className="pn-btn pn-btn--primary" disabled={busy || !password || !server.trim()}>{busy ? 'Conectando…' : setup ? 'Crear y entrar' : 'Entrar'}</button>
        <details className="pn-help">
          <summary>¿Olvidaste el usuario o la contraseña?</summary>
          <p>En aaPanel abrí <b>Archivos</b>, entrá a la carpeta <code>francoflix/api/data</code> y creá un archivo vacío llamado <code>reset.txt</code>. Después volvé acá y tocá <b>Entrar</b>: vas a poder elegir un usuario y una contraseña nuevos. Tus cuentas y repositorios no se borran.</p>
        </details>
      </form>
    </div>
  )
}

function useAdminList(path, token, onAuthError) {
  const [list, setList] = useState(null)
  const [error, setError] = useState('')
  const reload = useCallback(async () => {
    try { setList(await api(path, { token })) } catch (e) {
      if (e.status === 401) onAuthError()
      else setError(e.message)
    }
  }, [path, token, onAuthError])
  useEffect(() => { reload() }, [reload])
  return [list, reload, error]
}

// ---------------- Repositorios ----------------
function Repos({ token, onAuthError }) {
  const [repos, reload, loadError] = useAdminList('/api/admin/repos', token, onAuthError)
  const [mode, setMode] = useState('url')
  const [url, setUrl] = useState('')
  const [json, setJson] = useState('')
  const [name, setName] = useState('')
  const [fileName, setFileName] = useState('')
  const [busy, setBusy] = useState('')
  const [msg, setMsg] = useState(null)
  const [preview, setPreview] = useState(null)

  const run = async (key, fn, ok) => {
    setBusy(key); setMsg(null)
    try { await fn(); await reload(); if (ok) setMsg({ ok: true, text: ok }) } catch (e) { setMsg({ ok: false, text: e.message }) } finally { setBusy('') }
  }

  const add = (e) => {
    e.preventDefault()
    run('add', async () => {
      const r = await api('/api/admin/repos', { method: 'POST', token, body: { ...(mode === 'url' ? { url } : { json }), name } })
      setUrl(''); setJson(''); setName(''); setFileName('')
      setMsg({ ok: true, text: `Se agregó "${r.name}" con ${r.count} título(s). Ya aparece en la app.` + (r.skippedLive ? ` Se descartaron ${r.skippedLive} canales en vivo (la app es solo de películas y series).` : '') + (r.errors.length ? ` Se omitieron ${r.errors.length} con errores.` : '') })
    })
  }

  const openPreview = async (r) => {
    try {
      const d = await api(`/api/admin/repos/${r.id}/items`, { token })
      setPreview({ repo: r, items: Array.isArray(d) ? d : d.items, total: Array.isArray(d) ? d.length : d.total })
    } catch (e) { setMsg({ ok: false, text: e.message }) }
  }

  const loadFile = (e) => {
    const f = e.target.files?.[0]
    if (!f) return
    if (f.size > 100_000_000) { setMsg({ ok: false, text: 'El archivo es demasiado grande (máx. 100 MB). Subilo a tu servidor y agregalo con "Desde una URL".' }); return }
    const reader = new FileReader()
    reader.onload = () => {
      setJson(String(reader.result || ''))
      setFileName(f.name)
      if (!name) setName(f.name.replace(/\.[a-z0-9]{2,5}$/i, ''))
    }
    reader.readAsText(f)
    e.target.value = ''
  }

  return (
    <>
      <header className="pn-head">
        <h1>Repositorios</h1>
        <p className="pn-muted">Los títulos de los repositorios activos aparecen en la app para todas las cuentas.</p>
      </header>

      <form className="pn-card" onSubmit={add}>
        <h2>Agregar repositorio</h2>
        <div className="pn-tabs">
          <button type="button" className={mode === 'url' ? 'on' : ''} onClick={() => setMode('url')}>Desde una URL</button>
          <button type="button" className={mode === 'json' ? 'on' : ''} onClick={() => setMode('json')}>Pegar o subir archivo</button>
        </div>
        {mode === 'url' ? (
          <input placeholder="https://ejemplo.com/mi-lista.m3u  o  https://ejemplo.com/mi-repositorio.json" value={url} onChange={(e) => setUrl(e.target.value)} />
        ) : (
          <>
            <label className="pn-file">
              <input type="file" accept=".m3u,.m3u8,.json,.txt,audio/x-mpegurl,application/vnd.apple.mpegurl,application/json,text/plain" onChange={loadFile} />
              <span>📂 Elegir archivo .m3u / .m3u8 / .json</span>
              {fileName && <small>{fileName} cargado</small>}
            </label>
            <textarea rows={8} placeholder={'#EXTM3U\n#EXTINF:-1 tvg-logo="https://.../poster.jpg" group-title="Familia",Mi video\nhttps://.../mi-video.mp4\n\n…o un JSON de FrancoFlix: { "name": "...", "items": [ ... ] }'} value={json} onChange={(e) => { setJson(e.target.value); setFileName('') }} />
          </>
        )}
        <input placeholder="Nombre para mostrar en la app (opcional)" value={name} onChange={(e) => setName(e.target.value)} />
        <p className="pn-muted pn-small">
          Acepta listas <b>M3U / M3U8</b> (con <code>#EXTINF</code>, <code>tvg-logo</code> y <code>group-title</code>) y el formato JSON de FrancoFlix.
          Los episodios con <code>S01E02</code>, <code>1x02</code> o <code>T1 E2</code> en el título se agrupan como serie.
        </p>
        <button className="pn-btn pn-btn--primary" disabled={busy === 'add' || (mode === 'url' ? !url : !json)}>
          {busy === 'add' ? 'Cargando…' : 'Agregar'}
        </button>
      </form>

      {msg && <p className={msg.ok ? 'pn-ok' : 'pn-error'}>{msg.text}</p>}
      {loadError && <p className="pn-error">{loadError}</p>}

      <div className="pn-card">
        <h2>Tus repositorios</h2>
        {!repos ? <div className="spinner" /> : repos.length === 0 ? (
          <p className="pn-muted">No agregaste ningún repositorio. La app se muestra vacía hasta que agregues uno.</p>
        ) : (
          <table className="pn-table">
            <thead><tr><th>Nombre</th><th>Títulos</th><th>Origen</th><th>Actualizado</th><th>Estado</th><th /></tr></thead>
            <tbody>
              {repos.map((r) => (
                <tr key={r.id} className={r.enabled ? '' : 'off'}>
                  <td><b>{r.name}</b>{r.description && <small>{r.description}</small>}{r.errors.length > 0 && <small className="pn-warn">{r.errors.length} título(s) omitidos por errores</small>}</td>
                  <td>{r.count}</td>
                  <td>{r.format === 'm3u' ? 'M3U · ' : 'JSON · '}{r.source === 'url' ? <span className="pn-url" title={r.url}>URL</span> : 'Manual'}</td>
                  <td>{fmtDate(r.updatedAt)}</td>
                  <td>
                    <button className={`pn-switch ${r.enabled ? 'on' : ''}`} onClick={() => run('t' + r.id, () => api(`/api/admin/repos/${r.id}`, { method: 'PATCH', token, body: { enabled: !r.enabled } }))}>
                      {r.enabled ? 'Activo' : 'Oculto'}
                    </button>
                  </td>
                  <td className="pn-actions">
                    <button onClick={() => openPreview(r)}>Ver</button>
                    {r.url && <button disabled={busy === 'r' + r.id} onClick={() => run('r' + r.id, () => api(`/api/admin/repos/${r.id}/refresh`, { method: 'POST', token }), `"${r.name}" actualizado.`)}>{busy === 'r' + r.id ? '…' : 'Actualizar'}</button>}
                    <button className="danger" onClick={() => confirm(`¿Eliminar "${r.name}"? Sus títulos desaparecen de la app.`) && run('d' + r.id, () => api(`/api/admin/repos/${r.id}`, { method: 'DELETE', token }))}>Eliminar</button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      {preview && (
        <div className="pn-modal" onClick={() => setPreview(null)}>
          <div className="pn-card pn-modal__box" onClick={(e) => e.stopPropagation()}>
            <div className="pn-modal__head"><h2>{preview.repo.name}</h2><button onClick={() => setPreview(null)}>✕</button></div>
            <p className="pn-small">{preview.total} título(s){preview.total > preview.items.length ? ` · se muestran los primeros ${preview.items.length}` : ''}{preview.repo.skippedLive ? ` · ${preview.repo.skippedLive} canales en vivo descartados` : ''}</p>
            <table className="pn-table">
              <thead><tr><th>Título</th><th>Tipo</th><th>Año</th><th>Géneros</th></tr></thead>
              <tbody>
                {preview.items.map((it) => (
                  <tr key={it.id}>
                    <td>{it.title}</td>
                    <td>{it.type === 'series' ? `Serie (${it.episodeCount ?? it.episodes?.length ?? 0} ep.)` : 'Película'}</td>
                    <td>{it.year || '—'}</td>
                    <td>{it.genres.join(', ') || '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            {preview.repo.errors.length > 0 && (
              <>
                <h3>Omitidos</h3>
                <ul className="pn-small">{preview.repo.errors.map((e, i) => <li key={i}>{e}</li>)}</ul>
              </>
            )}
          </div>
        </div>
      )}
    </>
  )
}

// ---------------- Cuentas ----------------
function Accounts({ token, onAuthError }) {
  const [accounts, reload, loadError] = useAdminList('/api/admin/accounts', token, onAuthError)
  const [name, setName] = useState('')
  const [days, setDays] = useState('0')
  const [msg, setMsg] = useState(null)
  const [copied, setCopied] = useState('')

  const run = async (fn, ok) => {
    setMsg(null)
    try { await fn(); await reload(); if (ok) setMsg({ ok: true, text: ok }) } catch (e) { setMsg({ ok: false, text: e.message }) }
  }
  const patch = (a, body, ok) => run(() => api(`/api/admin/accounts/${a.id}`, { method: 'PATCH', token, body }), ok)

  const create = (e) => {
    e.preventDefault()
    run(async () => {
      const a = await api('/api/admin/accounts', { method: 'POST', token, body: { name, days: Number(days) } })
      setName('')
      setMsg({ ok: true, text: `Cuenta "${a.name}" creada. Código para ingresar: ${a.code}` })
    })
  }

  const copy = async (code) => {
    try { await navigator.clipboard.writeText(code); setCopied(code); setTimeout(() => setCopied(''), 1500) } catch { /* sin portapapeles */ }
  }

  return (
    <>
      <header className="pn-head">
        <h1>Cuentas y códigos</h1>
        <p className="pn-muted">Cada cuenta tiene un código. Con ese código se inicia sesión en la app.</p>
      </header>

      <form className="pn-card pn-inline" onSubmit={create}>
        <h2>Nueva cuenta</h2>
        <input placeholder="Nombre (ej.: Living, Juan, TV cuarto)" value={name} onChange={(e) => setName(e.target.value)} />
        <select value={days} onChange={(e) => setDays(e.target.value)}>
          <option value="0">Sin vencimiento</option>
          <option value="7">7 días</option>
          <option value="30">30 días</option>
          <option value="90">90 días</option>
          <option value="365">1 año</option>
        </select>
        <button className="pn-btn pn-btn--primary" disabled={!name.trim()}>Crear cuenta</button>
      </form>

      {msg && <p className={msg.ok ? 'pn-ok' : 'pn-error'}>{msg.text}</p>}
      {loadError && <p className="pn-error">{loadError}</p>}

      <div className="pn-card">
        {!accounts ? <div className="spinner" /> : accounts.length === 0 ? (
          <p className="pn-muted">Todavía no hay cuentas. Creá una para poder entrar a la app.</p>
        ) : (
          <table className="pn-table">
            <thead><tr><th>Nombre</th><th>Código</th><th>Equipos</th><th>Último ingreso</th><th>Vence</th><th>Estado</th><th /></tr></thead>
            <tbody>
              {accounts.map((a) => {
                const expired = a.expiresAt && a.expiresAt < Date.now()
                return (
                  <tr key={a.id} className={a.enabled && !expired ? '' : 'off'}>
                    <td><b>{a.name}</b></td>
                    <td><button className="pn-code" onClick={() => copy(a.code)} title="Copiar">{copied === a.code ? '¡Copiado!' : a.code}</button></td>
                    <td>{a.devices}</td>
                    <td>{fmtDate(a.lastLogin)}</td>
                    <td>{a.expiresAt ? <span className={expired ? 'pn-warn' : ''}>{fmtDate(a.expiresAt)}</span> : 'Nunca'}</td>
                    <td>
                      <button className={`pn-switch ${a.enabled ? 'on' : ''}`} onClick={() => patch(a, { enabled: !a.enabled })}>
                        {a.enabled ? 'Activa' : 'Desactivada'}
                      </button>
                    </td>
                    <td className="pn-actions">
                      <button onClick={() => confirm('Se genera un código nuevo y se cierra la sesión en todos los equipos de esta cuenta. ¿Seguir?') && patch(a, { regenerate: true }, 'Código nuevo generado.')}>Nuevo código</button>
                      <button onClick={() => patch(a, { logoutAll: true }, `Se cerró la sesión de "${a.name}" en todos los equipos.`)}>Cerrar sesiones</button>
                      <button className="danger" onClick={() => confirm(`¿Eliminar la cuenta "${a.name}"?`) && run(() => api(`/api/admin/accounts/${a.id}`, { method: 'DELETE', token }))}>Eliminar</button>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        )}
      </div>
    </>
  )
}

// ---------------- Ajustes ----------------
function Settings({ token, user, onUser }) {
  const [current, setCurrent] = useState('')
  const [newUser, setNewUser] = useState(user || 'admin')
  const [password, setPassword] = useState('')
  const [msg, setMsg] = useState(null)
  const submit = async (e) => {
    e.preventDefault()
    try {
      const r = await api('/api/admin/password', { method: 'POST', token, body: { current, user: newUser.trim(), password } })
      setCurrent(''); setPassword('')
      onUser(r.user || newUser.trim())
      setMsg({ ok: true, text: password ? 'Usuario y contraseña actualizados.' : 'Usuario actualizado.' })
    } catch (err) { setMsg({ ok: false, text: err.message }) }
  }
  return (
    <>
      <header className="pn-head"><h1>Ajustes</h1></header>
      <form className="pn-card pn-narrow" onSubmit={submit}>
        <h2>Usuario y contraseña del administrador</h2>
        <label className="pn-field"><span>Usuario</span>
          <input autoCapitalize="none" value={newUser} onChange={(e) => setNewUser(e.target.value)} /></label>
        <label className="pn-field"><span>Contraseña nueva (dejala vacía para no cambiarla)</span>
          <input type="password" autoComplete="new-password" placeholder="Mínimo 6 caracteres" value={password} onChange={(e) => setPassword(e.target.value)} /></label>
        <label className="pn-field"><span>Contraseña actual (para confirmar)</span>
          <input type="password" autoComplete="current-password" value={current} onChange={(e) => setCurrent(e.target.value)} /></label>
        {msg && <p className={msg.ok ? 'pn-ok' : 'pn-error'}>{msg.text}</p>}
        <button className="pn-btn pn-btn--primary" disabled={!current || !newUser.trim()}>Guardar</button>
      </form>
    </>
  )
}
