import { useEffect, useRef, useState } from 'react'
import Logo from './Logo'
import { useBack } from '../tv'

const links = [
  ['home', 'Inicio'],
  ['series', 'Series'],
  ['movies', 'Películas'],
  ['mylist', 'Mi lista'],
]

export default function Navbar({ view, setView, query, setQuery, account, onLogout }) {
  const [menu, setMenu] = useState(false)
  const [scrolled, setScrolled] = useState(false)
  const [searchOpen, setSearchOpen] = useState(false)
  const inputRef = useRef(null)

  useEffect(() => { if (searchOpen) inputRef.current?.focus() }, [searchOpen])
  useBack(() => setMenu(false), menu)

  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 40)
    window.addEventListener('scroll', onScroll)
    return () => window.removeEventListener('scroll', onScroll)
  }, [])

  return (
    <header className={`nav ${scrolled ? 'nav--solid' : ''}`}>
      <button className="nav__brand" onClick={() => { setView('home'); setQuery('') }}>
        <Logo size={26} />
      </button>
      <nav className="nav__links">
        {links.map(([id, label]) => (
          <button
            key={id}
            className={view === id && !query ? 'active' : ''}
            onClick={() => { setView(id); setQuery('') }}
          >
            {label}
          </button>
        ))}
      </nav>
      <div className="nav__right">
        <div className={`search ${searchOpen || query ? 'search--open' : ''}`}>
          <button className="search__icon" aria-label="Buscar" onClick={() => setSearchOpen((o) => !o)}>
            <svg viewBox="0 0 24 24" width="20" height="20"><path fill="currentColor" d="M15.5 14h-.8l-.3-.3A6.5 6.5 0 1 0 14 15.5l.3.3v.8l5 5 1.5-1.5-5-5zm-6 0a4.5 4.5 0 1 1 0-9 4.5 4.5 0 0 1 0 9z"/></svg>
          </button>
          <input
            placeholder="Títulos, géneros..."
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            onBlur={() => !query && setSearchOpen(false)}
            ref={inputRef}
          />
        </div>
        <div className="nav__account">
          <button className="nav__profile" onClick={() => setMenu((m) => !m)} title={account.name}>
            <span className="avatar">{account.name[0]?.toUpperCase()}</span>
          </button>
          {menu && (
            <div className="nav__menu" data-focus-layer onMouseLeave={() => setMenu(false)}>
              <p>{account.name}</p>
              <button data-autofocus ref={(el) => el?.focus()} onClick={onLogout}>Cerrar sesión</button>
              <button onClick={() => setMenu(false)}>Volver</button>
            </div>
          )}
        </div>
      </div>
    </header>
  )
}
