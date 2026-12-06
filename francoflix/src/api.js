// Cliente de la API de FrancoFlix.
import { Capacitor } from '@capacitor/core'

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
  let res
  try {
    // PATCH y DELETE viajan como POST + X-FF-Method: algunos servidores y firewalls los bloquean.
    const tunneled = method !== 'GET' && method !== 'POST'
    res = await fetch(apiUrl(path), {
      method: tunneled ? 'POST' : method,
      headers: {
        ...(tunneled ? { 'X-FF-Method': method } : {}),
        ...(body || tunneled ? { 'Content-Type': 'application/json' } : {}),
        // Encabezado propio: algunos hostings borran "Authorization" antes de llegar a PHP.
        ...(token ? { 'X-FF-Token': token } : {}),
      },
      body: body ? JSON.stringify(body) : tunneled ? '{}' : undefined,
    })
  } catch {
    throw Object.assign(new Error('No se pudo conectar con el servidor.'), { status: 0 })
  }
  const data = await res.json().catch(() => ({}))
  if (!res.ok) throw Object.assign(new Error(data.error || `Error ${res.status}`), { status: res.status })
  return data
}

// Colores estables a partir del título, para pósters sin imagen.
export function colorsFor(text) {
  let h = 0
  for (const c of text) h = (h * 31 + c.charCodeAt(0)) >>> 0
  const a = h % 360
  return [`hsl(${a} 65% 32%)`, `hsl(${(a + 40) % 360} 70% 55%)`]
}
