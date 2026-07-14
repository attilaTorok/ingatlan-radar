<template>
  <Teleport to="body">
    <div
      class="fixed top-4 right-4 z-[9999] flex flex-col gap-2 pointer-events-none"
      style="width: 340px; max-width: calc(100vw - 2rem)"
    >
      <TransitionGroup name="toast" tag="div" class="flex flex-col gap-2">
        <div
          v-for="t in toasts"
          :key="t.id"
          @click="dismiss(t.id)"
          class="pointer-events-auto flex items-start gap-3 rounded-xl shadow-xl
                 px-4 py-3 text-sm font-medium cursor-pointer select-none"
          :class="CLASSES[t.type] ?? CLASSES.info"
          role="alert"
        >
          <span class="text-base leading-none shrink-0 mt-0.5">{{ ICONS[t.type] ?? ICONS.info }}</span>
          <span class="flex-1 leading-snug break-words">{{ t.message }}</span>
          <span class="text-xs opacity-50 shrink-0 mt-0.5 hover:opacity-100 transition-opacity">✕</span>
        </div>
      </TransitionGroup>
    </div>
  </Teleport>
</template>

<script setup>
import { useToast } from '../composables/useToast.js'

const { toasts, dismiss } = useToast()

const CLASSES = {
  success: 'bg-emerald-600 text-white',
  error:   'bg-red-600    text-white',
  warning: 'bg-amber-500  text-white',
  info:    'bg-slate-700  text-white',
}

const ICONS = {
  success: '✅',
  error:   '❌',
  warning: '⚠️',
  info:    'ℹ️',
}
</script>

<style scoped>
.toast-enter-active {
  transition: all 0.3s cubic-bezier(0.34, 1.56, 0.64, 1);
}
.toast-leave-active {
  transition: all 0.25s cubic-bezier(0.4, 0, 1, 1);
  position: absolute;
  width: 100%;
}
.toast-move {
  transition: transform 0.3s ease;
}
.toast-enter-from,
.toast-leave-to {
  opacity: 0;
  transform: translateX(110%);
}
</style>

