import express from 'express'
import crypto from 'node:crypto'
import path from 'node:path'
import fs from 'node:fs'
import { db, save, DATA_DIR } from './db.js'
import { parseRepo, parseText, fetchRepo } from './repo.js'

const PORT = Number(process.env.PORT || 3001)
const DIST = path.join(import.meta.dirname, '..', 'dist')
const SESSION_DAYS = 90

const app = express()
app.use(express.json({ limit: '10mb' }))
app.set('trust proxy', 1)

// Permite que la app instalada (APK) hable con este servidor desde otro origen.
// Las sesiones usan tokens en el encabezado Authorization, no cookies.
// Forma universal "api/?r=/ruta" (la misma que usa la versión PHP).
app.use((req, _res, next) => {
  if (['/api', '/api/', '/api/index.php'].includes(req.path) && typeof req.query.r === 'string' && req.query.r.startsWith('/')) {
    req.url = '/api' + req.query.r
  }
  const override = String(req.get('x-ff-method') || '').toUpperCase()
  if (req.method === 'POST' && ['PATCH', 'DELETE', 'PUT'].includes(override)) req.method = override
  next()
})

app.use('/api', (req, res, next) => {
  res.set('Access-Control-Allow-Origin', '*')
  res.set('Access-Control-Allow-Headers', 'Authorization, Content-Type, X-FF-Token, X-FF-Method')
  res.set('Access-Control-Allow-Methods', 'GET, POST, PATCH, DELETE, OPTIONS')
  if (req.method === 'OPTIONS') return res.sendStatus(204)
  next()
})

// ---------- utilidades ----------
const id = () => crypto.randomBytes(8).toString('hex')
const token = () => crypto.randomBytes(32).toString('base64url')
const hashToken = (t) => crypto.createHash('sha256').update(t).digest('hex')
const CODE_CHARS = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789' // sin 0/O/1/I para que no se confundan
function newCode() {
  const bytes = crypto.randomBytes(8)
  const raw = [...bytes].map((b) => CODE_CHARS[b % CODE_CHARS.length]).join('')
  return raw.slice(0, 4) + '-' + raw.slice(4)
}
const normCode = (c) => String(c || '').toUpperCase().replace(/[^A-Z0-9]/g, '')

function hashPassword(pw, salt = crypto.randomBytes(16).toString('hex')) {
  return { salt, hash: crypto.scryptSync(pw, salt, 64).toString('hex') }
}
function checkPassword(pw, { salt, hash }) {
  const h = crypto.scryptSync(pw, salt, 64)
  return crypto.timingSafeEqual(h, Buffer.from(hash, 'hex'))
}

// Límite simple de intentos para logins (por IP).
const attempts = new Map()
function rateLimit(req, res, next) {
  const key = req.ip + req.path
  const now = Date.now()
  const a = (attempts.get(key) || []).filter((t) => now - t < 10 * 60_000)
  if (a.length >= 10) return res.status(429).json({ error: 'Demasiados intentos. Probá de nuevo en unos minutos.' })
  a.push(now)
  attempts.set(key, a)
  next()
}

function bearer(req) {
  if (req.get('x-ff-token')) return req.get('x-ff-token')
  const h = req.get('authorization') || ''
  return h.startsWith('Bearer ') ? h.slice(7) : ''
}
function findSession(list, req) {
  const t = bearer(req)
  if (!t) return null
  const h = hashToken(t)
  const s = list.find((x) => x.tokenHash === h)
  if (!s || s.expiresAt < Date.now()) return null
  return s
}
function requireAdmin(req, res, next) {
  if (!findSession(db().adminSessions, req)) return res.status(401).json({ error: 'Sesión de administrador inválida.' })
  next()
}
function requireUser(req, res, next) {
  const s = findSession(db().sessions, req)
  const acc = s && db().accounts.find((a) => a.id === s.accountId)
  if (!acc || !acc.enabled) return res.status(401).json({ error: 'Tu sesión terminó. Ingresá tu código de nuevo.' })
  if (acc.expiresAt && acc.expiresAt < Date.now()) return res.status(401).json({ error: 'Tu cuenta venció.' })
  s.lastSeen = Date.now()
  req.account = acc
  next()
}
function newSession(list, extra) {
  const t = token()
  list.push({ tokenHash: hashToken(t), createdAt: Date.now(), expiresAt: Date.now() + SESSION_DAYS * 864e5, ...extra })
  return t
}

