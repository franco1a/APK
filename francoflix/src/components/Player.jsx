import { useEffect, useRef } from 'react'

export default function Player({ item, onClose }) {
  const ref = useRef(null)
  const key = 'ff-progress-' + item.id

  useEffect(() => {
    const v = ref.current
    const saved = Number(localStorage.getItem(key) || 0)
    const onMeta = () => { if (saved && saved < v.duration - 5) v.currentTime = saved }
    const onTime = () => localStorage.setItem(key, String(Math.floor(v.currentTime)))
    const onKey = (e) => e.key === 'Escape' && onClose()
    v.addEventListener('loadedmetadata', onMeta)
    v.addEventListener('timeupdate', onTime)
    window.addEventListener('keydown', onKey)
    return () => {
      v.removeEventListener('loadedmetadata', onMeta)
      v.removeEventListener('timeupdate', onTime)
      window.removeEventListener('keydown', onKey)
    }
  }, [key, onClose])

  return (
    <div className="player">
      <button className="player__back" onClick={onClose}>← Volver</button>
      <p className="player__title">{item.title}</p>
      <video ref={ref} src={item.video} controls autoPlay playsInline />
    </div>
  )
}
