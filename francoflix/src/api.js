// Cliente de la API de FrancoFlix.
import { Capacitor, CapacitorHttp } from '@capacitor/core'
import { followRedirects } from './redirect'

// Servidor de FrancoFlix para la app instalada (APK). Va incluido y oculto: el usuario no lo ve.
// Para cambiarlo, compilá con la variable VITE_FF_SERVER (ver README).
export const APP_SERVER = (import.meta.env.VITE_FF_SERVER || 'http://francotv.lat/francoflix').replace(/\/+$/, '')

// Si el servidor redirige (por ejemplo http → https o a www.), la app recuerda la dirección final.
const RESOLVED_KEY = 'ff-server-resolved'
const resolved = () => {
  const v = localStorage.getItem(RESOLVED_KEY)
  return v && v.startsWith('http') ? v : ''
}

// Panel de control: se puede elegir a qué servidor conectarse (se recuerda en este dispositivo).
const PANEL_KEY = 'ff-panel-server'
const inPanel = () => location.hash.startsWith('#/panel')
const here = () => location.origin + location.pathname.replace(/\/[^/]*$/, '')
export const getPanelServer = () => localStorage.getItem(PANEL_KEY) || ''
export const defaultPanelServer = () => (Capacitor.isNativePlatform() ? resolved() || APP_SERVER : here())
/** Limpia lo que escribe el usuario: agrega http://, saca "/", "#/panel", "/api/..." o "/index.html" del final. */
export function normalizeServer(input) {
  let u = String(input || '').trim()
  if (!u) return ''
  if (!/^https?:\/\//i.test(u)) u = 'http://' + u
  u = u.replace(/#.*$/, '').replace(/\?.*$/, '').replace(/\/(api(\/index\.php)?|index\.html?|panel)\/?$/i, '').replace(/\/+$/, '')
  return u
}
export function setPanelServer(u) {
  const v = normalizeServer(u)
  if (!v || (!Capacitor.isNativePlatform() && v === here())) localStorage.removeItem(PANEL_KEY)
  else localStorage.setItem(PANEL_KEY, v)
}

// En la web (abierta desde el mismo dominio) se usa ese mismo sitio; en el APK, el servidor incluido.
export const getServer = () => {
  if (inPanel() && getPanelServer()) return getPanelServer()
  return Capacitor.isNativePlatform() ? resolved() || APP_SERVER : ''
}

// Las rutas se piden como "api/index.php?r=/ruta": funciona igual con el servidor Node y con la versión PHP
// (Apache, Nginx, aaPanel, cPanel), incluso dentro de una subcarpeta y sin reglas de reescritura.
function apiUrl(path) {
  const server = getServer()
  const r = encodeURIComponent(path.replace(/^\/api/, ''))
  return (server ? server + '/' : '') + 'api/index.php?r=' + r
}

export async function api(path, { token, method = 'GET', body } = {}) {
  // PATCH y DELETE viajan como POST + X-FF-Method: algunos servidores y firewalls los bloquean.
  const tunneled = method !== 'GET' && method !== 'POST'
  const url = apiUrl(path)
  const headers = {
    ...(tunneled ? { 'X-FF-Method': method } : {}),
    ...(body || tunneled ? { 'Content-Type': 'application/json' } : {}),
    // Encabezado propio: algunos hostings borran "Authorization" antes de llegar a PHP.
    ...(token ? { 'X-FF-Token': token } : {}),
  }
  const sendMethod = tunneled ? 'POST' : method
  const payload = body || (tunneled ? {} : undefined)
  const where = getServer() || location.origin + location.pathname.replace(/\/[^/]*$/, '')

  let status, data
  let useFetch = !Capacitor.isNativePlatform()
  if (!useFetch) {
    // En el APK la conexión la hace Android (sin bloqueos CORS). Las redirecciones se siguen a mano.
    const nativeCall = async (startUrl) => {
      const { response, base } = await followRedirects(
        (u) => CapacitorHttp.request({ url: u, method: sendMethod, headers, data: payload, connectTimeout: 15000, readTimeout: 30000, disableRedirects: true }),
        startUrl,
      )
      if (base) localStorage.setItem(RESOLVED_KEY, base)
      return response
    }
    try {
      let r
      try {
        r = await nativeCall(url)
      } catch (e) {
        // Si la dirección recordada dejó de andar, se vuelve a probar con la original.
        if (resolved() && !/not implemented|unimplemented/i.test(e?.message || '')) {
          localStorage.removeItem(RESOLVED_KEY)
          r = await nativeCall(apiUrl(path))
        } else throw e
      }
      status = r.status
      data = typeof r.data === 'string' ? safeJson(r.data) : r.data
    } catch (e) {
      if (/not implemented|unimplemented/i.test(e?.message || '')) useFetch = true // equipo sin el plugin: se usa fetch
      else throw Object.assign(new Error(`No se pudo conectar con el servidor (${getServer() || where}). ${netReason(e?.message)}`), { status: 0 })
    }
  }
  if (useFetch) {
    let res
    try {
      res = await fetch(url, { method: sendMethod, headers, body: payload ? JSON.stringify(payload) : undefined })
    } catch {
      const mixed = location.protocol === 'https:' && /^http:/i.test(where)
      throw Object.assign(new Error(mixed
        ? `Esta página está en https y el servidor (${where}) en http: el navegador bloquea esa conexión. Abrí el panel con http:// o usá https:// en la dirección.`
        : `No se pudo conectar con el servidor (${where}). Revisá la dirección y que la carpeta esté subida.`), { status: 0 })
    }
    status = res.status
    data = safeJson(await res.text())
  }
  if (data === null) {
    const hint = status >= 300 && status < 400
      ? 'El servidor redirige a otra dirección que no es FrancoFlix.'
      : status === 404 ? 'No se encontró la API: revisá que la carpeta francoflix esté subida en ese lugar.' : 'Revisá la prueba de conexión (api/index.php?r=/ping).'
    throw Object.assign(new Error(`El servidor respondió algo inesperado (código ${status}) en ${getServer() || where}. ${hint}`), { status })
  }
  if (status < 200 || status >= 300) throw Object.assign(new Error(data.error || `Error ${status}`), { status })
  return data
}

function safeJson(text) {
  try { return JSON.parse(text) } catch { return null }
}

function netReason(msg = '') {
  if (/resolve host|UnknownHost|ENOTFOUND/i.test(msg)) return 'No se encontró el dominio: revisá el DNS.'
  if (/CLEARTEXT/i.test(msg)) return 'Android bloqueó la conexión sin https.'
  if (/timeout|timed out/i.test(msg)) return 'El servidor tardó demasiado en responder.'
  if (/refused|ECONNREFUSED/i.test(msg)) return 'El servidor rechazó la conexión (¿puerto 80 cerrado?).'
  if (/SSL|certificate|handshake/i.test(msg)) return 'Problema con el certificado SSL.'
  return msg ? `(${msg.slice(0, 120)})` : ''
}

// Colores estables a partir del título, para pósters sin imagen.
export function colorsFor(text) {
  let h = 0
  for (const c of text) h = (h * 31 + c.charCodeAt(0)) >>> 0
  const a = h % 360
  return [`hsl(${a} 65% 32%)`, `hsl(${(a + 40) % 360} 70% 55%)`]
}
