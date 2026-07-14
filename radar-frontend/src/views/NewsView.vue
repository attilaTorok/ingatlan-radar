<template>
  <div class="space-y-6">
    <div class="flex flex-wrap items-end justify-between gap-4">
      <div>
        <h2 class="text-xl font-bold text-slate-700">📰 Ingatlan hírek</h2>
        <p class="text-sm text-slate-400 mt-1">
          Magyar ingatlanpiaci és gazdasági hírek RSS-ből — automatikusan frissítve indulásnál.
        </p>
      </div>
      <div class="flex items-center gap-3">
        <!-- Source filter -->
        <select v-model="activeSource"
                class="text-sm border border-slate-200 rounded-lg px-3 py-1.5 bg-white text-slate-600
                       focus:outline-none focus:ring-2 focus:ring-slate-400">
          <option value="">Összes forrás</option>
          <option v-for="s in sources" :key="s.key" :value="s.key">{{ s.name }}</option>
        </select>
        <!-- Manual refresh -->
        <button @click="refresh" :disabled="refreshing"
                class="px-4 py-1.5 bg-slate-800 text-white text-sm rounded-lg hover:bg-slate-700
                       disabled:opacity-50 font-semibold transition-colors">
          {{ refreshing ? '⏳ Frissítés…' : '↻ Frissítés' }}
        </button>
      </div>
    </div>

    <!-- Sources status strip -->
    <div v-if="sources.length" class="flex flex-wrap gap-2">
      <div v-for="s in sources" :key="s.key"
           class="flex items-center gap-1.5 text-xs text-slate-500 bg-white rounded-full px-3 py-1 shadow-sm border border-slate-100">
        <span class="w-1.5 h-1.5 rounded-full shrink-0"
              :class="s.lastCheckedAt ? 'bg-emerald-400' : 'bg-slate-300'"/>
        <span class="font-medium">{{ s.name }}</span>
        <span class="text-slate-300">·</span>
        <span>{{ s.lastCheckedAt ? fmtDate(s.lastCheckedAt) : 'Még nem ellenőrizve' }}</span>
      </div>
    </div>

    <!-- Loading -->
    <p v-if="loading" class="text-slate-400 text-center py-20">Betöltés…</p>

    <!-- Empty -->
    <div v-else-if="!filteredArticles.length"
         class="bg-white rounded-2xl shadow p-12 text-center text-slate-400">
      <p class="text-4xl mb-3">📭</p>
      <p class="font-medium">Még nincsenek hírek.</p>
      <p class="text-sm mt-1">Kattintson a "Frissítés" gombra az RSS-feedek letöltéséhez.</p>
    </div>

    <!-- Article grid -->
    <div v-else class="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-4">
      <a v-for="a in filteredArticles" :key="a.id"
         :href="a.url" target="_blank" rel="noopener noreferrer"
         class="bg-white rounded-2xl shadow p-5 flex flex-col gap-3 hover:shadow-md hover:-translate-y-0.5
                transition-all group">

        <!-- Source + date -->
        <div class="flex items-center justify-between gap-2">
          <span class="text-xs font-semibold text-indigo-600 bg-indigo-50 rounded-full px-2.5 py-0.5 truncate">
            {{ a.sourceName }}
          </span>
          <span class="text-xs text-slate-400 shrink-0">{{ fmtDate(a.publishedAt ?? a.fetchedAt) }}</span>
        </div>

        <!-- Title -->
        <h3 class="font-semibold text-slate-800 leading-snug group-hover:text-indigo-700 transition-colors line-clamp-3">
          {{ a.title }}
        </h3>

        <!-- Description -->
        <p v-if="a.description" class="text-xs text-slate-500 leading-relaxed line-clamp-3 flex-1">
          {{ a.description }}
        </p>

        <!-- Read link -->
        <p class="text-xs text-indigo-500 font-medium group-hover:text-indigo-700 mt-auto">
          Cikk olvasása →
        </p>
      </a>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { newsApi } from '../api/index.js'
import { useToast } from '../composables/useToast.js'

const { success: toastSuccess } = useToast()

const articles     = ref([])
const sources      = ref([])
const loading      = ref(false)
const refreshing   = ref(false)
const activeSource = ref('')

const filteredArticles = computed(() =>
  activeSource.value
    ? articles.value.filter(a => a.sourceKey === activeSource.value)
    : articles.value
)

async function loadArticles() {
  loading.value = true
  try {
    const [artRes, srcRes] = await Promise.all([newsApi.getLatest(), newsApi.getSources()])
    articles.value = artRes.data.data ?? []
    sources.value  = (srcRes.data.data ?? []).filter(s => s.enabled)
  } finally {
    loading.value = false
  }
}

async function refresh() {
  refreshing.value = true
  try {
    const res = await newsApi.fetch()
    const n   = res.data.data?.newArticles ?? 0
    toastSuccess(n > 0 ? `✅ ${n} új cikk importálva.` : 'Nincs új cikk – minden naprakész.')
    await loadArticles()
  } finally {
    refreshing.value = false
  }
}

/** Format ISO datetime string to "júl. 14." or "2026. júl. 14." style. */
function fmtDate(iso) {
  if (!iso) return '–'
  try {
    return new Date(iso).toLocaleDateString('hu-HU', {
      year: 'numeric', month: 'short', day: 'numeric',
    })
  } catch { return iso }
}

onMounted(loadArticles)
</script>

<style scoped>
.line-clamp-3 {
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
</style>

