import { useEffect, useState } from 'react'

export default function Hero({ items, onPlay, onInfo }) {
  const [index, setIndex] = useState(0)
  const item = items[index]

  useEffect(() => {
    if (items.length < 2) return
    const t = setInterval(() => setIndex((i) => (i + 1) % items.length), 9000)
    return () => clearInterval(t)
  }, [items.length])

  if (!item) return null
  const [a, b] = item.colors

  return (
    <section className="hero" style={{ '--c1': a, '--c2': b }}>
      <video key={item.id} className="hero__video" src={item.video} autoPlay muted loop playsInline />
      <div className="hero__fade" />
      <div className="hero__content" key={'c' + item.id}>
        {item.original && <p className="hero__kicker"><b>F</b> ORIGINAL FRANCOFLIX</p>}
        <h1 className="hero__title">{item.title}</h1>
        <p className="hero__meta">
          <span className="match">{item.match}% para vos</span> · {item.year} · <span className="age">{item.age}</span> · {item.duration}
        </p>
        <p className="hero__desc">{item.description}</p>
        <div className="hero__actions">
          <button className="btn btn--play" onClick={() => onPlay(item)}>▶ Reproducir</button>
          <button className="btn btn--info" onClick={() => onInfo(item)}>ⓘ Más información</button>
        </div>
      </div>
      <div className="hero__dots">
        {items.map((it, i) => (
          <button key={it.id} className={i === index ? 'on' : ''} onClick={() => setIndex(i)} aria-label={it.title} />
        ))}
      </div>
    </section>
  )
}
