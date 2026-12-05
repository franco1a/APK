import { useEffect, useRef, useState } from 'react'
import Hls from 'hls.js'

// Reproduce MP4/WebM directamente y listas HLS (.m3u8) con hls.js.
export default function Player({ item, episode, onClose, onEpisode }) {
  const ref = useRef(null)
  const [error, setError] = useState('')
  const src = episode ? episode.video : item.video
  const key = 'ff-progress-' + item.id + (episode ? `-${episode.season}-${episode.episode}` : '')

  const ordered = [...(item.episodes || [])].sort((a, b) => a.season - b.season || a.episode - b.episode)
  const next = episode && ordered[ordered.findIndex((e) => e === episode) + 1]

  useEffect(() => {
    const v = ref.current
    setError('')
    let hls
    if (/\.m3u8(\?|$)/i.test(src) && Hls.isSupported()) {
      hls = new Hls()
      hls.loadSource(src)
      hls.attachMedia(v)
      hls.on(Hls.Events.ERROR, (_e, d) => d.fatal && setError('No se pudo reproducir este video.'))
    } else {
      v.src = src
    }
    v.play().catch(() => {})
    const saved = Number(localStorage.getItem(key) || 0)
    const onMeta = () => { if (saved && saved < v.duration - 10) v.currentTime = saved }
    const onTime = () => localStorage.setItem(key, String(Math.floor(v.currentTime)))
    const onErr = () => setError('No se pudo reproducir este video.')
    const onKey = (e) => e.key === 'Escape' && onClose()
    v.addEventListener('loadedmetadata', onMeta)
    v.addEventListener('timeupdate', onTime)
    v.addEventListener('error', onErr)
    window.addEventListener('keydown', onKey)
    return () => {
      hls?.destroy()
      v.removeEventListener('loadedmetadata', onMeta)
      v.removeEventListener('timeupdate', onTime)
      v.removeEventListener('error', onErr)
      window.removeEventListener('keydown', onKey)
    }
  }, [src, key, onClose])

  return (
    <div className="player">
      <button className="player__back" onClick={onClose}>← Volver</button>
      <p className="player__title">
        {item.title}
        {episode && ` · T${episode.season}:E${episode.episode} ${episode.title}`}
      </p>
      {next && <button className="player__next" onClick={() => onEpisode(next)}>Siguiente episodio ›</button>}
      {error && <p className="player__error">{error}</p>}
      <video ref={ref} controls autoPlay playsInline onEnded={() => next && onEpisode(next)} />
    </div>
  )
}
