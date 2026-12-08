import { useEffect, useRef, useState } from 'react'
import Poster from './Poster'

const STEP = 60

// Cuadrícula de pósters que se va cargando a medida que se baja (sirve para miles de títulos).
export default function Grid({ title, items, onOpen, empty, subtitle }) {
  const [limit, setLimit] = useState(STEP)
  const sentinel = useRef(null)
  useEffect(() => setLimit(STEP), [items])
  useEffect(() => {
    const el = sentinel.current
    if (!el || limit >= items.length) return
    const io = new IntersectionObserver((e) => { if (e[0].isIntersecting) setLimit((l) => l + STEP) }, { rootMargin: '800px' })
    io.observe(el)
    return () => io.disconnect()
  }, [limit, items.length])

  return (
    <section className="page">
      <h1 className="page__title">{title}</h1>
      {subtitle && <p className="page__sub">{subtitle}</p>}
      {items.length === 0 ? (
        <p className="page__empty">{empty}</p>
      ) : (
        <div className="grid">
          {items.slice(0, limit).map((t) => (
            <button key={t.id} className="card" onClick={() => onOpen(t)} aria-label={t.title}>
              <Poster item={t} />
            </button>
          ))}
        </div>
      )}
      {limit < items.length && <div ref={sentinel} className="grid__more"><div className="spinner" /></div>}
    </section>
  )
}
