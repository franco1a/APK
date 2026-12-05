// Póster generado por CSS: no usamos imágenes con derechos de autor.
export default function Poster({ item, large = false }) {
  const [a, b] = item.colors
  return (
    <div
      className={`poster ${large ? 'poster--large' : ''}`}
      style={{ background: `linear-gradient(135deg, ${a} 0%, ${b} 100%)` }}
    >
      <div className="poster__shine" />
      {item.original && <span className="poster__badge">F</span>}
      <span className="poster__title">{item.title}</span>
    </div>
  )
}
