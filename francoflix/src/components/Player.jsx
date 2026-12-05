import { useCallback, useEffect, useRef, useState } from 'react'
import Hls from 'hls.js'
import { KeepAwake } from '@capacitor-community/keep-awake'
import { ScreenOrientation } from '@capacitor/screen-orientation'
import { useBack, isNative, isTV, focusEl } from '../tv'

const fmt = (s) => {
  if (!Number.isFinite(s)) return '0:00'
  s = Math.floor(s)
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = String(s % 60).padStart(2, '0')
  return h ? `${h}:${String(m).padStart(2, '0')}:${sec}` : `${m}:${sec}`
}

// Reproductor a pantalla completa con controles propios:
// funciona con control remoto (flechas, OK, Atrás, botones multimedia), teclado y pantalla táctil.
export default function Player({ item, episode, onClose, onEpisode }) {
  const videoRef = useRef(null)
  const rootRef = useRef(null)
  const hideTimer = useRef(null)
  const [error, setError] = useState('')
  const [paused, setPaused] = useState(false)
  const [time, setTime] = useState(0)
  const [duration, setDuration] = useState(0)
  const [buffering, setBuffering] = useState(true)
  const [controls, setControls] = useState(true)

  const src = episode ? episode.video : item.video
  const key = 'ff-progress-' + item.id + (episode ? `-${episode.season}-${episode.episode}` : '')
  const ordered = [...(item.episodes || [])].sort((a, b) => a.season - b.season || a.episode - b.episode)
  const next = episode && ordered[ordered.findIndex((e) => e === episode) + 1]

  useBack(onClose)

  const show = useCallback(() => {
    setControls(true)
    clearTimeout(hideTimer.current)
    hideTimer.current = setTimeout(() => {
      if (!videoRef.current?.paused) setControls(false)
    }, 4000)
  }, [])

  const toggle = useCallback(() => {
    const v = videoRef.current
    if (v.paused) v.play().catch(() => {})
    else v.pause()
    show()
  }, [show])

  const seek = useCallback((delta) => {
    const v = videoRef.current
    if (!Number.isFinite(v.duration)) return
    v.currentTime = Math.min(Math.max(v.currentTime + delta, 0), v.duration - 1)
    show()
  }, [show])

  // Fuente de video (MP4/WebM directo o HLS con hls.js) y progreso guardado.
  useEffect(() => {
    const v = videoRef.current
    setError('')
    setBuffering(true)
    let hls
    if (/\.m3u8(\?|$)/i.test(src) && Hls.isSupported() && !v.canPlayType('application/vnd.apple.mpegurl')) {
      hls = new Hls()
      hls.loadSource(src)
      hls.attachMedia(v)
      hls.on(Hls.Events.ERROR, (_e, d) => d.fatal && setError('No se pudo reproducir este video.'))
    } else {
      v.src = src
    }
    v.play().catch(() => setPaused(true))
    const saved = Number(localStorage.getItem(key) || 0)
    const onMeta = () => { setDuration(v.duration); if (saved && saved < v.duration - 10) v.currentTime = saved }
    let last = 0
    const onTime = () => {
      setTime(v.currentTime)
      if (Math.abs(v.currentTime - last) > 3) { last = v.currentTime; localStorage.setItem(key, String(Math.floor(v.currentTime))) }
    }
    const onErr = () => setError('No se pudo reproducir este video.')
    const onPlay = () => setPaused(false)
    const onPause = () => { setPaused(true); setControls(true) }
    const onWait = () => setBuffering(true)
    const onPlaying = () => setBuffering(false)
    const map = { loadedmetadata: onMeta, timeupdate: onTime, error: onErr, play: onPlay, pause: onPause, waiting: onWait, playing: onPlaying, canplay: onPlaying }
    Object.entries(map).forEach(([ev, fn]) => v.addEventListener(ev, fn))
    return () => {
      hls?.destroy()
      Object.entries(map).forEach(([ev, fn]) => v.removeEventListener(ev, fn))
    }
  }, [src, key])

  // Pantalla siempre encendida, horizontal en celulares y pantalla completa.
  useEffect(() => {
    const root = rootRef.current
    if (isNative) {
      KeepAwake.keepAwake().catch(() => {})
      if (!isTV) ScreenOrientation.lock({ orientation: 'landscape' }).catch(() => {})
    } else if (matchMedia('(pointer: coarse)').matches) {
      root.requestFullscreen?.().catch(() => {})
    }
    focusEl(root.querySelector('[data-autofocus]'))
    show()
    return () => {
      clearTimeout(hideTimer.current)
      if (isNative) {
        KeepAwake.allowSleep().catch(() => {})
        if (!isTV) ScreenOrientation.unlock().catch(() => {})
      } else if (document.fullscreenElement) document.exitFullscreen().catch(() => {})
    }
  }, [show])

  // Teclas del control remoto.
  useEffect(() => {
    const onKey = (e) => {
      const onBar = document.activeElement?.classList.contains('pl-bar')
      if (!controls && ['ArrowUp', 'ArrowDown', 'Enter', ' '].includes(e.key)) {
        e.preventDefault(); e.stopPropagation(); show(); return
      }
      switch (e.key) {
        case 'MediaPlayPause': case 'MediaPlay': case 'MediaPause': case ' ': case 'k':
          e.preventDefault(); toggle(); break
        case 'MediaFastForward': e.preventDefault(); seek(30); break
        case 'MediaRewind': e.preventDefault(); seek(-30); break
        case 'MediaTrackNext': if (next) onEpisode(next); break
        case 'ArrowLeft': case 'ArrowRight':
          // Sin controles a la vista, o con foco en la barra: adelantar/retroceder.
          if (!controls || onBar) { e.preventDefault(); e.stopPropagation(); seek(e.key === 'ArrowRight' ? 10 : -10) }
          else show()
          break
        default: show()
      }
    }
    window.addEventListener('keydown', onKey, true)
    return () => window.removeEventListener('keydown', onKey, true)
  }, [controls, show, toggle, seek, next, onEpisode])

  const pct = duration ? (time / duration) * 100 : 0
  const onBarClick = (e) => {
    const r = e.currentTarget.getBoundingClientRect()
    const v = videoRef.current
    if (Number.isFinite(v.duration)) v.currentTime = ((e.clientX - r.left) / r.width) * v.duration
    show()
  }

  return (
    <div
      ref={rootRef}
      className={`player ${controls ? '' : 'player--idle'}`}
      data-focus-layer
      onPointerMove={show}
      onClick={(e) => { if (e.target === e.currentTarget || e.target.tagName === 'VIDEO') controls ? toggle() : show() }}
    >
      <video ref={videoRef} playsInline onEnded={() => next && onEpisode(next)} />
      {buffering && !error && <div className="spinner pl-spinner" />}
      {error && <p className="player__error">{error}</p>}

      <div className="pl-top">
        <button className="pl-btn pl-back" onClick={onClose} aria-label="Volver">←</button>
        <p className="pl-title">
          <b>{item.title}</b>
          {episode && <span>T{episode.season}:E{episode.episode} · {episode.title}</span>}
        </p>
      </div>

      <div className="pl-bottom">
        <button className="pl-bar" onClick={onBarClick} aria-label={`Posición ${fmt(time)} de ${fmt(duration)}`}>
          <span className="pl-bar__fill" style={{ width: pct + '%' }} />
          <span className="pl-bar__knob" style={{ left: pct + '%' }} />
        </button>
        <div className="pl-row">
          <button className="pl-btn" onClick={() => seek(-10)} aria-label="Retroceder 10 segundos">↺10</button>
          <button className="pl-btn pl-btn--main" data-autofocus onClick={toggle} aria-label={paused ? 'Reproducir' : 'Pausa'}>
            {paused ? '▶' : '❚❚'}
          </button>
          <button className="pl-btn" onClick={() => seek(10)} aria-label="Adelantar 10 segundos">10↻</button>
          <span className="pl-time">{fmt(time)} / {fmt(duration)}</span>
          {next && <button className="pl-btn pl-next" onClick={() => onEpisode(next)}>Siguiente episodio ›</button>}
        </div>
      </div>
    </div>
  )
}
