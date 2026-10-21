<template>
  <div class="space-y-6">
    <div>
      <h2 class="text-xl font-bold text-slate-700">⚙️ Admin – Scraper</h2>
      <p class="text-sm text-slate-400 mt-1">
        Scraper beállításai és indítása. A futás végén az új hirdetések és árváltozások
        automatikusan bekerülnek az adatbázisba.
      </p>
    </div>

    <!-- ── Run panel ── -->
    <section class="bg-white rounded-2xl shadow p-5 space-y-4">
      <div class="flex flex-wrap items-center gap-3">
        <span class="text-xs font-bold uppercase tracking-wide rounded-full px-3 py-1"
              :class="stateStyle.badge">
          {{ stateStyle.label }}
        </span>
        <span v-if="status.startedAt" class="text-xs text-slate-400">
          Indítva: {{ fmtTime(status.startedAt) }}
          <template v-if="status.finishedAt"> · Vége: {{ fmtTime(status.finishedAt) }}</template>
        </span>

        <div class="ml-auto flex gap-2">
          <button @click="importNow" :disabled="busy || actionPending"
                  class="px-4 py-1.5 bg-white border border-slate-200 text-slate-600 text-sm rounded-lg
                         hover:bg-slate-50 disabled:opacity-40 font-semibold">
            ⇩ Csak importálás
          </button>
          <button v-if="status.state === 'RUNNING'" @click="stop" :disabled="actionPending"
                  class="px-4 py-1.5 bg-rose-600 text-white text-sm rounded-lg hover:bg-rose-700
                         disabled:opacity-50 font-semibold">
            ■ Leállítás
          </button>
          <button v-else @click="run" :disabled="busy || actionPending"
                  class="px-4 py-1.5 bg-emerald-600 text-white text-sm rounded-lg hover:bg-emerald-700
                         disabled:opacity-50 font-semibold">
            ▶ Scraping indítása
          </button>
        </div>
      </div>

      <p v-if="status.state === 'RUNNING'" class="text-sm text-slate-500 bg-amber-50 border border-amber-200 rounded-lg px-3 py-2">
        A böngészőablak és a felugró ablakok (süti elfogadás, következő oldal / következő keresés)
        a számítógépen jelennek meg – ott kell kezelni őket.
      </p>
      <p v-if="status.message" class="text-sm"
         :class="status.state === 'FAILED' ? 'text-rose-600' : 'text-slate-500'">
        {{ status.message }}
      </p>
      <p v-if="status.syncResult" class="text-sm text-slate-600">
        Importálva: <b>{{ status.syncResult.listings }}</b> új hirdetés,
        <b>{{ status.syncResult.priceEvents }}</b> árváltozás,
        <b>{{ status.syncResult.removedFlags }}</b> „lehet, hogy törölve" jelzés frissítve.
      </p>

      <!-- Log console -->
      <div ref="logBox"
           class="bg-slate-900 text-slate-200 font-mono text-xs rounded-xl p-3 h-80 overflow-auto whitespace-pre-wrap">
        <template v-if="logLines.length">{{ logLines.join('\n') }}</template>
        <span v-else class="text-slate-500">Még nincs napló – indítson egy scrapinget.</span>
      </div>
    </section>

    <!-- ── Config panel ── -->
    <section class="bg-white rounded-2xl shadow p-5 space-y-4">
      <div class="flex flex-wrap items-center gap-3">
        <h3 class="font-semibold text-slate-700">Beállítások</h3>
        <span class="text-xs text-slate-400 truncate" :title="configFile">{{ configFile }}</span>
        <div class="ml-auto flex gap-2">
          <button @click="loadConfig" :disabled="saving"
                  class="px-4 py-1.5 bg-white border border-slate-200 text-slate-600 text-sm rounded-lg
                         hover:bg-slate-50 disabled:opacity-40">
            Visszaállítás
          </button>
          <button @click="saveConfig" :disabled="!dirty || saving"
                  class="px-4 py-1.5 bg-slate-800 text-white text-sm rounded-lg hover:bg-slate-700
                         disabled:opacity-40 font-semibold">
            {{ saving ? 'Mentés…' : 'Mentés' }}
          </button>
        </div>
      </div>

      <div v-for="e in entries" :key="e.key" class="border-t border-slate-100 pt-3">
        <label class="block text-sm font-mono font-semibold text-slate-700">{{ e.key }}</label>
        <p v-if="e.description" class="text-xs text-slate-400 whitespace-pre-line mt-0.5 mb-1.5">{{ e.description }}</p>

        <label v-if="isBoolean(e)" class="inline-flex items-center gap-2 text-sm text-slate-600 mt-1">
          <input type="checkbox" class="w-4 h-4"
                 :checked="form[e.key] === 'true'"
                 @change="form[e.key] = $event.target.checked ? 'true' : 'false'">
          {{ form[e.key] === 'true' ? 'igen' : 'nem' }}
        </label>
        <textarea v-else-if="isLong(e)" v-model="form[e.key]" rows="3"
                  class="w-full text-sm font-mono border border-slate-200 rounded-lg px-3 py-2
                         focus:outline-none focus:ring-2 focus:ring-slate-400"
                  :class="form[e.key] !== e.value && 'ring-2 ring-amber-300'" />
        <input v-else v-model="form[e.key]"
               class="w-full text-sm font-mono border border-slate-200 rounded-lg px-3 py-1.5
                      focus:outline-none focus:ring-2 focus:ring-slate-400"
               :class="form[e.key] !== e.value && 'ring-2 ring-amber-300'">
      </div>
    </section>
  </div>
