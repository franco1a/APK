import { useEffect, useState } from 'react'
import Poster from './Poster'
import { Meta } from './Hero'
import { colorsFor } from '../api'

export default function DetailModal({ item, catalog, onClose, onPlay, inList, toggleList, onOpen }) {
  const seasons = [...new Set((item.episodes || []).map((e) => e.season))].sort((a, b) => a - b)
  const [season, setSeason] = useState(seasons[0] || 1)

  useEffect(() => {
    const onKey = (e) => e.key === 'Escape' && onClose()
    window.addEventListener('keydown', onKey)
    document.body.style.overflow = 'hidden'
    return () => { window.removeEventListener('keydown', onKey); document.body.style.overflow = '' }
  }, [onClose])

  const similar = catalog
    .filter((t) => t.id !== item.id && t.genres.some((g) => item.genres.includes(g)))
    .slice(0, 6)
  const [a, b] = colorsFor(item.title)
  const bg = item.backdrop || item.poster
  const episodes = (item.episodes || []).filter((e) => e.season === season).sort((x, y) => x.episode - y.episode)

  return (
    <div className="modal" onClick={onClose}>
      <div className="modal__box" onClick={(e) => e.stopPropagation()}>
        <button className="modal__close" onClick={onClose} aria-label="Cerrar">✕</button>
        <div className="modal__media" style={{ background: `linear-gradient(135deg, ${a}, ${b})` }}>
          {bg && <img src={bg} alt="" />}
          <div className="modal__fade" />
          <div className="modal__head">
            <h2>{item.title}</h2>
            <div className="hero__actions">
              <button className="btn btn--play" onClick={() => onPlay(item, item.episodes?.length ? episodes[0] : null)}>▶ Reproducir</button>
              <button className="btn btn--round" onClick={() => toggleList(item.id)} title={inList ? 'Quitar de Mi lista' : 'Agregar a Mi lista'}>
                {inList ? '✓' : '+'}
              </button>
            </div>
          </div>
        </div>
        <div className="modal__body">
          <div>
            <Meta item={item} />
            <p className="modal__desc">{item.description || 'Sin descripción.'}</p>
          </div>
          <div className="modal__side">
            {item.genres.length > 0 && <p><span>Géneros:</span> {item.genres.join(', ')}</p>}
            <p><span>Repositorio:</span> {item.repoName}</p>
          </div>
        </div>

        {seasons.length > 0 && (
          <div className="episodes">
            <div className="episodes__head">
              <h3>Episodios</h3>
              {seasons.length > 1 && (
                <select value={season} onChange={(e) => setSeason(Number(e.target.value))}>
                  {seasons.map((s) => <option key={s} value={s}>Temporada {s}</option>)}
                </select>
              )}
            </div>
            {episodes.map((ep) => (
              <button key={ep.season + '-' + ep.episode} className="episode" onClick={() => onPlay(item, ep)}>
                <span className="episode__num">{ep.episode}</span>
                <span className="episode__info">
                  <b>{ep.title}</b>
                  {ep.description && <small>{ep.description}</small>}
                </span>
                {ep.duration && <span className="episode__dur">{ep.duration}</span>}
              </button>
            ))}
          </div>
        )}

        {similar.length > 0 && (
          <div className="modal__similar">
            <h3>Más títulos similares</h3>
            <div className="grid">
              {similar.map((t) => (
                <button key={t.id} className="card" onClick={() => onOpen(t)}>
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
