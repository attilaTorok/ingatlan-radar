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
      </div>
    </header>

    <!-- ── Page content ── -->
    <main class="max-w-screen-2xl mx-auto px-6 py-8">
      <RouterView />
    </main>
  </div>
</template>

<script setup>
const tabs = [
  { to: '/ingatlanok',     icon: '🏠', label: 'Ingatlanok'     },
  { to: '/megtakaritasok', icon: '💰', label: 'Megtakarítások' },
  { to: '/hitel',          icon: '🏦', label: 'Hiteltervező'   },
  { to: '/portfolio',      icon: '📊', label: 'Portfolio'       },
]
</script>
