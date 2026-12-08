import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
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
import { loadTitle, sortEpisodes } from './lib/titles'
import { readProgress, saveProgress } from './lib/progress'
import { playNative } from './lib/nativePlayer'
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

function useProgress() {
  const [p, setP] = useState(readProgress)
  useEffect(() => {
    const on = () => setP(readProgress())
    window.addEventListener('ff-progress', on)
    return () => window.removeEventListener('ff-progress', on)
  }, [])
  return p
}

// Mezcla estable (misma semilla = mismo orden durante el día), para que la portada cambie sin saltar.
function shuffled(list, seed) {
  const a = [...list]
  let s = seed
  for (let i = a.length - 1; i > 0; i--) {
    s = (s * 9301 + 49297) % 233280
    const j = Math.floor((s / 233280) * (i + 1))
    ;[a[i], a[j]] = [a[j], a[i]]
  }
  return a
}
const SEED = Math.floor(Date.now() / 864e5)
const ROWS_STEP = 6

export default function App() {
  const [session, setSession] = useStoredState('ff-session', null) // { token, account: { name } }
  const [catalog, setCatalog] = useState(null) // { repos, items }
  const [loadError, setLoadError] = useState('')
  const [myList, setMyList] = useStoredState('ff-mylist', [])
  const [view, setView] = useState('home')
  const [query, setQuery] = useState('')
  const [category, setCategory] = useState(null) // { title, items }
  const [selected, setSelected] = useState(null)
  const [playing, setPlaying] = useState(null) // { item, episodes, index, startSec }
  const [starting, setStarting] = useState('')
  const [rowLimit, setRowLimit] = useState(ROWS_STEP)
  const progress = useProgress()
  const sentinel = useRef(null)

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
  useEffect(() => { window.scrollTo(0, 0); setRowLimit(ROWS_STEP) }, [view, query, category])

  // Atrás: cierra la categoría, limpia la búsqueda, vuelve a Inicio; desde Inicio sale de la app.
  useBack(
    () => (category ? setCategory(null) : query ? setQuery('') : setView('home')),
    !!session && !playing && !selected && (!!category || !!query || view !== 'home'),
  )

  // Con control remoto, el foco empieza en "Reproducir" de la portada.
  useEffect(() => {
    if (!catalog || playing || selected) return
    const t = setTimeout(() => {
      const a = document.activeElement
      if (!a || a === document.body || !document.body.contains(a)) focusEl(document.querySelector('.hero [data-autofocus]') || document.querySelector('.card'))
    }, 60)
    return () => clearTimeout(t)
  }, [catalog, view, category, playing, selected])

  const logout = async () => {
    try { await api('/api/logout', { method: 'POST', token }) } catch { /* ya no importa */ }
    setSession(null)
    setCatalog(null)
  }

  const items = useMemo(() => catalog?.items || [], [catalog])
  const byId = useMemo(() => new Map(items.map((t) => [t.id, t])), [items])
  const pick = useCallback((ids) => ids.map((id) => byId.get(id)).filter(Boolean), [byId])

  const toggleList = useCallback((id) => setMyList((l) => (l.includes(id) ? l.filter((x) => x !== id) : [id, ...l])), [setMyList])
  const inList = useCallback((id) => myList.includes(id), [myList])

  // Reproducir: en Android usa el reproductor nativo (compatible con MKV, AC3, HLS...); en el navegador, el web.
  const play = useCallback(async (base, episode = null) => {
    setStarting(base.id)
    try {
      const item = await loadTitle(base, token)
      const episodes = item.type === 'series' ? sortEpisodes(item.episodes) : []
      if (item.type === 'series' && !episodes.length) throw new Error('Esta serie no tiene episodios disponibles.')
      const prog = readProgress()[item.id]
      let index = 0, startSec = 0
      if (episodes.length) {
        const target = episode || (prog?.season ? { season: prog.season, episode: prog.episode } : null)
        if (target) index = Math.max(0, episodes.findIndex((e) => e.season === target.season && e.episode === target.episode))
        const ep = episodes[index]
        if (prog?.season === ep.season && prog?.episode === ep.episode) startSec = prog.pos || 0
      } else startSec = prog?.pos || 0
      setSelected(null)
      const res = await playNative(item, episodes, index, startSec)
      if (res) {
        const ep = episodes[res.index]
        saveProgress(item.id, {
          pos: res.positionMs / 1000, dur: res.durationMs / 1000, season: ep?.season, episode: ep?.episode,
          ended: res.ended, isLast: !episodes.length || res.index === episodes.length - 1,
        })
      } else {
        setPlaying({ item, episodes, index, startSec })
      }
    } catch (e) {
      alert(e.message || 'No se pudo reproducir.')
    } finally {
      setStarting('')
    }
  }, [token])

  const onWebProgress = useCallback(({ index, pos, dur, ended }) => {
    if (!playing) return
    const { item, episodes } = playing
    const ep = episodes[index]
    saveProgress(item.id, { pos, dur, season: ep?.season, episode: ep?.episode, ended, isLast: !episodes.length || index === episodes.length - 1 })
  }, [playing])
  const closePlayer = useCallback(() => setPlaying(null), [])
  const closeModal = useCallback(() => setSelected(null), [])

  // Filas del inicio (se calculan una vez por catálogo/vista; se dibujan de a poco).
  const home = useMemo(() => {
    const list = view === 'series' ? items.filter((t) => t.type === 'series')
      : view === 'movies' ? items.filter((t) => t.type === 'movie')
      : items
    const withArt = list.filter((t) => t.poster || t.backdrop)
    const featured = list.filter((t) => t.featured)
    const heroItems = (featured.length ? featured : shuffled(withArt.length ? withArt : list, SEED + view.length)).slice(0, 6)
    const byGenre = new Map()
    for (const t of list) for (const g of t.genres) { if (!byGenre.has(g)) byGenre.set(g, []); byGenre.get(g).push(t) }
    const genres = [...byGenre.entries()].filter(([, l]) => l.length >= 2 || byGenre.size < 12).sort((a, b) => b[1].length - a[1].length).map(([g]) => g)
    const rows = [
      { id: 'new', title: 'Agregados recientemente', items: [...list].reverse() },
      view === 'home' && { id: 'movies', title: 'Películas', items: shuffled(list.filter((t) => t.type === 'movie' && (t.poster || t.backdrop)), SEED + 1) },
      view === 'home' && { id: 'series', title: 'Series', items: shuffled(list.filter((t) => t.type === 'series' && (t.poster || t.backdrop)), SEED + 2) },
      ...(view === 'home' && catalog?.repos.length > 1
        ? catalog.repos.map((r) => ({ id: 'repo-' + r.id, title: r.name, items: list.filter((t) => t.repoId === r.id) }))
        : []),
      ...genres.map((g) => ({ id: 'g-' + g, title: g, items: byGenre.get(g) })),
      genres.length === 0 && { id: 'all', title: 'Todo el catálogo', items: list },
    ].filter((r) => r && r.items.length)
    return { list, heroItems, rows }
  }, [items, view, catalog])

  // Cargar más filas al bajar.
  useEffect(() => {
    const el = sentinel.current
    if (!el) return
    const io = new IntersectionObserver((e) => { if (e[0].isIntersecting) setRowLimit((l) => l + ROWS_STEP) }, { rootMargin: '900px' })
    io.observe(el)
    return () => io.disconnect()
  }, [home, rowLimit, category, query])

  if (!session) return <CodeLogin onLogin={setSession} />
  if (playing) {
    return (
      <Player
        key={playing.item.id}
        item={playing.item}
        episodes={playing.episodes}
        startIndex={playing.index}
        startSec={playing.startSec}
        onClose={closePlayer}
        onProgress={onWebProgress}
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
        <p>Cuando el administrador agregue películas o series desde el panel de control, van a aparecer acá.</p>
        <button className="btn btn--info" onClick={load}>Actualizar</button>
      </div>
    )
  } else if (q) {
    const results = items.filter((t) => t.title.toLowerCase().includes(q) || t.genres.some((g) => g.toLowerCase().includes(q)))
    content = <Grid title={`Resultados para "${query}"`} subtitle={`${results.length} título(s)`} items={results} onOpen={setSelected} empty="No encontramos títulos que coincidan con tu búsqueda." />
  } else if (category) {
    content = <Grid title={category.title} subtitle={`${category.items.length} título(s)`} items={category.items} onOpen={setSelected} empty="" />
  } else if (view === 'mylist') {
    content = <Grid title="Mi lista" items={pick(myList)} onOpen={setSelected} empty="Todavía no agregaste nada. Tocá + en cualquier título para guardarlo acá." />
  } else {
    const { list, heroItems, rows } = home
    const continueItems = view === 'home'
      ? Object.entries(progress).sort((a, b) => b[1].at - a[1].at).map(([id]) => byId.get(id)).filter(Boolean)
      : []
    const mine = view === 'home' ? pick(myList) : []
    content = list.length === 0 ? (
      <Grid title={view === 'series' ? 'Series' : 'Películas'} items={[]} empty="No hay títulos de este tipo todavía." />
    ) : (
      <>
        <Hero key={view} items={heroItems.length ? heroItems : list.slice(0, 1)} onPlay={play} onInfo={setSelected} inList={inList} toggleList={toggleList} />
        <div className="rows">
          {continueItems.length > 0 && <Row title={`Seguir viendo como ${session.account.name}`} items={continueItems} onOpen={setSelected} progress={progress} />}
          {mine.length > 0 && <Row title="Mi lista" items={mine} onOpen={setSelected} onAll={() => setView('mylist')} />}
          {rows.slice(0, rowLimit).map((r) => (
            <Row key={r.id} title={r.title} items={r.items} onOpen={setSelected} onAll={() => setCategory({ title: r.title, items: r.items })} />
          ))}
          {rowLimit < rows.length && <div ref={sentinel} className="rows__more"><div className="spinner" /></div>}
        </div>
      </>
    )
  }

  return (
    <div className="app">
      <Navbar view={view} setView={(v) => { setCategory(null); setView(v) }} query={query} setQuery={setQuery} account={session.account} onLogout={logout} />
      <main>{content}</main>
      {starting && <div className="starting"><div className="spinner" /></div>}
      {selected && (
        <DetailModal
          key={selected.id}
          item={selected}
          token={token}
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
