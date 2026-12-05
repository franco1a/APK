import { useRef } from 'react'
import Poster from './Poster'

export default function Row({ title, items, large, onOpen, ranked }) {
  const ref = useRef(null)
  const scroll = (dir) => {
    const el = ref.current
    el.scrollBy({ left: dir * el.clientWidth * 0.85, behavior: 'smooth' })
  }
  if (!items.length) return null

  return (
    <section className="row">
      <h2 className="row__title">{title}</h2>
      <div className="row__wrap">
        <button className="row__arrow row__arrow--left" onClick={() => scroll(-1)} aria-label="Anterior">‹</button>
        <div className="row__track" ref={ref}>
          {items.map((item, i) => (
            <button key={item.id} className={`card ${ranked ? 'card--ranked' : ''}`} onClick={() => onOpen(item)}>
              {ranked && <span className="card__rank">{i + 1}</span>}
              <Poster item={item} large={large || ranked} />
            </button>
          ))}
        </div>
        <button className="row__arrow row__arrow--right" onClick={() => scroll(1)} aria-label="Siguiente">›</button>
      </div>
    </section>
  )
}
