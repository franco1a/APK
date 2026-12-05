import { useEffect, useState } from 'react'
import { colorsFor } from '../api'

const isDirectVideo = (u) => /\.(mp4|webm)(\?|$)/i.test(u || '')

export default function Hero({ items, onPlay, onInfo }) {
  const [index, setIndex] = useState(0)
  const item = items[index % Math.max(items.length, 1)]

  useEffect(() => {
    if (items.length < 2) return
    const t = setInterval(() => setIndex((i) => (i + 1) % items.length), 9000)
    return () => clearInterval(t)
  }, [items.length])

  if (!item) return null
  const [a, b] = colorsFor(item.title)
  const bg = item.backdrop || item.poster

  return (
    <section className="hero" style={{ '--c1': a, '--c2': b }}>
      {bg && <img key={'i' + item.id} className="hero__video" src={bg} alt="" />}
      {isDirectVideo(item.trailer) && (
        <video key={'v' + item.id} className="hero__video" src={item.trailer} autoPlay muted loop playsInline />
      )}
      <div className="hero__fade" />
      <div className="hero__content" key={'c' + item.id}>
        <p className="hero__kicker">{item.type === 'series' ? 'SERIE' : 'PELÍCULA'}</p>
        <h1 className="hero__title">{item.title}</h1>
        <Meta item={item} />
        {item.description && <p className="hero__desc">{item.description}</p>}
        <div className="hero__actions">
          <button className="btn btn--play" data-autofocus onClick={() => onPlay(item)}>▶ Reproducir</button>
          <button className="btn btn--info" onClick={() => onInfo(item)}>ⓘ Más información</button>
        </div>
      </div>
      {items.length > 1 && (
        <div className="hero__dots">
          {items.map((it, i) => (
            <button key={it.id} className={i === index ? 'on' : ''} onClick={() => setIndex(i)} aria-label={it.title} />
          ))}
        </div>
      )}
    </section>
  )
}

export function Meta({ item, extra }) {
  const parts = [
    item.year,
    item.age && <span className="age">{item.age}</span>,
    item.type === 'series' && item.episodes?.length
      ? `${new Set(item.episodes.map((e) => e.season)).size} temporada(s)`
      : item.duration,
    extra,
  ].filter(Boolean)
  return (
    <p className="hero__meta">
      {parts.map((p, i) => (
        <span key={i}>{i > 0 && ' · '}{p}</span>
      ))}
    </p>
  )
}
