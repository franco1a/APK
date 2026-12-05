import Logo from './Logo'
import { profiles } from '../data'

export default function ProfileGate({ onSelect }) {
  return (
    <div className="gate">
      <div className="gate__logo"><Logo size={34} /></div>
      <h1>¿Quién está viendo?</h1>
      <div className="gate__list">
        {profiles.map((p) => (
          <button key={p.id} className="gate__profile" onClick={() => onSelect(p)}>
            <span className="avatar avatar--big" style={{ background: p.color }}>
              {p.kids ? '★' : p.name[0]}
            </span>
            <span>{p.name}</span>
          </button>
        ))}
      </div>
    </div>
  )
}
