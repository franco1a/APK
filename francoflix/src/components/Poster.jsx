import { useState } from 'react'
import { colorsFor } from '../api'

// Usa la imagen del repositorio; si no hay (o falla), genera un póster con degradado.
export default function Poster({ item, large = false }) {
  const [failed, setFailed] = useState(false)
  const img = large ? item.poster || item.backdrop : item.backdrop || item.poster
  const [a, b] = colorsFor(item.title)
  const showImg = img && !failed
  return (
    <div className={`poster ${large ? 'poster--large' : ''}`} style={{ background: `linear-gradient(135deg, ${a}, ${b})` }}>
      {showImg && <img src={img} alt="" loading="lazy" onError={() => setFailed(true)} />}
      <div className="poster__shine" />
      {(!showImg || !large) && <span className="poster__title">{item.title}</span>}
    </div>
  )
}
