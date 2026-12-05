import Poster from './Poster'

export default function Grid({ title, items, onOpen, empty }) {
  return (
    <section className="page">
      <h1 className="page__title">{title}</h1>
      {items.length === 0 ? (
        <p className="page__empty">{empty}</p>
      ) : (
        <div className="grid">
          {items.map((t) => (
            <button key={t.id} className="card" onClick={() => onOpen(t)}>
              <Poster item={t} />
            </button>
          ))}
        </div>
      )}
    </section>
  )
}
