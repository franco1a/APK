import { useEffect, useRef, useState } from 'react'
import Poster from './Poster'
import Icon from './Icons'
import { Meta } from './Hero'
import { colorsFor } from '../api'
import { useBack, focusEl } from '../tv'
import { loadTitle } from '../lib/titles'
import { readProgress } from '../lib/progress'

// Ficha del título: portada, botones, descripción, episodios por temporada y similares.
export default function DetailModal({ item: base, token, catalog, onClose, onPlay, inList, toggleList, onOpen }) {
  const [item, setItem] = useState(base)
  const [loadErr, setLoadErr] = useState('')
  const isSeries = base.type === 'series'
  const prog = readProgress()[base.id]
  const seasons = [...new Set((item.episodes || []).map((e) => e.season))].sort((a, b) => a - b)
  const [season, setSeason] = useState(prog?.season || null)
  const curSeason = season ?? seasons[0] ?? 1

  const boxRef = useRef(null)
  useBack(onClose)
  useEffect(() => {
    const prev = document.activeElement
    document.body.style.overflow = 'hidden'
    focusEl(boxRef.current?.querySelector('[data-autofocus]'))
    return () => { document.body.style.overflow = ''; prev?.focus?.({ preventScroll: true }) }
  }, [])
  useEffect(() => {
    if (!isSeries) return
    let alive = true
    loadTitle(base, token).then((full) => alive && setItem(full)).catch((e) => alive && setLoadErr(e.message))
    return () => { alive = false }
  }, [base, token, isSeries])

  const similar = catalog
    .filter((t) => t.id !== item.id && t.genres.some((g) => item.genres.includes(g)))
    .slice(0, 12)
  const [a, b] = colorsFor(item.title)
  const bg = item.backdrop || item.poster
  const episodes = (item.episodes || []).filter((e) => e.season === curSeason)
  const resumeEp = prog?.season ? (item.episodes || []).find((e) => e.season === prog.season && e.episode === prog.episode) : null
  const loading = isSeries && !item.episodes && !loadErr
  const playLabel = resumeEp ? `Reanudar T${resumeEp.season}:E${resumeEp.episode}` : prog?.pos ? 'Reanudar' : 'Reproducir'

  return (
    <div className="modal" onClick={onClose}>
      <div className="modal__box" ref={boxRef} data-focus-layer role="dialog" aria-modal="true" aria-label={item.title} onClick={(e) => e.stopPropagation()}>
        <button className="modal__close" onClick={onClose} aria-label="Cerrar"><Icon name="close" size={22} /></button>
        <div className={`modal__media ${item.backdrop ? '' : 'modal__media--poster'}`} style={{ background: `linear-gradient(135deg, ${a}, ${b})` }}>
          {bg && <img className="modal__bg" src={bg} alt="" />}
          {!item.backdrop && item.poster && <img className="modal__poster" src={item.poster} alt="" />}
          <div className="modal__fade" />
          <div className="modal__head">
            <h2>{item.title}</h2>
            <div className="hero__actions">
              <button className="btn btn--play" data-autofocus disabled={loading} onClick={() => onPlay(item, resumeEp || null)}>
                <Icon name="play" size={28} /> {loading ? 'Cargando…' : playLabel}
              </button>
              <button className="btn btn--round" onClick={() => toggleList(item.id)} aria-label={inList ? 'Quitar de Mi lista' : 'Agregar a Mi lista'}>
                <Icon name={inList ? 'check' : 'plus'} size={24} />
              </button>
            </div>
          </div>
        </div>
        <div className="modal__body">
          <div>
            <Meta item={item} />
            {prog?.dur > 0 && !resumeEp && (
              <div className="modal__prog"><span><i style={{ width: `${(prog.pos / prog.dur) * 100}%` }} /></span>Quedan {Math.max(1, Math.round((prog.dur - prog.pos) / 60))} min</div>
            )}
            <p className="modal__desc">{item.description || (isSeries ? 'Serie' : 'Película') + (item.genres[0] ? ` de ${item.genres[0]}.` : '.')}</p>
          </div>
          <div className="modal__side">
            {item.genres.length > 0 && <p><span>Géneros:</span> {item.genres.join(', ')}</p>}
            {item.year && <p><span>Año:</span> {item.year}</p>}
          </div>
        </div>

        {isSeries && (
          <div className="episodes">
            <div className="episodes__head">
              <h3>Episodios</h3>
              {seasons.length > 1 && (
                <div className="seasons">
                  {seasons.map((s) => (
                    <button key={s} className={s === curSeason ? 'on' : ''} onClick={() => setSeason(s)}>Temporada {s}</button>
                  ))}
                </div>
              )}
              {seasons.length === 1 && <span className="episodes__season">Temporada {seasons[0]}</span>}
            </div>
            {loading && <div className="spinner" />}
            {loadErr && <p className="page__empty">{loadErr}</p>}
            {episodes.map((ep) => {
              const current = resumeEp === ep
              return (
                <button key={ep.season + '-' + ep.episode + ep.video} className={`episode ${current ? 'episode--current' : ''}`} onClick={() => onPlay(item, ep)}>
                  <span className="episode__num">{ep.episode}</span>
                  <span className="episode__thumb" style={{ background: `linear-gradient(135deg, ${a}, ${b})` }}>
                    {item.backdrop || item.poster ? <img src={item.backdrop || item.poster} alt="" loading="lazy" /> : null}
                    <Icon name="play" size={30} />
                    {current && prog?.dur > 0 && <span className="poster__progress"><i style={{ width: `${(prog.pos / prog.dur) * 100}%` }} /></span>}
                  </span>
                  <span className="episode__info">
                    <b>{ep.title}</b>
                    {ep.description && <small>{ep.description}</small>}
                  </span>
                  {ep.duration && <span className="episode__dur">{ep.duration}</span>}
                </button>
              )
            })}
          </div>
        )}

        {similar.length > 0 && (
          <div className="modal__similar">
            <h3>Más títulos similares</h3>
            <div className="grid grid--small">
              {similar.map((t) => (
                <button key={t.id} className="card" onClick={() => onOpen(t)} aria-label={t.title}>
                  <Poster item={t} />
                </button>
              ))}
            </div>
          </div>
        )}
      </div>
    </div>
  )
}
