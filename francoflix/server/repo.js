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

// ---------- Listas M3U / M3U8 ----------
export const isM3U = (text) => /^\uFEFF?\s*#EXTM3U/i.test(text)

const EP_RE = [
  /^(.*?)[\s._\-:|]*\b[Ss](\d{1,2})[\s._-]*[Ee](\d{1,3})\b/, // Serie S01E02
  /^(.*?)[\s._\-:|]*\b(\d{1,2})x(\d{1,3})\b/, // Serie 1x02
  /^(.*?)[\s._\-:|]*\bT(\d{1,2})[\s._-]*E(\d{1,3})\b/i, // Serie T1 E2
]

// Convierte una lista M3U en el formato de FrancoFlix (películas sueltas y series agrupadas por episodios).
export function m3uToRepo(text, fallbackName = 'Lista M3U') {
  const lines = text.replace(/^\uFEFF/, '').split(/\r?\n/)
  let name = fallbackName
  let pending = null
  let group = ''
  const entries = []
  for (const raw of lines) {
    const line = raw.trim()
    if (!line) continue
    if (/^#PLAYLIST:/i.test(line)) { name = line.slice(10).trim() || name; continue }
    if (/^#EXTGRP:/i.test(line)) { group = line.slice(8).trim(); continue }
    if (/^#EXTINF:/i.test(line)) {
      const attrs = {}
      line.replace(/([\w-]+)="([^"]*)"/g, (_m, k, v) => { attrs[k.toLowerCase()] = v; return '' })
      const rest = line.slice(8).replace(/([\w-]+)="[^"]*"/g, '')
      const comma = rest.indexOf(',')
      const title = (comma >= 0 ? rest.slice(comma + 1) : '').trim() || attrs['tvg-name'] || ''
      pending = { title, logo: attrs['tvg-logo'] || '', group: attrs['group-title'] || group }
      continue
    }
    if (line.startsWith('#')) continue
    if (/^https?:\/\//i.test(line)) {
      const e = pending || { title: '', logo: '', group }
      if (!e.title) e.title = decodeURIComponent(line.split('?')[0].split('/').pop() || 'Video').replace(/\.[a-z0-9]{2,4}$/i, '')
      entries.push({ ...e, video: line })
    }
    pending = null
  }

  const items = []
  const series = new Map()
  for (const e of entries) {
    let m = null
    for (const re of EP_RE) { m = e.title.match(re); if (m && m[1].trim()) break; m = null }
    if (m) {
      const showName = m[1].replace(/[\s._\-:|]+$/, '').trim()
      const key = showName.toLowerCase()
      if (!series.has(key)) {
        const show = { title: showName, poster: e.logo, genres: e.group ? [e.group] : [], episodes: [] }
        series.set(key, show)
        items.push(show)
      }
      const show = series.get(key)
      if (!show.poster && e.logo) show.poster = e.logo
      const epTitle = e.title.slice(m.index + m[0].length).replace(/^[\s._\-:|]+/, '').trim()
      show.episodes.push({ season: Number(m[2]), episode: Number(m[3]), title: epTitle || `Episodio ${Number(m[3])}`, video: e.video })
    } else {
      const ym = e.title.match(/^(.*?)\s*[([](\d{4})[)\]]\s*$/)
      items.push({
        title: ym ? ym[1].trim() : e.title,
        year: ym ? Number(ym[2]) : undefined,
        poster: e.logo,
        genres: e.group ? [e.group] : [],
        video: e.video,
      })
    }
  }
  return { name, description: `Lista M3U (${entries.length} enlaces)`, items }
}

export function parseText(text, fallbackName) {
  text = text.replace(/^\uFEFF/, '')
  if (isM3U(text)) return { ...parseRepo(m3uToRepo(text, fallbackName)), format: 'm3u' }
  let json
  try { json = JSON.parse(text) } catch {
    throw new Error(/^\s*</.test(text)
      ? 'Esa URL devuelve una página web, no una lista. Usá el enlace directo al archivo .json o .m3u (en GitHub, el botón "Raw").'
      : 'El contenido no es un JSON válido ni una lista M3U (debe empezar con #EXTM3U).')
  }
  return { ...parseRepo(json), format: 'json' }
}

export async function fetchRepo(url) {
  if (!isUrl(url)) throw new Error('La URL debe empezar con http:// o https://')
  const ctrl = new AbortController()
  const t = setTimeout(() => ctrl.abort(), 15000)
  try {
    const r = await fetch(url, { signal: ctrl.signal, headers: { accept: 'application/json, audio/x-mpegurl, application/vnd.apple.mpegurl, text/plain, */*', 'user-agent': 'FrancoFlix/1.0' } })
    if (!r.ok) throw new Error(`No se pudo descargar: el servidor respondió ${r.status}${r.status === 404 ? ' (no existe el archivo en esa URL)' : ''}.`)
    const text = await r.text()
    if (text.length > 20_000_000) throw new Error('El archivo es demasiado grande (máx. 20 MB).')
    const fileName = decodeURIComponent(url.split('?')[0].split('/').pop() || '').replace(/\.[a-z0-9]{2,5}$/i, '')
    return parseText(text, fileName || 'Lista M3U')
  } catch (e) {
    if (e.name === 'AbortError') throw new Error('Se agotó el tiempo al descargar el repositorio.')
    if (e instanceof TypeError) throw new Error('No se pudo conectar con esa URL. Revisá que esté bien escrita y que el sitio esté en línea.')
    throw e
  } finally {
    clearTimeout(t)
  }
}
