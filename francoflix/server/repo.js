// Formato de repositorio de FrancoFlix (propio). Ver docs/FORMATO-REPOSITORIO.md
const str = (v, max = 2000) => (typeof v === 'string' ? v.trim().slice(0, max) : '')
const isUrl = (v) => /^https?:\/\/\S+$/i.test(v)
const slug = (s) => s.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '')

const subs = (v) => (Array.isArray(v) ? v : []).slice(0, 12).map((x, i) => {
  const o = typeof x === 'string' ? { url: x } : x || {}
  const url = str(o.url || o.src)
  return isUrl(url) ? { url, label: str(o.label, 40) || `Subtítulos ${i + 1}`, lang: str(o.lang, 10) } : null
}).filter(Boolean)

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
    subtitles: subs(e.subtitles),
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
    subtitles: subs(raw.subtitles),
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
  list.slice(0, 60000).forEach((raw, i) => {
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

// FrancoFlix es solo para películas y series: los canales en vivo de una lista M3U se descartan.
const EP_RE = [
  /^(.*?)[\s._\-:|]*\b[Ss](\d{1,2})[\s._-]*[Ee](\d{1,3})\b/, // Serie S01E02
  /^(.*?)[\s._\-:|]*\b(\d{1,2})x(\d{1,3})\b/, // Serie 1x02
  /^(.*?)[\s._\-:|]*\bT(\d{1,2})[\s._-]*E(\d{1,3})\b/i, // Serie T1 E2
  /^(.*?)[\s._\-:|]*\bTemporada\s*(\d{1,2})[\s._\-:|]*(?:Episodio|Cap[ií]tulo|Cap\.?)\s*(\d{1,3})\b/i,
]
const VOD_EXT = /^(mp4|mkv|avi|mov|webm|m4v|wmv|flv|mpg|mpeg|3gp|divx|xvid)$/

const cleanTitle = (t) => t
  .replace(/^\s*(?:\|[^|]{1,8}\|\s*|\[[^\]]{1,8}\]\s*|[A-Z]{2,3}\s*[:|]\s+|[A-Z]{2,3}\s+-\s+)/, '')
  .replace(/\s*\b(?:4K|UHD|FHD|HD|SD|1080p|720p|2160p|HEVC|H\.?265|x265|x264|MULTI|LAT|LATINO|CAST|SUB|VOSE|DUAL)\b\s*$/i, '')
  .replace(/\s{2,}/g, ' ').trim()
const cleanGroup = (g) => {
  const c = g.replace(/^\s*(?:vod|pel[ií]culas?|movies?|films?|series?|tv\s*shows?|cine)\s*[|:\-–]+\s*/i, '')
    .replace(/\s*[|:\-–]+\s*(?:vod|pel[ií]culas?|movies?|series?)\s*$/i, '').trim()
  return c || g
}
function kindOf(e, episode, hasYear) {
  let path = ''
  try { path = decodeURIComponent(new URL(e.video).pathname).toLowerCase() } catch { path = '' }
  if (/\/(movie|movies|vod|pelicula|peliculas|film|films)\//.test(path)) return 'movie'
  if (/\/(series|serie|tvshows?)\//.test(path)) return 'series'
  if (/\/(live|channel|channels|canal|canales|tv)\//.test(path)) return 'live'
  const ext = (path.match(/\.([a-z0-9]{2,5})$/) || [])[1] || ''
  if (ext && VOD_EXT.test(ext)) return episode ? 'series' : 'movie'
  if (ext === 'ts' || e.live) return 'live'
  if (/\b(canal|canales|channels?|live|en vivo|24\/7|tv en vivo|deportes|sports|noticias|news|radio)\b/i.test(e.group)) return 'live'
  if (episode) return 'series'
  if (hasYear || /pel[ií]cul|movie|film|vod|cine|estreno/i.test(e.group)) return 'movie'
  return 'live'
}

// Convierte una lista M3U en el formato de FrancoFlix (películas sueltas y series agrupadas por episodios).
export function m3uToRepo(text, fallbackName = 'Lista M3U') {
  const lines = text.replace(/^﻿/, '').split(/\r?\n/)
  let name = fallbackName
  let pending = null
  let group = ''
  let skipped = 0
  const items = []
  const series = new Map()
  const seen = new Set()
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
      const live = !!(attrs['tvg-chno'] || attrs.catchup || attrs['catchup-source'] || attrs.timeshift || (parseInt(rest, 10) === -1 && attrs['tvg-id']))
      pending = { title, logo: attrs['tvg-logo'] || '', group: attrs['group-title'] || group, live }
      continue
    }
    if (line.startsWith('#')) continue
    if (!/^https?:\/\//i.test(line)) { pending = null; continue }
    const e = { ...(pending || { title: '', logo: '', group, live: false }), video: line }
    pending = null
    if (!e.title) e.title = decodeURIComponent(line.split('?')[0].split('/').pop() || 'Video').replace(/\.[a-z0-9]{2,4}$/i, '')
    const title = cleanTitle(e.title) || e.title
    let m = null
    for (const re of EP_RE) { m = title.match(re); if (m && m[1].trim()) break; m = null }
    let year = null
    let clean = title
    if (!m) {
      const ym = title.match(/^(.*?)\s*(?:[([](\d{4})[)\]]|[-–]\s*(\d{4}))\s*$/)
      const y = ym ? Number(ym[2] || ym[3]) : 0
      if (ym && y >= 1900 && y <= 2100 && ym[1].trim()) { clean = ym[1].trim(); year = y }
    }
    const kind = kindOf(e, !!m, year !== null)
    if (kind === 'live') { skipped++; continue }
    if (seen.has(line)) continue
    seen.add(line)
    const genres = e.group ? [cleanGroup(e.group)] : []
    if (m) {
      let showName = m[1].replace(/[\s._\-:|]+$/, '').trim()
      let syear = null
      const sy = showName.match(/^(.*?)\s*[([](\d{4})[)\]]\s*$/)
      if (sy) { showName = sy[1].trim(); syear = Number(sy[2]) }
      const key = showName.toLowerCase()
      if (!series.has(key)) {
        const show = { title: showName, type: 'series', year: syear, poster: e.logo, genres, episodes: [] }
        series.set(key, show)
        items.push(show)
      }
      const show = series.get(key)
      if (!show.poster && e.logo) show.poster = e.logo
      const epTitle = title.slice(m.index + m[0].length).replace(/^[\s._\-:|]+/, '').trim()
      const ep = Math.max(1, Number(m[3]))
      show.episodes.push({ season: Math.max(1, Number(m[2])), episode: ep, title: epTitle || `Episodio ${ep}`, video: line })
    } else if (kind === 'series') {
      items.push({ title: clean, type: 'series', year, poster: e.logo, genres, episodes: [{ season: 1, episode: 1, title: 'Episodio 1', video: line }] })
    } else {
      items.push({ title: clean, type: 'movie', year, poster: e.logo, genres, video: line })
    }
  }
  for (const it of items) if (it.episodes) it.episodes.sort((a, b) => a.season - b.season || a.episode - b.episode)
  return { name, description: `Lista M3U: ${items.length} títulos${skipped ? ` (${skipped} canales en vivo descartados)` : ''}`, items, skippedLive: skipped }
}

export function parseText(text, fallbackName) {
  text = text.replace(/^\uFEFF/, '')
  if (isM3U(text)) {
    const m3u = m3uToRepo(text, fallbackName)
    if (!m3u.items.length) {
      throw new Error(m3u.skippedLive
        ? `La lista solo tiene canales en vivo (${m3u.skippedLive}). FrancoFlix muestra únicamente películas y series, así que no se agregó nada.`
        : 'La lista M3U no tiene enlaces a películas o series.')
    }
    return { ...parseRepo(m3u), format: 'm3u', skippedLive: m3u.skippedLive }
  }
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
  const t = setTimeout(() => ctrl.abort(), 240000)
  try {
    const r = await fetch(url, { signal: ctrl.signal, headers: { accept: 'application/json, audio/x-mpegurl, application/vnd.apple.mpegurl, text/plain, */*', 'user-agent': 'FrancoFlix/1.0' } })
    if (!r.ok) throw new Error(`No se pudo descargar: el servidor respondió ${r.status}${r.status === 404 ? ' (no existe el archivo en esa URL)' : ''}.`)
    const text = await r.text()
    if (text.length > 150_000_000) throw new Error('El archivo es demasiado grande (máx. 150 MB).')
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
