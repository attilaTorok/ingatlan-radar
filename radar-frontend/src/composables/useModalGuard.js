/**
 * Guards a modal close action against accidental dismissal.
 *
 * If `isDirty` is true the user is shown a native confirm dialog.
 * Clicking "OK" proceeds with closing; "Mégse" keeps the modal open.
 *
 * @param {boolean | (() => boolean)} isDirty  Whether the form has been touched.
 * @param {() => void}                closeFn  The function that actually closes the modal.
 *
 * @example
 * // In template: @click.self="guardedClose(isFormDirty, () => modal.open = false)"
 */
export function guardedClose(isDirty, closeFn) {
  const dirty = typeof isDirty === 'function' ? isDirty() : isDirty
  if (!dirty || window.confirm('Biztosan bezárja?\nA beírt adatok elvesznek.')) {
    closeFn()
  }
}

