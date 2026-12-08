// Progreso de reproducción ("Seguir viendo") guardado en el dispositivo.
const KEY = 'ff-progress'

export function readProgress() {
  try { return JSON.parse(localStorage.getItem(KEY)) || {} } catch { return {} }
}

/** Guarda la posición (en segundos). Si terminó, lo saca de "Seguir viendo". */
export function saveProgress(itemId, { pos, dur, season, episode, ended, isLast }) {
  const all = readProgress()
  const nearEnd = dur > 0 && pos > dur - Math.min(60, dur * 0.05)
  if ((ended || nearEnd) && isLast !== false) delete all[itemId]
  else if (pos > 5 || season) all[itemId] = { pos: nearEnd ? 0 : Math.floor(pos), dur: Math.floor(dur || 0), season, episode, at: Date.now() }
  const keys = Object.keys(all).sort((a, b) => all[b].at - all[a].at)
  for (const k of keys.slice(60)) delete all[k]
  localStorage.setItem(KEY, JSON.stringify(all))
  window.dispatchEvent(new Event('ff-progress'))
}

export function removeProgress(itemId) {
  const all = readProgress()
  delete all[itemId]
  localStorage.setItem(KEY, JSON.stringify(all))
  window.dispatchEvent(new Event('ff-progress'))
}
