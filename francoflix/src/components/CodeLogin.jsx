import { useState } from 'react'
import Logo from './Logo'
import { api } from '../api'

export default function CodeLogin({ onLogin }) {
  const [code, setCode] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const format = (v) => {
    const raw = v.toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 8)
    return raw.length > 4 ? raw.slice(0, 4) + '-' + raw.slice(4) : raw
  }

  const submit = async (e) => {
    e.preventDefault()
    setError('')
    setBusy(true)
    try {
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
          autoFocus
          autoComplete="one-time-code"
          spellCheck="false"
          inputMode="text"
        />
        {error && <p className="login__error">{error}</p>}
        <button className="btn btn--red" disabled={busy || code.length < 9}>
          {busy ? 'Ingresando…' : 'Ingresar'}
        </button>
        <a className="login__link" href="#/panel">Panel de administración</a>
      </form>
    </div>
  )
}
