<template>
  <div>
    <!-- Filter bar -->
    <div class="flex items-center gap-3 mb-6">
      <button
        v-for="f in filters"
        :key="f.key"
        @click="activeFilter = f.key"
        :class="activeFilter === f.key
          ? 'bg-slate-800 text-white shadow'
          : 'bg-white text-slate-600 hover:bg-slate-50 border border-slate-200'"
        class="px-4 py-1.5 rounded-full text-sm font-medium transition-all"
      >
        {{ f.label }}
        <span class="ml-1.5 text-xs font-bold opacity-70">{{ counts[f.key] ?? '…' }}</span>
      </button>
      <span v-if="counts.discarded" class="ml-auto text-xs text-slate-400">
        {{ counts.discarded }} discarded
      </span>
    </div>

    <!-- Loading / empty -->
    <p v-if="loading" class="text-slate-400 text-center py-20">Loading…</p>
    <p v-else-if="!listings.length" class="text-slate-400 text-center py-20">No listings found.</p>

    <!-- Card grid -->
    <div v-else class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 2xl:grid-cols-5 gap-5">
      <article
        v-for="l in listings"
        :key="l.id"
        :class="l.status === 'HIGHLIGHTED' ? 'ring-2 ring-amber-400' : ''"
        class="bg-white rounded-2xl shadow-md overflow-hidden flex flex-col hover:-translate-y-0.5 transition-transform"
      >
        <!-- Thumbnail -->
        <div class="relative h-44 bg-slate-200 flex-shrink-0">
          <img v-if="l.imageUrl" :src="l.imageUrl" :alt="l.location"
               class="w-full h-full object-cover"
               @error="e => e.target.style.display='none'" />
          <span v-if="l.status === 'HIGHLIGHTED'"
                class="absolute top-2 right-2 bg-amber-400 text-amber-900 text-xs font-bold px-2 py-0.5 rounded-full">
            ⭐ Highlighted
          </span>
          <span v-if="l.priceChangeCount > 0"
                class="absolute top-2 left-2 bg-blue-600 text-white text-xs font-semibold px-2 py-0.5 rounded-full">
            📊 {{ l.priceChangeCount }}× change
          </span>
        </div>

        <!-- Body -->
        <div class="p-4 flex flex-col flex-1 gap-3">
          <div>
            <p class="text-lg font-extrabold text-emerald-700">{{ l.latestPrice || '–' }}</p>
            <p v-if="l.originalPrice" class="text-xs text-slate-400 line-through">was: {{ l.originalPrice }}</p>
          </div>
          <ul class="space-y-1 text-sm text-slate-600 flex-1">
            <li v-if="l.location">📍 {{ l.location }}</li>
            <li v-if="l.size">📐 {{ l.size }}</li>
            <li class="text-xs text-slate-400">📅 {{ l.discoveredAt?.slice(0, 10) }}</li>
          </ul>
          <a v-if="l.url" :href="l.url" target="_blank" rel="noopener"
             class="text-xs text-blue-500 hover:underline font-medium">
            View on ingatlan.com →
          </a>

          <!-- Actions -->
          <div class="flex gap-2 pt-3 border-t border-slate-100">
            <button v-if="l.status !== 'HIGHLIGHTED'" @click="setStatus(l, 'HIGHLIGHTED')"
                    class="flex-1 text-xs py-1.5 rounded-lg bg-amber-50 text-amber-700 hover:bg-amber-100 border border-amber-200 font-semibold">
              ⭐ Highlight
            </button>
            <button v-else @click="setStatus(l, null)"
                    class="flex-1 text-xs py-1.5 rounded-lg bg-slate-100 text-slate-600 hover:bg-slate-200 border border-slate-200 font-semibold">
              ✦ Unstar
            </button>
            <button @click="setStatus(l, 'DISCARDED')"
                    class="flex-1 text-xs py-1.5 rounded-lg bg-red-50 text-red-600 hover:bg-red-100 border border-red-200 font-semibold">
              ✕ Discard
            </button>
          </div>
        </div>
      </article>
    </div>
  </div>
</template>

<script setup>
import { ref, watch, onMounted } from 'vue'
import { propertyApi } from '../api/index.js'

const activeFilter = ref('active')
const listings     = ref([])
const counts       = ref({})
const loading      = ref(false)

const filters = [
  { key: 'active',      label: '🏠 Active'      },
  { key: 'highlighted', label: '⭐ Highlighted'  },
]

async function loadListings() {
  loading.value = true
  try {
    const res = activeFilter.value === 'highlighted'
      ? await propertyApi.getHighlighted()
      : await propertyApi.getActive()
    listings.value = res.data.data
  } finally {
    loading.value = false
  }
}

async function loadCounts() {
  const res = await propertyApi.getCounts()
  counts.value = res.data.data
}

async function setStatus(listing, status) {
  try {
    await propertyApi.setStatus(listing.id, status)
    await Promise.all([loadListings(), loadCounts()])
  } catch (e) {
    const msg = e?.response?.data?.message || e?.message || 'Ismeretlen hiba'
    alert(`Státusz módosítása sikertelen: ${msg}`)
  }
}

watch(activeFilter, loadListings)
onMounted(() => { loadListings(); loadCounts() })
</script>

