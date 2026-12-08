import { useEffect, useState } from 'react'
import { colorsFor } from '../api'
import Icon from './Icons'

const isDirectVideo = (u) => /\.(mp4|webm)(\?|$)/i.test(u || '')

// Portada grande: imagen de fondo (o el póster desenfocado), título, datos y botones.
export default function Hero({ items, onPlay, onInfo, inList, toggleList }) {
  const [index, setIndex] = useState(0)
  const [imgOk, setImgOk] = useState(true)
  const item = items[index % Math.max(items.length, 1)]

  useEffect(() => {
    if (items.length < 2) return
    const t = setInterval(() => setIndex((i) => (i + 1) % items.length), 10000)
    return () => clearInterval(t)
  }, [items.length])
  useEffect(() => setImgOk(true), [item?.id])

  if (!item) return null
  const [a, b] = colorsFor(item.title)
  const wideImg = item.backdrop
  const poster = item.poster

  return (
    <section className={`hero ${wideImg ? 'hero--wide' : 'hero--poster'}`} style={{ '--c1': a, '--c2': b }}>
      {wideImg && imgOk && <img key={'w' + item.id} className="hero__bg" src={wideImg} alt="" onError={() => setImgOk(false)} />}
      {!wideImg && poster && imgOk && (
        <>
          <img key={'b' + item.id} className="hero__bg hero__bg--blur" src={poster} alt="" onError={() => setImgOk(false)} />
          <img key={'p' + item.id} className="hero__poster" src={poster} alt="" />
        </>
      )}
      {isDirectVideo(item.trailer) && <video key={'v' + item.id} className="hero__bg" src={item.trailer} autoPlay muted loop playsInline />}
      <div className="hero__fade" />
      <div className="hero__content" key={'c' + item.id}>
        <p className="hero__kicker"><b>F</b>{item.type === 'series' ? 'S E R I E' : 'P E L Í C U L A'}</p>
        <h1 className={`hero__title ${item.title.length > 24 ? 'hero__title--long' : ''}`}>{item.title}</h1>
        <Meta item={item} />
        {item.description && <p className="hero__desc">{item.description}</p>}
        <div className="hero__actions">
          <button className="btn btn--play" data-autofocus onClick={() => onPlay(item)}><Icon name="play" size={28} /> Reproducir</button>
          <button className="btn btn--info" onClick={() => onInfo(item)}><Icon name="info" size={24} /> <span className="hide-sm">Más información</span><span className="show-sm">Info</span></button>
          {toggleList && (
            <button className="btn btn--round" onClick={() => toggleList(item.id)} aria-label={inList?.(item.id) ? 'Quitar de Mi lista' : 'Agregar a Mi lista'}>
              <Icon name={inList?.(item.id) ? 'check' : 'plus'} size={24} />
            </button>
          )}
        </div>
      </div>
      {items.length > 1 && (
        <div className="hero__dots">
          {items.map((it, i) => (
            <button key={it.id} tabIndex={-1} className={i === index ? 'on' : ''} onClick={() => setIndex(i)} aria-label={it.title} />
          ))}
        </div>
      )}
    </section>
  )
}

export function Meta({ item, extra }) {
  const seasons = item.seasons || (item.episodes?.length ? new Set(item.episodes.map((e) => e.season)).size : 0)
  const parts = [
    item.year,
    item.age && <span className="age">{item.age}</span>,
    item.type === 'series' && seasons ? (seasons === 1 ? `${item.episodeCount || item.episodes?.length || ''} episodios`.trim() : `${seasons} temporadas`) : item.duration,
    item.genres?.[0],
    extra,
  ].filter(Boolean)
  return (
    <p className="hero__meta">
      {parts.map((p, i) => (
        <span key={i}>{i > 0 && <i className="dot" />}{p}</span>
      ))}
    </p>
  )
}
