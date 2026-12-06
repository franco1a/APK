// Formato de repositorio de FrancoFlix (propio). Ver docs/FORMATO-REPOSITORIO.md
const str = (v, max = 2000) => (typeof v === 'string' ? v.trim().slice(0, max) : '')
const isUrl = (v) => /^https?:\/\/\S+$/i.test(v)
const slug = (s) => s.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '')

function normEpisode(e, i) {
  const video = str(e?.video)
  if (!isUrl(video)) return null
  return {
    season: Number.isInteger(e.season) && e.season > 0 ? e.season : 1,
    episode: Number.isInteger(e.episode) && e.episode > 0 ? e.episode : i + 1,
    title: str(e.title, 200) || `Episodio ${i + 1}`,
    description: str(e.description),
    duration: str(e.duration, 40),
    video,
  }
}

function normItem(raw, idx, errors) {
  const title = str(raw?.title, 200)
  if (!title) { errors.push(`Título #${idx + 1}: falta "title".`); return null }
  const episodes = Array.isArray(raw.episodes) ? raw.episodes.map(normEpisode).filter(Boolean) : []
  const video = str(raw.video)
  if (!isUrl(video) && episodes.length === 0) {
    errors.push(`"${title}": necesita "video" (URL) o una lista "episodes".`)
    return null
  }
  const genres = Array.isArray(raw.genres) ? raw.genres.map((g) => str(g, 40)).filter(Boolean).slice(0, 8) : []
  const poster = str(raw.poster)
  const backdrop = str(raw.backdrop)
  return {
    id: slug(str(raw.id, 80) || title) || `t${idx}`,
    title,
    type: episodes.length ? 'series' : raw.type === 'series' ? 'series' : 'movie',
    year: Number.isInteger(raw.year) ? raw.year : null,
    age: str(raw.age, 10),
    duration: str(raw.duration, 40),
    description: str(raw.description),
    genres,
    poster: isUrl(poster) ? poster : '',
    backdrop: isUrl(backdrop) ? backdrop : '',
    trailer: isUrl(str(raw.trailer)) ? str(raw.trailer) : '',
    video: isUrl(video) ? video : '',
    episodes,
    featured: raw.featured === true,
  }
}

const CS_MSG = 'Esta URL es un repositorio de extensiones de CloudStream (archivos .cs3). FrancoFlix no ejecuta extensiones: usa su propio formato, un JSON con "name" y la lista "items" de títulos con el enlace a cada video. Mirá el ejemplo en repo-ejemplo.json.'

// Repositorio de extensiones de CloudStream (repo.json con "pluginLists" o lista de plugins .cs3).
export function isCloudStreamRepo(json) {
  if (!json || typeof json !== 'object') return false
  if (!Array.isArray(json) && (Array.isArray(json.pluginLists) || 'manifestVersion' in json)) return true
  return Array.isArray(json) && json.some((p) => p && typeof p.url === 'string' && /\.cs3(\?|$)/i.test(p.url))
}

export function parseRepo(json) {
  const errors = []
  if (isCloudStreamRepo(json)) throw new Error(CS_MSG)
  if (!json || typeof json !== 'object' || Array.isArray(json)) throw new Error('El repositorio debe ser un objeto JSON con "name" e "items".')
  const list = Array.isArray(json.items) ? json.items : Array.isArray(json.titles) ? json.titles : null
  if (!list) throw new Error('Falta la lista "items" con los títulos.')
  const seen = new Set()
  const items = []
  list.slice(0, 5000).forEach((raw, i) => {
    const it = normItem(raw, i, errors)
    if (!it) return
    while (seen.has(it.id)) it.id += '-2'
    seen.add(it.id)
    items.push(it)
  })
  return {
    name: str(json.name, 80) || 'Repositorio sin nombre',
    description: str(json.description, 300),
    items,
    errors: errors.slice(0, 50),
  }
}

export async function fetchRepo(url) {
  if (!isUrl(url)) throw new Error('La URL debe empezar con http:// o https://')
  const ctrl = new AbortController()
  const t = setTimeout(() => ctrl.abort(), 15000)
  try {
    const r = await fetch(url, { signal: ctrl.signal, headers: { accept: 'application/json' } })
    if (!r.ok) throw new Error(`No se pudo descargar: el servidor respondió ${r.status}${r.status === 404 ? ' (no existe el archivo en esa URL)' : ''}.`)
    const text = await r.text()
    if (text.length > 10_000_000) throw new Error('El archivo es demasiado grande (máx. 10 MB).')
    let json
    try { json = JSON.parse(text) } catch {
      throw new Error(/^\s*</.test(text) ? 'Esa URL devuelve una página web, no un archivo JSON. Usá el enlace directo al archivo .json (en GitHub, el botón "Raw").' : 'El archivo no es un JSON válido.')
    }
    return parseRepo(json)
  } catch (e) {
    if (e.name === 'AbortError') throw new Error('Se agotó el tiempo al descargar el repositorio.')
    if (e instanceof TypeError) throw new Error('No se pudo conectar con esa URL. Revisá que esté bien escrita y que el sitio esté en línea.')
    throw e
  } finally {
    clearTimeout(t)
  }
}
