import { memo, useState } from 'react'
import { colorsFor } from '../api'

// Póster vertical (como en las apps de streaming). Si no hay imagen, uno generado con el título.
function Poster({ item, wide = false, progress }) {
  const [failed, setFailed] = useState(false)
  const img = wide ? item.backdrop || item.poster : item.poster || item.backdrop
  const [a, b] = colorsFor(item.title)
  const showImg = img && !failed
  return (
    <div className={`poster ${wide ? 'poster--wide' : ''} ${showImg ? '' : 'poster--noimg'}`} style={showImg ? undefined : { background: `linear-gradient(160deg, ${a}, ${b})` }}>
      {showImg && <img src={img} alt="" loading="lazy" decoding="async" onError={() => setFailed(true)} />}
      {!showImg && (
        <>
          <span className="poster__brand">F</span>
          <span className="poster__title">{item.title}</span>
        </>
      )}
      {item.type === 'series' && showImg && !wide && <span className="poster__tag">SERIE</span>}
      {progress > 0 && <span className="poster__progress"><i style={{ width: `${Math.min(100, progress * 100)}%` }} /></span>}
    </div>
  )
}
export default memo(Poster)
