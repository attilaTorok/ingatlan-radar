<template>
  <div class="min-h-screen bg-slate-100">
    <!-- ── Top navigation ── -->
    <header class="bg-slate-800 shadow-lg sticky top-0 z-10">
      <div class="max-w-screen-2xl mx-auto px-6 py-3 flex items-center gap-6">
        <span class="text-white font-bold text-lg tracking-tight select-none">🏡 Ingatlan Radar</span>

        <nav class="flex gap-1">
          <RouterLink
            v-for="tab in tabs"
            :key="tab.to"
            :to="tab.to"
            class="px-4 py-1.5 rounded-full text-sm font-medium transition-all text-slate-300 hover:text-white hover:bg-slate-700"
            active-class="!bg-white !text-slate-800 shadow"
          >
            {{ tab.icon }} {{ tab.label }}
          </RouterLink>
        </nav>

        <!-- Global loading spinner -->
        <div class="ml-auto flex items-center gap-2" v-show="globalLoading">
          <div class="w-4 h-4 border-2 border-white/25 border-t-white rounded-full animate-spin" />
          <span class="text-white/60 text-xs">Betöltés…</span>
        </div>
      </div>

      <!-- Thin progress bar at the bottom of the header -->
      <div class="h-0.5 bg-slate-700 overflow-hidden">
        <div class="h-full bg-emerald-400 transition-all duration-300 ease-in-out"
             :class="globalLoading ? 'w-full opacity-100 animate-pulse' : 'w-0 opacity-0'" />
      </div>
    </header>

    <!-- ── Page content ── -->
    <main class="max-w-screen-2xl mx-auto px-6 py-8">
      <RouterView />
    </main>

    <!-- ── Global toast container ── -->
    <ToastContainer />
  </div>
</template>

<script setup>
import ToastContainer from './components/ToastContainer.vue'
import { globalLoading } from './api/index.js'

const tabs = [
  { to: '/ingatlanok',     icon: '🏠', label: 'Ingatlanok'     },
  { to: '/megtakaritasok', icon: '💰', label: 'Megtakarítások' },
  { to: '/hitel',          icon: '🏦', label: 'Hiteltervező'   },
  { to: '/portfolio',      icon: '📊', label: 'Portfolio'       },
  { to: '/hirek',          icon: '📰', label: 'Hírek'           },
  { to: '/admin',          icon: '⚙️', label: 'Admin'           },
]
</script>
