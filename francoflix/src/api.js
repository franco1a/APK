// Cliente de la API de FrancoFlix.
// En la web se usa el mismo servidor; en la app instalada se puede configurar la dirección.
export const getServer = () => localStorage.getItem('ff-server') || ''
export const setServer = (url) => {
  const clean = url.trim().replace(/\/+$/, '')
  if (clean) localStorage.setItem('ff-server', clean)
  else localStorage.removeItem('ff-server')
}

// Las rutas se piden como "api/?r=/ruta": funciona igual con el servidor Node y con la versión PHP
// (hosting común), incluso dentro de una subcarpeta y sin reglas de reescritura.
function apiUrl(path) {
  const server = getServer()
  const r = encodeURIComponent(path.replace(/^\/api/, ''))
  return (server ? server + '/' : '') + 'api/?r=' + r
}

export async function api(path, { token, method = 'GET', body } = {}) {
  let res
  try {
    res = await fetch(apiUrl(path), {
      method,
      headers: {
        ...(body ? { 'Content-Type': 'application/json' } : {}),
        // Encabezado propio: algunos hostings borran "Authorization" antes de llegar a PHP.
        ...(token ? { 'X-FF-Token': token } : {}),
      },
      body: body ? JSON.stringify(body) : undefined,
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