const publicAccount = (a) => ({
  id: a.id, name: a.name, code: a.code, enabled: a.enabled, createdAt: a.createdAt,
  expiresAt: a.expiresAt || null, lastLogin: a.lastLogin || null,
  devices: db().sessions.filter((s) => s.accountId === a.id && s.expiresAt > Date.now()).length,
})
const publicRepo = (r) => ({
  id: r.id, name: r.name, description: r.description, url: r.url, source: r.source, format: r.format || 'json', enabled: r.enabled,
  count: r.items.length, skippedLive: r.skippedLive || 0, errors: r.errors, createdAt: r.createdAt, updatedAt: r.updatedAt,
})

// Prueba de conexión
app.get('/api/ping', (_req, res) => res.json({ ok: true, app: 'FrancoFlix', node: process.version, administrador_creado: !!db().admin, mensaje: 'El servidor de FrancoFlix funciona.' }))

// ---------- administrador ----------
// Recuperar acceso: crear el archivo data/reset.txt junto a la base de datos.
const resetFile = () => ['reset.txt', 'RESET.txt', 'reset', 'RESET'].map((f) => path.join(DATA_DIR, f)).find((f) => fs.existsSync(f))
const adminUser = () => db().admin?.user || 'admin'
const normUser = (u) => String(u || '').trim().toLowerCase()

app.get('/api/admin/status', (req, res) => {
  res.json({ needsSetup: !db().admin || !!resetFile(), reset: !!db().admin && !!resetFile(), loggedIn: !!findSession(db().adminSessions, req), app: 'FrancoFlix' })
})

app.post('/api/admin/setup', rateLimit, (req, res) => {
  const reset = resetFile()
  if (db().admin && !reset) return res.status(409).json({ error: 'El administrador ya fue creado. Ingresá con tu usuario y contraseña.' })
  const { password } = req.body || {}
  const user = String(req.body?.user || '').trim().slice(0, 40) || 'admin'
  if (typeof password !== 'string' || password.length < 6) return res.status(400).json({ error: 'La contraseña debe tener al menos 6 caracteres.' })
  db().admin = { ...hashPassword(password), user }
  db().adminSessions = []
  const t = newSession(db().adminSessions)
  save()
  if (reset) fs.rmSync(reset, { force: true })
  res.json({ token: t, user })
})

const loginFails = new Map()
app.post('/api/admin/login', (req, res) => {
  const now = Date.now()
  const fails = (loginFails.get(req.ip) || []).filter((t) => now - t < 10 * 60_000)
  if (fails.length >= 10) return res.status(429).json({ error: 'Demasiados intentos fallidos. Esperá 10 minutos y probá de nuevo.' })
  const { password, user } = req.body || {}
  const userOk = !normUser(user) || normUser(user) === normUser(adminUser())
  if (!db().admin || typeof password !== 'string' || !userOk || !checkPassword(password, db().admin)) {
    loginFails.set(req.ip, [...fails, now])
    return res.status(401).json({ error: db().admin ? 'Usuario o contraseña incorrectos.' : 'Todavía no se creó el administrador.' })
  }
  loginFails.delete(req.ip)
  if (!db().admin.user) db().admin.user = String(user || '').trim() || 'admin'
  db().adminSessions = db().adminSessions.filter((s) => s.expiresAt > Date.now())
  const t = newSession(db().adminSessions)
  save()
  res.json({ token: t, user: adminUser() })
})

app.get('/api/admin/me', requireAdmin, (_req, res) => res.json({ user: adminUser() }))

app.post('/api/admin/logout', requireAdmin, (req, res) => {
  const h = hashToken(bearer(req))
  db().adminSessions = db().adminSessions.filter((s) => s.tokenHash !== h)
  save()
  res.json({ ok: true })
})

