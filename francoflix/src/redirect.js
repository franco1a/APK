// Seguir redirecciones del servidor a mano (la conexión nativa de Android no sigue http → https).
export const REDIRECT_CODES = [301, 302, 303, 307, 308]

export function headerValue(headers, name) {
  if (!headers) return ''
  const key = Object.keys(headers).find((k) => k.toLowerCase() === name.toLowerCase())
  const v = key ? headers[key] : ''
  return Array.isArray(v) ? v[0] : v || ''
}

// A dónde hay que volver a pedir, a partir de la respuesta de redirección.
// Si el servidor manda a la portada del dominio (pierde la ruta de la API), se conserva la ruta original.
export function nextUrlFor(currentUrl, location) {
  let next
  if (location) {
    try { next = new URL(location, currentUrl) } catch { next = null }
  }
  if (!next) {
    if (!currentUrl.startsWith('http://')) return null
    next = new URL(currentUrl.replace(/^http:/, 'https:'))
  }
  if (!/\/api\/index\.php$/.test(next.pathname)) {
    const orig = new URL(currentUrl)
    next = new URL(next.origin + orig.pathname + orig.search)
  }
  if (!next.search) next.search = new URL(currentUrl).search
  return next.href
}

export const baseOf = (url) => url.split('/api/index.php')[0]

// doRequest(url) -> { status, headers, data }. Devuelve la respuesta final y la base nueva (si cambió).
export async function followRedirects(doRequest, url, maxHops = 5) {
  let current = url
  for (let hop = 0; hop <= maxHops; hop++) {
    const r = await doRequest(current)
    if (!REDIRECT_CODES.includes(r.status)) return { response: r, base: current !== url ? baseOf(current) : null }
    const next = nextUrlFor(current, headerValue(r.headers, 'location'))
    if (!next || next === current) return { response: r, base: null }
    current = next
  }
  throw new Error('El servidor redirige demasiadas veces.')
}
