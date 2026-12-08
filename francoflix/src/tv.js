// Soporte para control remoto (Android TV, Google TV, Fire TV) y teclado:
// - Las flechas mueven el foco al elemento más cercano en esa dirección.
// - OK/Enter activa el elemento (es un <button>, así que funciona solo).
// - Atrás/Escape cierra lo que esté abierto (pila de "useBack").
import { useEffect, useRef } from 'react'
import { Capacitor } from '@capacitor/core'
import { App as NativeApp } from '@capacitor/app'

const FOCUSABLE = 'button:not([disabled]), a[href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'
const DIRS = { ArrowUp: 'up', ArrowDown: 'down', ArrowLeft: 'left', ArrowRight: 'right' }

export const isTV = /Android TV|GoogleTV|Google TV|AFT[A-Z]|BRAVIA|SmartTV|SMART-TV|Leanback|\bTV\b/i.test(navigator.userAgent)
export const isNative = Capacitor.isNativePlatform()

// ---------- pila de "Atrás" ----------
const backStack = []
export function useBack(handler, enabled = true) {
  const ref = useRef(handler)
  useEffect(() => { ref.current = handler })
  useEffect(() => {
    if (!enabled) return
    const h = () => ref.current()
    backStack.push(h)
    return () => {
      const i = backStack.lastIndexOf(h)
      if (i >= 0) backStack.splice(i, 1)
    }
  }, [enabled])
}
function goBack() {
  const h = backStack[backStack.length - 1]
  if (h) { h(); return true }
  if (isNative) NativeApp.exitApp()
  return false
}

// ---------- navegación espacial ----------
const isText = (el) =>
  el && ((el.tagName === 'INPUT' && !['button', 'checkbox', 'radio', 'range'].includes(el.type)) || el.tagName === 'TEXTAREA')

function visible(el) {
  const r = el.getBoundingClientRect()
  if (r.width === 0 || r.height === 0) return false
  const s = getComputedStyle(el)
  return s.visibility !== 'hidden' && s.display !== 'none' && !el.closest('[inert],[aria-hidden="true"]')
}

// La "capa" activa: si hay reproductor o ventana abierta, el foco no sale de ahí.
function layers() {
  const all = document.querySelectorAll('[data-focus-layer]')
  return all.length ? all[all.length - 1] : document.body
}

function candidates(root) {
  return [...root.querySelectorAll(FOCUSABLE)].filter(visible)
}

function score(from, to, dir) {
  const ax = (from.left + from.right) / 2, ay = (from.top + from.bottom) / 2
  const bx = (to.left + to.right) / 2, by = (to.top + to.bottom) / 2
  let primary, orth, overlap
  if (dir === 'right' || dir === 'left') {
    primary = dir === 'right' ? to.left - from.right : from.left - to.right
    if ((dir === 'right' ? bx <= ax + 1 : bx >= ax - 1)) return Infinity
    overlap = Math.min(from.bottom, to.bottom) - Math.max(from.top, to.top)
    orth = Math.abs(by - ay)
  } else {
    primary = dir === 'down' ? to.top - from.bottom : from.top - to.bottom
    if ((dir === 'down' ? by <= ay + 1 : by >= ay - 1)) return Infinity
    overlap = Math.min(from.right, to.right) - Math.max(from.left, to.left)
    orth = Math.abs(bx - ax)
  }
  primary = Math.max(primary, 0)
  // Preferimos elementos alineados (que se superponen en el otro eje).
  return primary + (overlap > 0 ? orth * 0.3 : orth * 2 + 200)
}

export function focusEl(el) {
  if (!el) return
  el.focus({ preventScroll: true })
  el.scrollIntoView({ block: 'nearest', inline: 'nearest', behavior: 'smooth' })
  // Que la fila entera quede a la vista (título incluido).
  const row = el.closest('.row')
  if (row) row.scrollIntoView({ block: el.closest('.modal') ? 'nearest' : 'center', behavior: 'smooth' })
  else if (el.closest('.hero')) window.scrollTo({ top: 0, behavior: 'smooth' })
}

export function moveFocus(dir) {
  const root = layers()
  const cur = document.activeElement
  const list = candidates(root)
  if (!cur || cur === document.body || !root.contains(cur)) {
    focusEl(root.querySelector('[data-autofocus]') || list[0])
    return
  }
  const from = cur.getBoundingClientRect()
  let best = null, bestScore = Infinity
  for (const el of list) {
    if (el === cur) continue
    const s = score(from, el.getBoundingClientRect(), dir)
    if (s < bestScore) { bestScore = s; best = el }
  }
  if (best) focusEl(best)
}

let installed = false
export function installRemoteControl() {
  if (installed) return
  installed = true
  if (isTV) document.documentElement.classList.add('tv')

  window.addEventListener('keydown', (e) => {
    const el = document.activeElement
    // Modo teclado/control: muestra los indicadores de foco.
    if (DIRS[e.key] || e.key === 'Enter') document.documentElement.classList.add('kbd')

    if (e.key === 'Escape' || e.key === 'GoBack' || e.key === 'BrowserBack' || (e.key === 'Backspace' && !isText(el))) {
      e.preventDefault()
      goBack()
      return
    }
    const dir = DIRS[e.key]
    if (!dir || e.defaultPrevented) return
    if (el?.tagName === 'SELECT') return // el selector maneja sus flechas
    if (isText(el) && (dir === 'left' || dir === 'right') && el.value) return // mover el cursor del texto
    if (el?.closest('[data-own-arrows]')) return // p. ej. el reproductor
    e.preventDefault()
    moveFocus(dir)
  })
  window.addEventListener('pointerdown', () => document.documentElement.classList.remove('kbd'))

  if (isNative) Promise.resolve(NativeApp.addListener('backButton', () => goBack())).catch(() => {})
}

