import axios from 'axios'

// All requests go to /api/* – Vite proxies them to http://localhost:8080 in dev.
// In production, point this to your actual backend host.
const api = axios.create({ baseURL: '/api' })

export const propertyApi = {
  getActive:      ()             => api.get('/properties'),
  getHighlighted: ()             => api.get('/properties/highlighted'),
  getCounts:      ()             => api.get('/properties/counts'),
  setStatus:      (id, status)   => api.patch(`/properties/${id}/status`, null, { params: { status } }),
}

export const financeApi = {
  getAll:     ()              => api.get('/finance/snapshots'),
  save:       (snapshot)      => api.post('/finance/snapshots', snapshot),
  remove:     (id)            => api.delete(`/finance/snapshots/${id}`),
  projection: (months = 12)   => api.get('/finance/projection', { params: { months } }),
}

export const savingsApi = {
  getAll:         ()       => api.get('/savings/bonds'),
  save:           (bond)   => api.post('/savings/bonds', bond),
  remove:         (id)     => api.delete(`/savings/bonds/${id}`),
  portfolioValue: (date)   => api.get('/savings/portfolio-value', { params: { date } }),
}

export const loanApi = {
  getAll:    ()           => api.get('/loan/scenarios'),
  save:      (scenario)   => api.post('/loan/scenarios', scenario),
  remove:    (id)         => api.delete(`/loan/scenarios/${id}`),
  calculate: (scenario)   => api.post('/loan/calculate', scenario),
}

