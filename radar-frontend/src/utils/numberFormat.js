/**
 * Format a number with spaces as thousands separators.
 * e.g. 14000000 → "14 000 000"
 */
export function formatNum(val) {
  if (val == null || val === '') return ''
  const n = Math.round(Number(val))
  if (isNaN(n)) return ''
  return n.toString().replace(/\B(?=(\d{3})+(?!\d))/g, '\u00a0') // narrow no-break space
}

/**
 * Parse a formatted number string back to a number.
 * Strips all whitespace before parsing.
 */
export function parseNum(str) {
  if (str == null || str === '') return null
  const cleaned = String(str).replace(/[\s\u00a0\u202f]/g, '')
  const n = parseInt(cleaned, 10)
  return isNaN(n) ? null : n
}

