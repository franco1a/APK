import { useState } from 'react'
import Logo from './Logo'
import { api, getServer, setServer } from '../api'
import { isNative } from '../tv'

export default function CodeLogin({ onLogin }) {
  const [code, setCode] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  // En el APK la página vive dentro de la app: hace falta saber dónde está el servidor.
  const needServer = isNative
  const [showServer, setShowServer] = useState(needServer && !getServer())
  const [server, setServerInput] = useState(getServer())

  const format = (v) => {
    const raw = v.toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 8)
    return raw.length > 4 ? raw.slice(0, 4) + '-' + raw.slice(4) : raw
  }

  const submit = async (e) => {
    e.preventDefault()
    setError('')
    setBusy(true)
    try {
      let url = server.trim()
      if (url && !/^https?:\/\//i.test(url)) url = 'http://' + url
      if (needServer && !url) { setShowServer(true); throw new Error('Escribí la dirección del servidor.') }
      setServer(url)
      setServerInput(url)
      const r = await api('/api/login', { method: 'POST', body: { code } })
      onLogin(r)
    } catch (err) {
      setError(err.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="login">
      <div className="login__bg" />
      <div className="gate__logo"><Logo size={34} /></div>
      <form className="login__box" onSubmit={submit}>
        <h1>Ingresá tu código</h1>
        <p className="login__hint">Usá el código de 8 caracteres que te dio el administrador.</p>
        <input
          className="login__code"
          value={code}
          onChange={(e) => setCode(format(e.target.value))}
          placeholder="XXXX-XXXX"
          autoFocus={!showServer}
          autoComplete="one-time-code"
          spellCheck="false"
          inputMode="text"
        />
        {error && <p className="login__error">{error}</p>}
        <button className="btn btn--red" disabled={busy || code.length < 9}>
          {busy ? 'Ingresando…' : 'Ingresar'}
        </button>
        <button type="button" className="login__link" onClick={() => setShowServer((s) => !s)}>
          Configurar servidor
        </button>
        {showServer && (
          <label className="login__serverbox">
            <span>Dirección del servidor</span>
            <input
              className="login__server"
              value={server}
              onChange={(e) => setServerInput(e.target.value)}
              placeholder={needServer ? 'ej.: 192.168.1.10:3001 o https://mi-servidor.com' : 'Vacío = este mismo servidor'}
              autoFocus={needServer && !server}
              inputMode="url"
              autoCapitalize="none"
              spellCheck="false"
            />
          </label>
        )}
      </form>
    </div>
  )
}
