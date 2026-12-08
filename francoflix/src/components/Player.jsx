import { useCallback, useEffect, useRef, useState } from 'react'
import Hls from 'hls.js'
import { KeepAwake } from '@capacitor-community/keep-awake'
import { ScreenOrientation } from '@capacitor/screen-orientation'
import Icon, { SkipIcon } from './Icons'
import { useBack, isNative, isTV, focusEl } from '../tv'

const fmt = (s) => {
  if (!Number.isFinite(s) || s < 0) s = 0
  s = Math.floor(s)
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = String(s % 60).padStart(2, '0')
  return h ? `${h}:${String(m).padStart(2, '0')}:${sec}` : `${m}:${sec}`
}
const SPEEDS = [[0.5, '0.5x'], [0.75, '0.75x'], [1, '1x (normal)'], [1.25, '1.25x'], [1.5, '1.5x']]
const touch = typeof matchMedia !== 'undefined' && matchMedia('(pointer: coarse)').matches
const langName = (code) => {
  try { const n = new Intl.DisplayNames(['es'], { type: 'language' }).of(code); return n ? n[0].toUpperCase() + n.slice(1) : code } catch { return code }
}

/**
 * Reproductor web (navegador). En la app de Android se usa el reproductor nativo, con los mismos controles:
 * volver y título; -10 s, reproducir/pausa, +10 s; barra roja con el tiempo restante;
 * Velocidad, Bloquear, Episodios, Audio y subtítulos y Siguiente episodio.
 */
