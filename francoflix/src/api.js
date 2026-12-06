// Cliente de la API de FrancoFlix.
import { Capacitor, CapacitorHttp } from '@capacitor/core'

// Servidor de FrancoFlix para la app instalada (APK). Va incluido y oculto: el usuario no lo ve.
// Para cambiarlo, compilá con la variable VITE_FF_SERVER (ver README).
export const APP_SERVER = (import.meta.env.VITE_FF_SERVER || 'http://francotv.lat/francoflix').replace(/\/+$/, '')

// En la web (abierta desde el mismo dominio) se usa ese mismo sitio; en el APK, el servidor incluido.
export const getServer = () => (Capacitor.isNativePlatform() ? APP_SERVER : '')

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
    // En el APK la conexión la hace Android (sin bloqueos CORS y siguiendo redirecciones http→https).
    try {
      const r = await CapacitorHttp.request({ url, method: sendMethod, headers, data: payload, connectTimeout: 15000, readTimeout: 30000 })
      status = r.status
      data = typeof r.data === 'string' ? safeJson(r.data) : r.data
    } catch (e) {
      if (/not implemented|unimplemented/i.test(e?.message || '')) useFetch = true // equipo sin el plugin: se usa fetch
      else throw Object.assign(new Error(`No se pudo conectar con el servidor (${where}). ${netReason(e?.message)}`), { status: 0 })
    }
  }
  if (useFetch) {
    let res
    try {
      res = await fetch(url, { method: sendMethod, headers, body: payload ? JSON.stringify(payload) : undefined })
    } catch {
      throw Object.assign(new Error(`No se pudo conectar con el servidor (${where}).`), { status: 0 })
    }
    status = res.status
    data = safeJson(await res.text())
  }
  if (data === null) {
    throw Object.assign(new Error(`El servidor respondió algo inesperado (código ${status}). Revisá que la carpeta francoflix esté subida en ${where}.`), { status })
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