</template>

<script setup>
import { ref, reactive, computed, nextTick, onMounted, onBeforeUnmount } from 'vue'
import { scraperApi } from '../api/index.js'
import { useToast } from '../composables/useToast.js'

const { success: toastSuccess, warning: toastWarning } = useToast()

const POLL_MS = 1500
const STATES = {
  IDLE:      { label: 'Nem fut',        badge: 'bg-slate-100 text-slate-500' },
  RUNNING:   { label: 'Fut',            badge: 'bg-amber-100 text-amber-700 animate-pulse' },
  IMPORTING: { label: 'Importálás…',    badge: 'bg-sky-100 text-sky-700 animate-pulse' },
  FINISHED:  { label: 'Kész',           badge: 'bg-emerald-100 text-emerald-700' },
  FAILED:    { label: 'Hiba',           badge: 'bg-rose-100 text-rose-700' },
  STOPPED:   { label: 'Leállítva',      badge: 'bg-slate-200 text-slate-600' },
}

// ── Run status + log ──────────────────────────────────────────────────────────
const status        = ref({ state: 'IDLE' })
const logLines      = ref([])
const logBox        = ref(null)
const actionPending = ref(false)
let logSize   = 0
let pollTimer = null

const busy       = computed(() => ['RUNNING', 'IMPORTING'].includes(status.value.state))
const stateStyle = computed(() => STATES[status.value.state] ?? STATES.IDLE)

async function poll() {
  clearTimeout(pollTimer)
  const wasBusy = busy.value
  try {
    const res = await scraperApi.getStatus(logSize)
    const s = res.data.data
    if (s.logFrom < logSize || s.logSize < logSize) logLines.value = []   // new run or trimmed log
    if (s.log.length) {
      const stick = isScrolledToBottom()
      logLines.value.push(...s.log)
      if (stick) nextTick(scrollToBottom)
    }
    logSize = s.logSize
    status.value = s
    if (wasBusy && !busy.value) announceResult(s)
  } catch {
    return // backend unreachable – the interceptor already showed a toast
  }
  if (busy.value) pollTimer = setTimeout(poll, POLL_MS)
}

function announceResult(s) {
  if (s.state === 'FINISHED') {
    toastSuccess(`✅ Scraping kész – ${s.syncResult?.listings ?? 0} új hirdetés importálva.`)
  } else if (s.state === 'STOPPED') {
    toastWarning('Scraping leállítva.')
  }
}

async function run() {
  actionPending.value = true
  try {
    await scraperApi.run()
    logLines.value = []
    logSize = 0
    await poll()
  } finally {
    actionPending.value = false
  }
}

async function stop() {
  actionPending.value = true
  try {
    await scraperApi.stop()
    await poll()
  } finally {
    actionPending.value = false
  }
}

async function importNow() {
  actionPending.value = true
  try {
    const res = await scraperApi.importNow()
    const r = res.data.data
    toastSuccess(`Import kész – ${r.listings} új hirdetés, ${r.priceEvents} árváltozás.`)
  } finally {
    actionPending.value = false
  }
}

function isScrolledToBottom() {
  const el = logBox.value
  return !el || el.scrollHeight - el.scrollTop - el.clientHeight < 40
}

function scrollToBottom() {
  if (logBox.value) logBox.value.scrollTop = logBox.value.scrollHeight
}

// ── Config ────────────────────────────────────────────────────────────────────
const entries    = ref([])
const configFile = ref('')
const form       = reactive({})
const saving     = ref(false)

const dirty = computed(() => entries.value.some(e => form[e.key] !== e.value))

function applyConfig(data) {
  configFile.value = data.file
  entries.value    = data.entries
  for (const k of Object.keys(form)) delete form[k]
  for (const e of data.entries) form[e.key] = e.value
}

async function loadConfig() {
  const res = await scraperApi.getConfig()
  applyConfig(res.data.data)
}

async function saveConfig() {
  const changes = {}
  for (const e of entries.value) if (form[e.key] !== e.value) changes[e.key] = form[e.key]
  saving.value = true
  try {
    const res = await scraperApi.saveConfig(changes)
    applyConfig(res.data.data)
    toastSuccess('Beállítások mentve – a következő futásnál érvényesek.')
  } finally {
    saving.value = false
  }
}

const isBoolean = e => e.value === 'true' || e.value === 'false'
const isLong    = e => e.value.length > 60

function fmtTime(iso) {
  try {
    return new Date(iso).toLocaleString('hu-HU', { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' })
  } catch { return iso }
}

onMounted(() => {
  loadConfig()
  poll()
})
onBeforeUnmount(() => clearTimeout(pollTimer))
</script>
