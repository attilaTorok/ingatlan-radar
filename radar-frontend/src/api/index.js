import axios from 'axios'

// All requests go to /api/* – Vite proxies them to http://localhost:8080 in dev.
const api = axios.create({ baseURL: '/api' })

export const propertyApi = {
  getActive:      ()             => api.get('/properties'),
  getHighlighted: ()             => api.get('/properties/highlighted'),
  getDiscarded:   ()             => api.get('/properties/discarded'),
  getCounts:      ()             => api.get('/properties/counts'),
  setStatus:      (id, status)   => api.patch(`/properties/${id}/status`, null, { params: { status } }),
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
}

export const portfolioApi = {
  calculate: (req) => api.post('/portfolio/calculate', req),
}