export default function Player({ item, episodes = [], startIndex = 0, startSec = 0, onClose, onProgress }) {
  const videoRef = useRef(null)
  const rootRef = useRef(null)
  const hlsRef = useRef(null)
  const hideTimer = useRef(null)
  const [index, setIndex] = useState(startIndex)
  const [error, setError] = useState('')
  const [paused, setPaused] = useState(false)
  const [time, setTime] = useState(0)
  const [duration, setDuration] = useState(0)
  const [buffered, setBuffered] = useState(0)
  const [buffering, setBuffering] = useState(true)
  const [controls, setControls] = useState(true)
  const [panel, setPanel] = useState(null) // 'speed' | 'tracks' | 'episodes'
  const [speed, setSpeed] = useState(1)
  const [locked, setLocked] = useState(false)
  const [hint, setHint] = useState('')
  const [tracks, setTracks] = useState({ audio: [], text: [], audioSel: -1, textSel: -1 })
  const [nextIn, setNextIn] = useState(null)
  const [nextDismissed, setNextDismissed] = useState(false)
  const [fs, setFs] = useState(false)
  const [epSeason, setEpSeason] = useState(null)

  const isSeries = episodes.length > 0
  const ep = isSeries ? episodes[index] : null
  const src = ep ? ep.video : item.video
  const subs = (ep ? ep.subtitles : item.subtitles) || []
  const hasNext = isSeries && index + 1 < episodes.length
  const resumeAt = useRef(startSec)

  const report = useCallback((ended = false) => {
    const v = videoRef.current
    if (!v) return
    onProgress?.({ index, pos: v.currentTime || 0, dur: Number.isFinite(v.duration) ? v.duration : 0, ended })
  }, [index, onProgress])

  const close = useCallback(() => { report(false); onClose() }, [report, onClose])
  useBack(() => (panel ? setPanel(null) : close()))

  const show = useCallback(() => {
    if (locked) return
    setControls(true)
    clearTimeout(hideTimer.current)
    hideTimer.current = setTimeout(() => { if (!videoRef.current?.paused) setControls(false) }, 4500)
  }, [locked])

  const hintTimer = useRef(null)
  const flash = (t, ms = 700) => { setHint(t); clearTimeout(hintTimer.current); hintTimer.current = setTimeout(() => setHint(''), ms) }

  const toggle = useCallback(() => {
    const v = videoRef.current
    if (v.paused || v.ended) v.play().catch(() => {})
    else v.pause()
    show()
  }, [show])

  const seek = useCallback((delta) => {
    const v = videoRef.current
    if (!Number.isFinite(v.duration)) return
    v.currentTime = Math.min(Math.max(v.currentTime + delta, 0), v.duration - 0.5)
    flash(delta < 0 ? '« 10 s' : '10 s »')
    show()
  }, [show])

  const goTo = useCallback((i) => {
    report(false)
    resumeAt.current = 0
    setNextDismissed(false)
    setNextIn(null)
    setPanel(null)
    setIndex(i)
  }, [report])

  // Carga del video: MP4/WebM directo o HLS (m3u8) con hls.js.
  useEffect(() => {
    const v = videoRef.current
    setError('')
    setBuffering(true)
    setTime(0)
    setDuration(0)
    let hls
    const isHls = /\.m3u8(\?|$)|\/hls\//i.test(src)
    if (isHls && Hls.isSupported() && !v.canPlayType('application/vnd.apple.mpegurl')) {
      hls = new Hls({ enableWorker: true })
      hlsRef.current = hls
      hls.loadSource(src)
      hls.attachMedia(v)
      hls.on(Hls.Events.ERROR, (_e, d) => { if (d.fatal) setError(d.type === 'networkError' ? 'No hay conexión con el servidor del video, o el enlace no permite reproducirse en el navegador.' : 'El formato del video no es compatible con este navegador.') })
      hls.on(Hls.Events.MANIFEST_PARSED, () => refreshTracks())
      hls.on(Hls.Events.AUDIO_TRACK_SWITCHED, () => refreshTracks())
    } else {
      hlsRef.current = null
      v.src = src
    }
    v.playbackRate = speed
    v.play().catch(() => setPaused(true))
    let last = 0
    const onMeta = () => {
      setDuration(v.duration)
      if (resumeAt.current && resumeAt.current < v.duration - 15) v.currentTime = resumeAt.current
      refreshTracks()
    }
    const onTime = () => {
      setTime(v.currentTime)
      if (v.buffered.length) setBuffered(v.buffered.end(v.buffered.length - 1))
      if (Math.abs(v.currentTime - last) > 10) { last = v.currentTime; report(false) }
    }
    const onErr = () => {
      const code = v.error?.code
      setError(code === 4
        ? 'Este navegador no puede reproducir el formato del video (por ejemplo MKV o audio AC3). Usá la app de Android, que tiene un reproductor compatible.'
        : 'No se pudo cargar el video. Revisá tu conexión o el enlace.')
    }
    const map = {
      loadedmetadata: onMeta, timeupdate: onTime, error: onErr,
      play: () => setPaused(false), pause: () => { setPaused(true); setControls(true) },
      waiting: () => setBuffering(true), playing: () => setBuffering(false), canplay: () => setBuffering(false),
    }
    Object.entries(map).forEach(([ev, fn]) => v.addEventListener(ev, fn))
    return () => {
      hls?.destroy()
      Object.entries(map).forEach(([ev, fn]) => v.removeEventListener(ev, fn))
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [src])

  const refreshTracks = () => {
    const v = videoRef.current
    if (!v) return
    const hls = hlsRef.current
    let audio = [], audioSel = -1
    if (hls?.audioTracks?.length) {
      audio = hls.audioTracks.map((t, i) => t.name || langName(t.lang) || `Audio ${i + 1}`)
      audioSel = hls.audioTrack
    } else if (v.audioTracks?.length) {
      audio = Array.from(v.audioTracks).map((t, i) => t.label || langName(t.language) || `Audio ${i + 1}`)
      audioSel = Array.from(v.audioTracks).findIndex((t) => t.enabled)
    }
    const tt = Array.from(v.textTracks || [])
    const text = tt.map((t, i) => t.label || langName(t.language) || `Subtítulos ${i + 1}`)
    const textSel = tt.findIndex((t) => t.mode === 'showing')
    setTracks({ audio, text, audioSel, textSel })
  }

  const setAudio = (i) => {
    const hls = hlsRef.current
    if (hls?.audioTracks?.length) hls.audioTrack = i
    else Array.from(videoRef.current.audioTracks || []).forEach((t, k) => { t.enabled = k === i })
    setTimeout(refreshTracks, 100)
    setPanel(null)
  }
  const setText = (i) => {
    Array.from(videoRef.current.textTracks || []).forEach((t, k) => { t.mode = k === i ? 'showing' : 'disabled' })
    setTimeout(refreshTracks, 50)
    setPanel(null)
  }
  const setRate = (r) => { setSpeed(r); videoRef.current.playbackRate = r; setPanel(null) }

  // Tarjeta "Siguiente episodio" en los últimos segundos, con cuenta regresiva.
  useEffect(() => {
    if (!hasNext || nextDismissed || !duration || duration < 120) return
    if (duration - time < 25 && !paused && nextIn === null) setNextIn(10)
  }, [time, duration, hasNext, nextDismissed, paused, nextIn])
  useEffect(() => {
    if (nextIn === null) return
    if (nextIn <= 0) { goTo(index + 1); return }
    const t = setTimeout(() => setNextIn((n) => (n === null ? null : n - 1)), 1000)
    return () => clearTimeout(t)
  }, [nextIn, goTo, index])

  const onEnded = () => {
    if (hasNext) goTo(index + 1)
    else { report(true); onClose() }
  }

  // Pantalla encendida, horizontal en celulares y pantalla completa.
  useEffect(() => {
    const root = rootRef.current
    if (isNative) {
      KeepAwake.keepAwake().catch(() => {})
      if (!isTV) ScreenOrientation.lock({ orientation: 'landscape' }).catch(() => {})
    } else if (touch) {
      root.requestFullscreen?.().catch(() => {})
    }
    const onFs = () => setFs(!!document.fullscreenElement)
    document.addEventListener('fullscreenchange', onFs)
    focusEl(root.querySelector('[data-autofocus]'))
    show()
    return () => {
      clearTimeout(hideTimer.current)
      document.removeEventListener('fullscreenchange', onFs)
      if (isNative) {
        KeepAwake.allowSleep().catch(() => {})
        if (!isTV) ScreenOrientation.unlock().catch(() => {})
      } else if (document.fullscreenElement) document.exitFullscreen().catch(() => {})
    }
  }, [show])

  useEffect(() => {
    if (!panel) return
    const t = setTimeout(() => focusEl(rootRef.current.querySelector('.plp [data-sel]') || rootRef.current.querySelector('.plp button')), 30)
    return () => clearTimeout(t)
  }, [panel, epSeason])

  // Teclado y control remoto.
  useEffect(() => {
    const onKey = (e) => {
      if (panel) return
      if (locked) { e.preventDefault(); e.stopPropagation(); return }
      const onBar = document.activeElement?.classList.contains('pl-bar')
      switch (e.key) {
        case 'MediaPlayPause': case 'MediaPlay': case 'MediaPause': case ' ': case 'k':
          e.preventDefault(); toggle(); return
        case 'MediaFastForward': e.preventDefault(); seek(10); return
        case 'MediaRewind': e.preventDefault(); seek(-10); return
        case 'MediaTrackNext': if (hasNext) goTo(index + 1); return
        case 'f': if (!isNative) toggleFs(); return
        default:
      }
      if (!controls) {
        e.preventDefault(); e.stopPropagation()
        if (e.key === 'ArrowLeft' || e.key === 'ArrowRight') { seek(e.key === 'ArrowRight' ? 10 : -10); setTimeout(() => focusEl(rootRef.current.querySelector('.pl-bar')), 0) }
        else if (e.key === 'Enter') { toggle(); setTimeout(() => focusEl(rootRef.current.querySelector('[data-autofocus]')), 0) }
        else show()
        return
      }
      if (onBar && (e.key === 'ArrowLeft' || e.key === 'ArrowRight')) { e.preventDefault(); e.stopPropagation(); seek(e.key === 'ArrowRight' ? 10 : -10); return }
      show()
    }
    window.addEventListener('keydown', onKey, true)
    return () => window.removeEventListener('keydown', onKey, true)
  }, [controls, panel, locked, show, toggle, seek, hasNext, goTo, index])

  const toggleFs = () => {
    if (document.fullscreenElement) document.exitFullscreen().catch(() => {})
    else rootRef.current.requestFullscreen?.().catch(() => {})
  }

  const onBarPointer = (e) => {
    const r = e.currentTarget.getBoundingClientRect()
    const v = videoRef.current
    if (Number.isFinite(v.duration)) v.currentTime = Math.min(Math.max((e.clientX - r.left) / r.width, 0), 1) * v.duration
    show()
  }

  // Toques: uno muestra/oculta; doble toque a los costados salta 10 s.
  const lastTap = useRef(0)
  const onSurface = (e) => {
    if (e.target !== e.currentTarget && e.target.tagName !== 'VIDEO' && !e.target.classList.contains('pl-layer')) return
    if (locked) { flash('locked', 3000); return }
    const now = Date.now()
    const x = e.clientX / window.innerWidth
    if (touch && now - lastTap.current < 300) {
      lastTap.current = 0
      if (x < 0.33) seek(-10); else if (x > 0.67) seek(10); else toggle()
      return
    }
    lastTap.current = now
    if (!touch) { if (controls) toggle(); else show(); return }
    setTimeout(() => {
      if (lastTap.current === now) setControls((c) => { if (!c) show(); return !c })
    }, 280)
  }

  const pct = duration ? (time / duration) * 100 : 0
  const bpct = duration ? (buffered / duration) * 100 : 0
  const seasonsList = [...new Set(episodes.map((e) => e.season))]
  const panelSeason = epSeason ?? ep?.season ?? seasonsList[0]

  return (
    <div
      ref={rootRef}
      className={`player ${controls && !locked ? '' : 'player--idle'}`}
      data-focus-layer
      onMouseMove={() => !touch && show()}
      onClick={onSurface}
    >
      <video ref={videoRef} playsInline onEnded={onEnded} crossOrigin={subs.length ? 'anonymous' : undefined}>
        {subs.map((s, i) => <track key={s.url} kind="subtitles" src={s.url} label={s.label} srcLang={s.lang || 'es'} default={i === 0 && /^es/i.test(s.lang || '')} />)}
      </video>
      {buffering && !error && <div className="spinner pl-spinner" />}

      <div className="pl-layer pl-top">
        <button className="pl-ico" onClick={close} aria-label="Volver"><Icon name="back" size={30} /></button>
        <div className="pl-title">
          {isSeries ? (
            <>
              <b>{item.title}</b>
              <span>T{ep.season}:E{ep.episode} {ep.title}</span>
            </>
          ) : <b>{item.title}</b>}
        </div>
        {!isNative && !touch && (
          <button className="pl-ico" onClick={toggleFs} aria-label="Pantalla completa"><Icon name={fs ? 'exitFullscreen' : 'fullscreen'} size={30} /></button>
        )}
      </div>

      <div className="pl-layer pl-center">
        <button className="pl-ico pl-skip" onClick={() => seek(-10)} aria-label="Retroceder 10 segundos"><SkipIcon size={64} /></button>
        <button className="pl-ico pl-main" data-autofocus onClick={toggle} aria-label={paused ? 'Reproducir' : 'Pausa'}>
          <Icon name={paused ? 'play' : 'pause'} size={88} />
        </button>
        <button className="pl-ico pl-skip" onClick={() => seek(10)} aria-label="Adelantar 10 segundos"><SkipIcon forward size={64} /></button>
      </div>

      <div className="pl-layer pl-bottom">
        <div className="pl-seek">
          <button className="pl-bar" onClick={onBarPointer} aria-label={`Posición ${fmt(time)} de ${fmt(duration)}`}>
            <span className="pl-bar__buf" style={{ width: bpct + '%' }} />
            <span className="pl-bar__fill" style={{ width: pct + '%' }} />
            <span className="pl-bar__knob" style={{ left: pct + '%' }} />
          </button>
          <span className="pl-time">{fmt(duration ? duration - time : time)}</span>
        </div>
        <div className="pl-actions">
          <button className="pl-act" onClick={() => setPanel('speed')}><Icon name="speed" /> Velocidad ({speed === 1 ? '1x' : speed + 'x'})</button>
          {touch && <button className="pl-act" onClick={() => { setLocked(true); setControls(false); flash('locked', 3000) }}><Icon name="unlock" /> Bloquear</button>}
          {isSeries && episodes.length > 1 && <button className="pl-act" onClick={() => { setEpSeason(null); setPanel('episodes') }}><Icon name="episodes" /> Episodios</button>}
          <button className="pl-act" onClick={() => { refreshTracks(); setPanel('tracks') }}><Icon name="subtitles" /> Audio y subtítulos</button>
          {hasNext && <button className="pl-act" onClick={() => goTo(index + 1)}><Icon name="next" /> Siguiente episodio</button>}
        </div>
      </div>

      {hint && hint !== 'locked' && <div className="pl-hint">{hint}</div>}

      {locked && (
        <button className={`pl-unlock ${hint === 'locked' ? 'on' : ''}`} onClick={(e) => { e.stopPropagation(); setLocked(false); setHint(''); show() }}>
          <Icon name="lock" size={30} />
          <b>Pantalla bloqueada</b>
          <small>Tocá para desbloquear</small>
        </button>
      )}

      {nextIn !== null && (
        <div className="pl-nextcard" onClick={(e) => e.stopPropagation()}>
          <button className="pl-nextcard__gray" onClick={() => { setNextIn(null); setNextDismissed(true) }}>Ver créditos</button>
          <button className="pl-nextcard__go" onClick={() => goTo(index + 1)}><Icon name="play" size={22} /> Siguiente episodio en {nextIn}</button>
        </div>
      )}

      {error && (
        <div className="pl-error" onClick={(e) => e.stopPropagation()}>
          <h2>No se pudo reproducir</h2>
          <p>{error}</p>
          <div>
            <button className="btn btn--play" onClick={() => { setError(''); resumeAt.current = videoRef.current.currentTime; const s = src; videoRef.current.src = ''; videoRef.current.src = s; videoRef.current.play().catch(() => {}) }}>Reintentar</button>
            <button className="btn btn--info" onClick={close}>Salir</button>
          </div>
        </div>
      )}

      {panel && (
        <div className="plp" data-focus-layer onClick={(e) => e.stopPropagation()}>
          <button className="pl-ico plp__close" onClick={() => setPanel(null)} aria-label="Cerrar"><Icon name="close" size={30} /></button>
          {panel === 'speed' && (
            <div className="plp__col">
              <h3>Velocidad de reproducción</h3>
              <div className="plp__speeds">
                {SPEEDS.map(([r, l]) => (
                  <button key={r} className={r === speed ? 'on' : ''} data-sel={r === speed ? '' : undefined} onClick={() => setRate(r)}>
                    <i />{l}
                  </button>
                ))}
              </div>
            </div>
          )}
          {panel === 'tracks' && (
            <>
              <div className="plp__col">
                <h3>Audio</h3>
                {tracks.audio.length === 0 && <button className="on" data-sel="" onClick={() => setPanel(null)}><Icon name="check" /> Original</button>}
                {tracks.audio.map((l, i) => (
                  <button key={i} className={i === tracks.audioSel ? 'on' : ''} data-sel={i === tracks.audioSel ? '' : undefined} onClick={() => setAudio(i)}>
                    <Icon name={i === tracks.audioSel ? 'check' : 'check'} style={{ opacity: i === tracks.audioSel ? 1 : 0 }} /> {l}
                  </button>
                ))}
              </div>
              <div className="plp__col">
                <h3>Subtítulos</h3>
                <button className={tracks.textSel < 0 ? 'on' : ''} onClick={() => setText(-1)}>
                  <Icon name="check" style={{ opacity: tracks.textSel < 0 ? 1 : 0 }} /> Desactivados
                </button>
                {tracks.text.map((l, i) => (
                  <button key={i} className={i === tracks.textSel ? 'on' : ''} onClick={() => setText(i)}>
                    <Icon name="check" style={{ opacity: i === tracks.textSel ? 1 : 0 }} /> {l}
                  </button>
                ))}
                {tracks.text.length === 0 && <p className="plp__none">Este video no tiene subtítulos.</p>}
              </div>
            </>
          )}
          {panel === 'episodes' && (
            <>
              {seasonsList.length > 1 && (
                <div className="plp__col plp__col--narrow">
                  <h3>Temporadas</h3>
                  {seasonsList.map((s) => (
                    <button key={s} className={s === panelSeason ? 'on' : ''} onClick={() => setEpSeason(s)}>Temporada {s}</button>
                  ))}
                </div>
              )}
              <div className="plp__col plp__col--wide">
                <h3>{item.title} · Temporada {panelSeason}</h3>
                {episodes.map((e, i) => e.season !== panelSeason ? null : (
                  <button key={i} className={`plp__ep ${i === index ? 'on' : ''}`} data-sel={i === index ? '' : undefined} onClick={() => goTo(i)}>
                    <span>{e.episode}</span>
                    <b>{e.title}</b>
                    {i === index && <small>Viendo</small>}
                  </button>
                ))}
              </div>
            </>
          )}
        </div>
      )}
    </div>
  )
}
