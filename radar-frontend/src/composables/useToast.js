import { ref } from 'vue'

// ── Singleton state shared across all components ───────────────────────────────
const toasts = ref([])
let _id = 1

/**
 * Global toast notification composable.
 *
 * State is module-level so any component (and the Axios interceptor) can
 * trigger a toast without injecting anything.
 *
 * @example
 *   const { success, error, warning } = useToast()
 *   success('Saved!')
 *   error('Something went wrong.')
 */
export function useToast() {
  /**
   * Add a toast.
   * @param {string} message  Text to display.
   * @param {'info'|'success'|'error'|'warning'} type
   * @param {number} duration  Auto-dismiss after this many ms; 0 = permanent.
   */
  function add(message, type = 'info', duration = 4500) {
    const id = _id++
    toasts.value.push({ id, message, type })
    if (duration > 0) setTimeout(() => dismiss(id), duration)
    return id
  }

  function dismiss(id) {
    const i = toasts.value.findIndex(t => t.id === id)
    if (i !== -1) toasts.value.splice(i, 1)
  }

  return {
    toasts,
    toast:   (msg, d) => add(msg, 'info',    d),
    success: (msg, d) => add(msg, 'success', d),
    error:   (msg, d) => add(msg, 'error',   d ?? 6000),
    warning: (msg, d) => add(msg, 'warning', d ?? 5000),
    dismiss,
  }
}

