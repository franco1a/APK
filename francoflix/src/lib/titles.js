// Ficha completa de un título (con episodios), pedida al servidor solo cuando hace falta.
import { api } from '../api'

const cache = new Map()

export const sortEpisodes = (eps = []) => [...eps].sort((a, b) => a.season - b.season || a.episode - b.episode)

export async function loadTitle(item, token) {
  if (item.episodes || item.type !== 'series') return item
  if (cache.has(item.id)) return cache.get(item.id)
  const [repoId, ...rest] = item.id.split(':')
  const itemId = rest.join(':')
  const full = await api(`/api/title/${encodeURIComponent(repoId)}/${encodeURIComponent(itemId)}`, { token })
  const merged = { ...item, ...full, id: item.id, episodes: sortEpisodes(full.episodes) }
  cache.set(item.id, merged)
  return merged
}
