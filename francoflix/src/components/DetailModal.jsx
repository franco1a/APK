import { useEffect } from 'react'
import Poster from './Poster'
import { titles } from '../data'

export default function DetailModal({ item, onClose, onPlay, inList, toggleList, onOpen }) {
  useEffect(() => {
    const onKey = (e) => e.key === 'Escape' && onClose()
    window.addEventListener('keydown', onKey)
    document.body.style.overflow = 'hidden'
    return () => { window.removeEventListener('keydown', onKey); document.body.style.overflow = '' }
  }, [onClose])

  const similar = titles
    .filter((t) => t.id !== item.id && t.genres.some((g) => item.genres.includes(g)))
    .slice(0, 6)

  return (
    <div className="modal" onClick={onClose}>
      <div className="modal__box" onClick={(e) => e.stopPropagation()}>
        <button className="modal__close" onClick={onClose} aria-label="Cerrar">✕</button>
        <div className="modal__media" style={{ background: `linear-gradient(135deg, ${item.colors[0]}, ${item.colors[1]})` }}>
          <video key={item.id} src={item.video} autoPlay muted loop playsInline />
          <div className="modal__fade" />
          <div className="modal__head">
            <h2>{item.title}</h2>
            <div className="hero__actions">
              <button className="btn btn--play" onClick={() => onPlay(item)}>▶ Reproducir</button>
              <button className="btn btn--round" onClick={() => toggleList(item.id)} title={inList ? 'Quitar de Mi lista' : 'Agregar a Mi lista'}>
                {inList ? '✓' : '+'}
              </button>
            </div>
          </div>
        </div>
        <div className="modal__body">
          <div>
            <p className="hero__meta">
              <span className="match">{item.match}% para vos</span> · {item.year} · <span className="age">{item.age}</span> · {item.duration} · <span className="hd">HD</span>
            </p>
            <p className="modal__desc">{item.description}</p>
          </div>
          <div className="modal__side">
            <p><span>Géneros:</span> {item.genres.join(', ')}</p>
            {item.original && <p><span>Producción:</span> Original FrancoFlix</p>}
          </div>
        </div>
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
