// Reproductor nativo de Android (ExoPlayer): reproduce MKV, MP4, HLS, etc. con controles propios.
import { registerPlugin } from '@capacitor/core'
import { isNative } from '../tv'

const FFPlayer = registerPlugin('FFPlayer')
let available = isNative

export const hasNativePlayer = () => available

const epLabel = (e) => `T${e.season}:E${e.episode}`

/**
 * Abre el reproductor nativo. Devuelve { index, positionMs, durationMs, ended }
 * o null si el dispositivo no lo tiene (entonces se usa el reproductor web).
 */
export async function playNative(item, episodes, index, startSec) {
  if (!available) return null
  const isSeries = episodes.length > 0
  const list = isSeries
    ? episodes.map((e) => ({ url: e.video, title: e.title, episodeLabel: epLabel(e), season: e.season, episode: e.episode, subtitles: e.subtitles || [] }))
    : [{ url: item.video, title: item.title, subtitle: [item.year, item.duration].filter(Boolean).join(' · '), subtitles: item.subtitles || [] }]
  try {
    return await FFPlayer.play({ items: list, index, startMs: Math.max(0, Math.floor((startSec || 0) * 1000)), show: isSeries ? item.title : '' })
  } catch (e) {
    if (/not implemented|UNIMPLEMENTED/i.test(String(e?.code || e?.message || e))) { available = false; return null }
    throw e
  }
}
