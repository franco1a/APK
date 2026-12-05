import { useCallback, useEffect, useMemo, useState } from 'react'
import CodeLogin from './components/CodeLogin'
import Navbar from './components/Navbar'
import Hero from './components/Hero'
import Row from './components/Row'
import Grid from './components/Grid'
import DetailModal from './components/DetailModal'
import Player from './components/Player'
import Logo from './components/Logo'
import { api } from './api'
import { useBack, focusEl } from './tv'
import './App.css'

function useStoredState(key, initial) {
  const [value, setValue] = useState(() => {
    try { return JSON.parse(localStorage.getItem(key)) ?? initial } catch { return initial }
  })
  useEffect(() => {
    if (value === null) localStorage.removeItem(key)
    else localStorage.setItem(key, JSON.stringify(value))
  }, [key, value])
  return [value, setValue]
}

export default function App() {
  const [session, setSession] = useStoredState('ff-session', null) // { token, account: { name } }
  const [catalog, setCatalog] = useState(null) // { repos, items }
  const [loadError, setLoadError] = useState('')
  const [myList, setMyList] = useStoredState('ff-mylist', [])
  const [recent, setRecent] = useStoredState('ff-recent', [])
  const [view, setView] = useState('home')
  const [query, setQuery] = useState('')
  const [selected, setSelected] = useState(null)
  const [playing, setPlaying] = useState(null) // { item, episode }

  const token = session?.token

  const load = useCallback(async () => {
    if (!token) return
    setLoadError('')
    try {
      setCatalog(await api('/api/catalog', { token }))
    } catch (e) {
      if (e.status === 401) setSession(null)
      else setLoadError(e.message)
    }
  }, [token, setSession])

  useEffect(() => { load() }, [load])
  useEffect(() => { window.scrollTo(0, 0) }, [view, query])

  // Atrás: primero limpia la búsqueda, después vuelve a Inicio; desde Inicio sale de la app.
  useBack(() => (query ? setQuery('') : setView('home')), !!session && !playing && !selected && (!!query || view !== 'home'))

  // Con control remoto, el foco empieza en "Reproducir" de la portada.
  useEffect(() => {
    if (!catalog || playing || selected) return
    const t = setTimeout(() => {
      const a = document.activeElement
      if (!a || a === document.body || !document.body.contains(a)) focusEl(document.querySelector('.hero [data-autofocus]') || document.querySelector('.card'))
    }, 50)
    return () => clearTimeout(t)
  }, [catalog, view, playing, selected])

  const logout = async () => {
    try { await api('/api/logout', { method: 'POST', token }) } catch { /* ya no importa */ }
    setSession(null)
    setCatalog(null)
  }

  const items = useMemo(() => catalog?.items || [], [catalog])
  const byId = useMemo(() => new Map(items.map((t) => [t.id, t])), [items])
  const pick = (ids) => ids.map((id) => byId.get(id)).filter(Boolean)

  const toggleList = (id) => setMyList((l) => (l.includes(id) ? l.filter((x) => x !== id) : [id, ...l]))
  const play = (item, episode = null) => {
    if (!episode && item.episodes?.length && !item.video) {
      episode = [...item.episodes].sort((a, b) => a.season - b.season || a.episode - b.episode)[0]
    }
    setSelected(null)
    setPlaying({ item, episode })
    setRecent((r) => [item.id, ...r.filter((x) => x !== item.id)].slice(0, 20))
  }
  const closePlayer = useCallback(() => setPlaying(null), [])
  const closeModal = useCallback(() => setSelected(null), [])

  if (!session) return <CodeLogin onLogin={setSession} />
  if (playing) {
    return (
      <Player
        item={playing.item}
        episode={playing.episode}
        onClose={closePlayer}
        onEpisode={(ep) => setPlaying((p) => ({ ...p, episode: ep }))}
      />
    )
  }

  const q = query.trim().toLowerCase()
  let content

  if (!catalog) {
    content = (
      <div className="empty">
        {loadError ? (
          <>
            <h1>No pudimos cargar el catálogo</h1>
            <p>{loadError}</p>
            <button className="btn btn--play" onClick={load}>Reintentar</button>
          </>
        ) : (
          <div className="spinner" aria-label="Cargando" />
        )}
      </div>
    )
  } else if (items.length === 0) {
    content = (
      <div className="empty">
        <Logo size={48} />
        <h1>Todavía no hay contenido</h1>
        <p>Cuando el administrador agregue un repositorio desde el panel de control, los títulos van a aparecer acá.</p>
        <button className="btn btn--info" onClick={load}>Actualizar</button>
      </div>
    )
  } else if (q) {
    const results = items.filter(
      (t) => t.title.toLowerCase().includes(q) || t.genres.some((g) => g.toLowerCase().includes(q)),
    )
    content = <Grid title={`Resultados para "${query}"`} items={results} onOpen={setSelected} empty="No encontramos títulos que coincidan con tu búsqueda." />
  } else if (view === 'mylist') {
    content = <Grid title="Mi lista" items={pick(myList)} onOpen={setSelected} empty="Todavía no agregaste nada. Tocá + en cualquier título para guardarlo acá." />
  } else {
    const list = view === 'series' ? items.filter((t) => t.type === 'series')
      : view === 'movies' ? items.filter((t) => t.type === 'movie')
      : items
    const featured = list.filter((t) => t.featured)
    const heroItems = (featured.length ? featured : list.filter((t) => t.backdrop || t.poster)).slice(0, 5)
    const genres = [...new Set(list.flatMap((t) => t.genres))]
    const rows = [
      view === 'home' && { id: 'continue', title: `Seguir viendo como ${session.account.name}`, items: pick(recent) },
      view === 'home' && { id: 'mine', title: 'Mi lista', items: pick(myList) },
      { id: 'new', title: 'Agregados recientemente', items: [...list].reverse().slice(0, 20), large: true },
      ...(view === 'home' && catalog.repos.length > 1
        ? catalog.repos.map((r) => ({ id: 'repo-' + r.id, title: r.name, items: list.filter((t) => t.repoId === r.id) }))
        : []),
      ...genres.map((g) => ({ id: 'g-' + g, title: g, items: list.filter((t) => t.genres.includes(g)) })),
      genres.length === 0 && { id: 'all', title: 'Todo el catálogo', items: list },
    ].filter((r) => r && r.items.length)

    content = list.length === 0 ? (
      <Grid title={view === 'series' ? 'Series' : 'Películas'} items={[]} empty="No hay títulos de este tipo todavía." />
    ) : (
      <>
        <Hero key={view} items={heroItems.length ? heroItems : list.slice(0, 1)} onPlay={play} onInfo={setSelected} />
        <div className="rows">
          {rows.map((r) => (
            <Row key={r.id} title={r.title} items={r.items} large={r.large} onOpen={setSelected} />
          ))}
        </div>
      </>
    )
  }

  return (
    <div className="app">
      <Navbar view={view} setView={setView} query={query} setQuery={setQuery} account={session.account} onLogout={logout} />
      <main>{content}</main>
      <footer className="footer">
        <Logo size={20} />
        <p>El contenido proviene de los repositorios que agrega el administrador.</p>
      </footer>
      {selected && (
        <DetailModal
          key={selected.id}
          item={selected}
          catalog={items}
          onClose={closeModal}
          onPlay={play}
          onOpen={setSelected}
          inList={myList.includes(selected.id)}
          toggleList={toggleList}
        />
      )}
    </div>
  )
}