app.post('/api/admin/password', requireAdmin, (req, res) => {
  const { current, password } = req.body || {}
  if (!checkPassword(String(current || ''), db().admin)) return res.status(400).json({ error: 'La contraseña actual no es correcta.' })
  const user = String(req.body?.user || '').trim().slice(0, 40) || adminUser()
  if (!password && req.body?.user) { db().admin.user = user; save(); return res.json({ ok: true, user }) }
  if (typeof password !== 'string' || password.length < 6) return res.status(400).json({ error: 'La contraseña nueva debe tener al menos 6 caracteres.' })
  db().admin = { ...hashPassword(password), user }
  save()
  res.json({ ok: true })
})

// Cuentas
app.get('/api/admin/accounts', requireAdmin, (_req, res) => res.json(db().accounts.map(publicAccount)))

app.post('/api/admin/accounts', requireAdmin, (req, res) => {
  const name = String(req.body?.name || '').trim().slice(0, 60)
  if (!name) return res.status(400).json({ error: 'Poné un nombre para la cuenta.' })
  const days = Number(req.body?.days || 0)
  let code
  do code = newCode(); while (db().accounts.some((a) => normCode(a.code) === normCode(code)))
  const acc = {
    id: id(), name, code, enabled: true, createdAt: Date.now(),
    expiresAt: days > 0 ? Date.now() + days * 864e5 : null,
  }
  db().accounts.push(acc)
  save()
  res.json(publicAccount(acc))
})

app.patch('/api/admin/accounts/:id', requireAdmin, (req, res) => {
  const acc = db().accounts.find((a) => a.id === req.params.id)
  if (!acc) return res.status(404).json({ error: 'Cuenta no encontrada.' })
  if (typeof req.body?.enabled === 'boolean') acc.enabled = req.body.enabled
  if (typeof req.body?.name === 'string' && req.body.name.trim()) acc.name = req.body.name.trim().slice(0, 60)
  if (req.body?.days !== undefined) {
    const d = Number(req.body.days)
    acc.expiresAt = d > 0 ? Date.now() + d * 864e5 : null
  }
  if (req.body?.regenerate) {
    do acc.code = newCode(); while (db().accounts.some((a) => a !== acc && normCode(a.code) === normCode(acc.code)))
    db().sessions = db().sessions.filter((s) => s.accountId !== acc.id) // cierra sesión en todos los equipos
  }
  if (req.body?.logoutAll) db().sessions = db().sessions.filter((s) => s.accountId !== acc.id)
  save()
  res.json(publicAccount(acc))
})

app.delete('/api/admin/accounts/:id', requireAdmin, (req, res) => {
  db().accounts = db().accounts.filter((a) => a.id !== req.params.id)
  db().sessions = db().sessions.filter((s) => s.accountId !== req.params.id)
  save()
  res.json({ ok: true })
})

// Repositorios
app.get('/api/admin/repos', requireAdmin, (_req, res) => res.json(db().repos.map(publicRepo)))

app.get('/api/admin/repos/:id/items', requireAdmin, (req, res) => {
  const r = db().repos.find((x) => x.id === req.params.id)
  if (!r) return res.status(404).json({ error: 'Repositorio no encontrado.' })
  res.json({ total: r.items.length, items: r.items.slice(0, 1000).map(({ episodes, ...it }) => (episodes?.length ? { ...it, episodeCount: episodes.length } : it)) })
})

app.post('/api/admin/repos', requireAdmin, async (req, res) => {
  try {
    const { url, json } = req.body || {}
    const customName = String(req.body?.name || '').trim().slice(0, 80)
    let parsed, source
    if (url) { parsed = await fetchRepo(String(url).trim()); source = 'url' }
    else if (json) {
      parsed = typeof json === 'string' ? parseText(json, customName || 'Lista M3U') : { ...parseRepo(json), format: 'json' }
      source = 'manual'
    } else throw new Error('Pegá la URL, el contenido JSON o la lista M3U.')
    if (customName) parsed.name = customName
    if (parsed.items.length === 0) throw new Error('El repositorio no tiene ningún título válido. ' + parsed.errors.slice(0, 3).join(' '))
    const repo = { id: id(), url: url ? String(url).trim() : '', source, enabled: true, createdAt: Date.now(), updatedAt: Date.now(), customName: !!customName, ...parsed }
    db().repos.push(repo)
    save()
    res.json(publicRepo(repo))
  } catch (e) {
    res.status(400).json({ error: e.message })
  }
})

