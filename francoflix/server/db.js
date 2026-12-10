// Base de datos simple en un archivo JSON (sin dependencias nativas).
import fs from 'node:fs'
import path from 'node:path'

export const DATA_DIR = process.env.DATA_DIR || path.join(import.meta.dirname, 'data')
const FILE = path.join(DATA_DIR, 'db.json')

const empty = () => ({ admin: null, adminSessions: [], accounts: [], sessions: [], repos: [] })

let state
export function load() {
  fs.mkdirSync(DATA_DIR, { recursive: true })
  try {
    state = { ...empty(), ...JSON.parse(fs.readFileSync(FILE, 'utf8')) }
  } catch {
    state = empty()
  }
  return state
}

export function db() {
  return state ?? load()
}

export function save() {
  const tmp = FILE + '.tmp'
  fs.writeFileSync(tmp, JSON.stringify(state, null, 2))
  fs.renameSync(tmp, FILE)
}
