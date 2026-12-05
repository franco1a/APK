import { useCallback, useEffect, useMemo, useState } from 'react'
import ProfileGate from './components/ProfileGate'
import Navbar from './components/Navbar'
import Hero from './components/Hero'
import Row from './components/Row'
import Grid from './components/Grid'
import DetailModal from './components/DetailModal'
import Player from './components/Player'
import Logo from './components/Logo'
import { titles, rows, getTitle } from './data'
import './App.css'

const isSeries = (t) => t.duration.includes('temporada')

function useStoredState(key, initial) {
  const [value, setValue] = useState(() => {
    try { return JSON.parse(localStorage.getItem(key)) ?? initial } catch { return initial }
  })
  useEffect(() => { localStorage.setItem(key, JSON.stringify(value)) }, [key, value])
  return [value, setValue]
}

export default function App() {
  const [profile, setProfile] = useStoredState('ff-profile', null)
  const [lists, setLists] = useStoredState('ff-lists', {})
  const [view, setView] = useState('home')
  const [query, setQuery] = useState('')
  const [selected, setSelected] = useState(null)
  const [playing, setPlaying] = useState(null)
  const [recent, setRecent] = useStoredState('ff-recent', {})

  const myList = useMemo(() => (profile && lists[profile.id]) || [], [lists, profile])
  const toggleList = (id) =>
    setLists((l) => {
      const cur = l[profile.id] || []
      return { ...l, [profile.id]: cur.includes(id) ? cur.filter((x) => x !== id) : [id, ...cur] }
    })

  // Los perfiles infantiles sólo ven contenido ATP.
  const catalog = useMemo(() => (profile?.kids ? titles.filter((t) => t.age === 'ATP') : titles), [profile])
  const allowed = useCallback((list) => list.filter((t) => t && catalog.includes(t)), [catalog])

  const play = (item) => {
    setSelected(null)
    setPlaying(item)
    setRecent((r) => {
      const cur = (r[profile.id] || []).filter((x) => x !== item.id)
      return { ...r, [profile.id]: [item.id, ...cur].slice(0, 10) }
    })
  }
  const closePlayer = useCallback(() => setPlaying(null), [])
  const closeModal = useCallback(() => setSelected(null), [])

  useEffect(() => { window.scrollTo(0, 0) }, [view, query])

  if (!profile) return <ProfileGate onSelect={setProfile} />
  if (playing) return <Player item={playing} onClose={closePlayer} />

  const q = query.trim().toLowerCase()
  const results = q
    ? catalog.filter((t) => t.title.toLowerCase().includes(q) || t.genres.some((g) => g.toLowerCase().includes(q)))
    : []

  const continueWatching = allowed((recent[profile.id] || []).map(getTitle))
  const homeRows = [
    continueWatching.length && { id: 'continue', title: `Seguir viendo como ${profile.name}`, items: continueWatching },
    myList.length && { id: 'mine', title: 'Mi lista', items: allowed(myList.map(getTitle)) },
    { id: 'top', title: 'Top 10 en FrancoFlix hoy', items: [...catalog].sort((a, b) => b.match - a.match).slice(0, 10), ranked: true },
    ...rows.map((r) => ({ ...r, items: allowed(r.items.map(getTitle)) })),
  ].filter(Boolean)

  const heroItems = catalog.filter((t) => t.featured).length ? catalog.filter((t) => t.featured) : catalog.slice(0, 3)

  let content
  if (q) {
    content = <Grid title={`Resultados para "${query}"`} items={results} onOpen={setSelected} empty="No encontramos títulos que coincidan con tu búsqueda." />
  } else if (view === 'mylist') {
    content = <Grid title="Mi lista" items={allowed(myList.map(getTitle))} onOpen={setSelected} empty="Todavía no agregaste nada. Tocá + en cualquier título para guardarlo acá." />
  } else if (view === 'series' || view === 'movies' || view === 'originals') {
    const filter = { series: isSeries, movies: (t) => !isSeries(t), originals: (t) => t.original }[view]
    const label = { series: 'Series', movies: 'Películas', originals: 'Originales FrancoFlix' }[view]
    const list = catalog.filter(filter)
    const genres = [...new Set(list.flatMap((t) => t.genres))]
    content = (
      <>
        <Hero key={view} items={list.slice(0, 3)} onPlay={play} onInfo={setSelected} />
        <div className="rows">
          <Row title={label} items={list} onOpen={setSelected} large />
          {genres.map((g) => (
            <Row key={g} title={g} items={list.filter((t) => t.genres.includes(g))} onOpen={setSelected} />
          ))}
        </div>
      </>
    )
  } else {
    content = (
      <>
        <Hero key={profile.id} items={heroItems} onPlay={play} onInfo={setSelected} />
        <div className="rows">
          {homeRows.map((r) => (
            <Row key={r.id} title={r.title} items={r.items} large={r.large} ranked={r.ranked} onOpen={setSelected} />
          ))}
        </div>
      </>
    )
  }

  return (
    <div className="app">
      <Navbar
        view={view}
        setView={setView}
        query={query}
        setQuery={setQuery}
        profile={profile}
        onSwitchProfile={() => { setProfile(null); setView('home'); setQuery('') }}
      />
      <main>{content}</main>
      <footer className="footer">
        <Logo size={20} />
        <p>Proyecto de demostración. Videos: películas abiertas de Blender Foundation (CC BY) y clips de muestra públicos.</p>
      </footer>
      {selected && (
        <DetailModal
          item={selected}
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