app.post('/api/admin/repos/:id/refresh', requireAdmin, async (req, res) => {
  const r = db().repos.find((x) => x.id === req.params.id)
  if (!r) return res.status(404).json({ error: 'Repositorio no encontrado.' })
  if (!r.url) return res.status(400).json({ error: 'Este repositorio se cargó a mano; no tiene URL para actualizar.' })
  try {
    const keepName = r.customName ? { name: r.name } : {}
    Object.assign(r, await fetchRepo(r.url), keepName, { updatedAt: Date.now() })
    save()
    res.json(publicRepo(r))
  } catch (e) {
    res.status(400).json({ error: e.message })
  }
})

app.patch('/api/admin/repos/:id', requireAdmin, (req, res) => {
  const r = db().repos.find((x) => x.id === req.params.id)
  if (!r) return res.status(404).json({ error: 'Repositorio no encontrado.' })
  if (typeof req.body?.enabled === 'boolean') r.enabled = req.body.enabled
  save()
  res.json(publicRepo(r))
})

app.delete('/api/admin/repos/:id', requireAdmin, (req, res) => {
  db().repos = db().repos.filter((r) => r.id !== req.params.id)
  save()
  res.json({ ok: true })
})

// ---------- app (usuarios) ----------
app.post('/api/login', rateLimit, (req, res) => {
  const code = normCode(req.body?.code)
  const acc = code && db().accounts.find((a) => normCode(a.code) === code)
  if (!acc) return res.status(401).json({ error: 'Código incorrecto.' })
  if (!acc.enabled) return res.status(403).json({ error: 'Esta cuenta está desactivada.' })
  if (acc.expiresAt && acc.expiresAt < Date.now()) return res.status(403).json({ error: 'Esta cuenta venció.' })
  db().sessions = db().sessions.filter((s) => s.expiresAt > Date.now())
  const t = newSession(db().sessions, { accountId: acc.id, device: String(req.get('user-agent') || '').slice(0, 160) })
  acc.lastLogin = Date.now()
  save()
  res.json({ token: t, account: { name: acc.name } })
})

app.get('/api/me', requireUser, (req, res) => res.json({ name: req.account.name }))

app.post('/api/logout', requireUser, (req, res) => {
  const h = hashToken(bearer(req))
  db().sessions = db().sessions.filter((s) => s.tokenHash !== h)
  save()
  res.json({ ok: true })
})

function lightItem(it, r) {
  const { episodes = [], video, subtitles, ...rest } = it
  const out = { ...rest, id: `${r.id}:${it.id}`, repoId: r.id, repoName: r.name }
  if (episodes.length) { out.seasons = new Set(episodes.map((e) => e.season)).size; out.episodeCount = episodes.length }
  else { out.video = video; if (subtitles?.length) out.subtitles = subtitles }
  return out
}

app.get('/api/catalog', requireUser, (_req, res) => {
  const repos = db().repos.filter((r) => r.enabled)
  res.json({ repos: repos.map((r) => ({ id: r.id, name: r.name })), items: repos.flatMap((r) => r.items.map((it) => lightItem(it, r))) })
})

app.get('/api/title/:repoId/:itemId', requireUser, (req, res) => {
  const r = db().repos.find((x) => x.id === req.params.repoId && x.enabled)
  const it = r?.items.find((x) => x.id === req.params.itemId)
  if (!it) return res.status(404).json({ error: 'Este título ya no está disponible.' })
  res.json({ ...lightItem(it, r), video: it.video, subtitles: it.subtitles || [], episodes: it.episodes || [] })
})

app.use('/api', (_req, res) => res.status(404).json({ error: 'No encontrado.' }))

// ---------- archivos de la web ----------
if (fs.existsSync(DIST)) {
  app.use(express.static(DIST))
  app.get(/.*/, (_req, res) => res.sendFile(path.join(DIST, 'index.html')))
}

app.listen(PORT, () => {
  console.log(`FrancoFlix escuchando en http://localhost:${PORT}`)
  console.log(`Panel de control: http://localhost:${PORT}/#/panel`)
})
