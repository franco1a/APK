import { memo, useRef } from 'react'
import Poster from './Poster'
import Icon from './Icons'

export const ROW_MAX = 30

// Fila horizontal de pósters. Si hay muchos títulos, muestra los primeros y "Ver todo".
function Row({ title, items, onOpen, onAll, progress, wide }) {
  const ref = useRef(null)
  if (!items.length) return null
  const shown = items.slice(0, ROW_MAX)
  const more = items.length > shown.length
  const scroll = (dir) => ref.current.scrollBy({ left: dir * ref.current.clientWidth * 0.85, behavior: 'smooth' })

  return (
    <section className="row">
      <div className="row__head">
        <h2 className="row__title">{title}</h2>
        {more && onAll && (
          <button className="row__all" onClick={onAll}>Ver todo <Icon name="chevron" size={18} /></button>
        )}
      </div>
      <div className="row__wrap">
        <button className="row__arrow row__arrow--left" tabIndex={-1} onClick={() => scroll(-1)} aria-label="Anterior">‹</button>
        <div className="row__track" ref={ref}>
          {shown.map((item) => {
            const p = progress?.[item.id]
            return (
              <button key={item.id} className="card" onClick={() => onOpen(item)} aria-label={item.title}>
                <Poster item={item} wide={wide} progress={p && p.dur ? p.pos / p.dur : 0} />
                {p?.season && <span className="card__ep">T{p.season}:E{p.episode}</span>}
              </button>
            )
          })}
          {more && onAll && (
            <button className="card card--all" onClick={onAll}>
              <span className="poster poster--all"><b>Ver todo</b><small>{items.length} títulos</small></span>
            </button>
          )}
        </div>
        <button className="row__arrow row__arrow--right" tabIndex={-1} onClick={() => scroll(1)} aria-label="Siguiente">›</button>
      </div>
    </section>
  )
}
export default memo(Row)
