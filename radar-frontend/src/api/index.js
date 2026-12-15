import axios from 'axios'
import { ref } from 'vue'
import { useToast } from '../composables/useToast.js'

const { error: toastError } = useToast()

// All requests go to /api/* – Vite proxies them to http://localhost:8080 in dev.
const api = axios.create({ baseURL: '/api' })

// ── Global loading state ──────────────────────────────────────────────────────
// Counts in-flight requests; drives the loading bar in App.vue.
export const globalLoading = ref(false)
let _pending = 0

// ── Request interceptor: increment pending counter ────────────────────────────
// Requests sent with `{ silent: true }` (e.g. background polling) don't drive the loading bar.
api.interceptors.request.use(
  config => {
    if (config.silent) return config
    _pending++
    globalLoading.value = true
    return config
  },
  err => {
    _pending = Math.max(0, _pending - 1)
    if (!_pending) globalLoading.value = false
    return Promise.reject(err)
  }
)

// ── Response interceptor: decrement counter + toast on every error ────────────
api.interceptors.response.use(
  response => {
    if (response.config.silent) return response
    _pending = Math.max(0, _pending - 1)
    if (!_pending) globalLoading.value = false
    return response
  },
  err => {
    if (!err.config?.silent) {
      _pending = Math.max(0, _pending - 1)
      if (!_pending) globalLoading.value = false
    }

    // Build a user-friendly Hungarian message
    const res = err.response
    let msg

    if (!res) {
      // Network / CORS / server completely down
      msg = 'Kapcsolati hiba – a szerver nem érhető el. Ellenőrizze, hogy a backend fut-e.'
    } else {
      const serverMsg = res.data?.message || res.data?.error || null
      switch (res.status) {
        case 400: msg = serverMsg || 'Érvénytelen kérés (400).'; break
        case 401: msg = 'Bejelentkezés szükséges (401).'; break
        case 403: msg = 'Hozzáférés megtagadva (403).'; break
        case 404: msg = serverMsg || 'A kért erőforrás nem található (404).'; break
        case 409: msg = serverMsg || 'Ütköző adat (409).'; break
        case 422: msg = serverMsg || 'Érvényesítési hiba (422).'; break
        case 500: msg = 'Szerverhiba (500) – kérjük próbálja újra.'; break
        case 503: msg = 'A szerver jelenleg nem elérhető (503).'; break
        default:  msg = serverMsg || `Váratlan hiba (${res.status}).`
      }
    }

    toastError(msg)
    return Promise.reject(err)
  }
)

// ── API methods ───────────────────────────────────────────────────────────────

export const propertyApi = {
  getActive:       ()             => api.get('/properties'),
  getHighlighted:  ()             => api.get('/properties/highlighted'),
  getDiscarded:    ()             => api.get('/properties/discarded'),
  getCounts:       ()             => api.get('/properties/counts'),
  getSettlements:  ()             => api.get('/properties/settlements'),
  setStatus:       (id, status)   => api.patch(`/properties/${id}/status`, null, { params: { status } }),
  saveNotes:       (id, notes)    => api.patch(`/properties/${id}/notes`, { notes: notes ?? null }),
}

export const savingsApi = {
  getProfile:  ()        => api.get('/savings/profile'),
  saveProfile: (profile) => api.put('/savings/profile', profile),
  project:     (req)     => api.post('/savings/projection', req),
  getBonds:    (date)    => api.get('/savings/bonds', { params: date ? { date } : {} }),
  saveBond:    (bond)    => api.post('/savings/bonds', bond),
  removeBond:  (id)      => api.delete(`/savings/bonds/${id}`),
}

export const loanApi = {
  getTypes:  ()         => api.get('/loan/types'),
  calculate: (scenario) => api.post('/loan/calculate', scenario),
  defaults:  ()         => api.get('/loan/defaults'),
  recommend: (req)      => api.post('/loan/recommend', req),
  rentVsBuy: (req)      => api.post('/loan/rent-vs-buy', req),
}

export const portfolioApi = {
  calculate: (req) => api.post('/portfolio/calculate', req),
}

export const scraperApi = {
  getConfig:    ()        => api.get('/scraper/config'),
  saveConfig:   (changes) => api.put('/scraper/config', changes),
  getStatus:    (since)   => api.get('/scraper/status', { params: { since }, silent: true }),
  run:          ()        => api.post('/scraper/run'),
  stop:         ()        => api.post('/scraper/stop'),
  importNow:    ()        => api.post('/scraper/import'),
}

export const newsApi = {
  getLatest:  ()  => api.get('/news'),
  getSources: ()  => api.get('/news/sources'),
  fetch:      ()  => api.post('/news/fetch'),
}

