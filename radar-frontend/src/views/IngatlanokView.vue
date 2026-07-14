<template>
  <div>

    <!-- ── Szűrő sáv – 1. sor: státusz + rendezés + beállítás ───────────────── -->
    <div class="flex flex-wrap items-center gap-3 mb-3">
      <button
        v-for="f in filters" :key="f.key"
        @click="setFilter(f.key)"
        :class="activeFilter === f.key
          ? 'bg-slate-800 text-white shadow'
          : 'bg-white text-slate-600 hover:bg-slate-50 border border-slate-200'"
        class="px-4 py-1.5 rounded-full text-sm font-medium transition-all"
      >
        {{ f.label }}
        <span class="ml-1.5 text-xs font-bold opacity-70">{{ counts[f.key] ?? '…' }}</span>
      </button>

      <div class="ml-auto flex items-center gap-2">
        <!-- Sort control -->
        <select v-model="sortOrder"
                class="text-sm border border-slate-200 rounded-lg px-3 py-1.5 bg-white text-slate-600 focus:outline-none focus:ring-2 focus:ring-slate-400">
          <option value="newest">📅 Legújabb</option>
          <option value="price-asc">💰 Ár ↑ (olcsóbb)</option>
          <option value="price-desc">💰 Ár ↓ (drágább)</option>
        </select>

        <button @click="presetModal = true"
          class="flex items-center gap-1.5 px-3 py-1.5 bg-white border border-slate-200 rounded-full text-sm text-slate-600 hover:bg-slate-50 font-medium">
          ⚙ Alapbeállítás
        </button>
      </div>
    </div>

    <!-- ── Szűrő sáv – 2. sor: település szűrő ──────────────────────────────── -->
    <div v-if="settlements.length > 1" class="flex flex-wrap items-center gap-2 mb-5">
      <span class="text-xs text-slate-400 font-medium mr-1">📍 Település:</span>

      <!-- "Összes" pill -->
      <button
        @click="selectedSettlements = []"
        :class="selectedSettlements.length === 0
          ? 'bg-slate-700 text-white'
          : 'bg-white text-slate-500 border border-slate-200 hover:bg-slate-50'"
        class="px-3 py-1 rounded-full text-xs font-medium transition-colors"
      >
        Összes
      </button>

      <!-- One pill per settlement -->
      <button
        v-for="s in settlements"
        :key="s"
        @click="toggleSettlement(s)"
        :class="selectedSettlements.includes(s)
          ? 'bg-slate-700 text-white shadow-sm'
          : 'bg-white text-slate-600 border border-slate-200 hover:bg-slate-50'"
        class="px-3 py-1 rounded-full text-xs font-medium transition-colors flex items-center gap-1.5"
      >
        {{ s }}
        <span class="opacity-60 font-normal" v-if="settlementCounts[s]">
          {{ settlementCounts[s] }}
        </span>
      </button>

      <!-- Active filter summary -->
      <span v-if="selectedSettlements.length > 0"
            class="ml-1 text-xs text-slate-400 italic">
        — {{ filteredListings.length }} találat
      </span>
    </div>

    <!-- ── Betöltés / üres ───────────────────────────────────────────────── -->
    <p v-if="loading" class="text-slate-400 text-center py-20">Betöltés…</p>
    <p v-else-if="!paginated.length" class="text-slate-400 text-center py-20">Nincs találat.</p>

    <!-- ── Kártyák ──────────────────────────────────────────────────────── -->
    <div v-else class="flex flex-col gap-4">
      <article
        v-for="l in paginated" :key="l.id"
        :class="l.status === 'HIGHLIGHTED' ? 'ring-2 ring-amber-400' : ''"
        class="bg-white rounded-2xl shadow-md overflow-hidden flex"
      >
        <!-- Kép -->
        <div class="relative w-48 flex-shrink-0 bg-slate-200">
          <img v-if="l.imageUrl" :src="l.imageUrl" :alt="l.location"
               class="w-full h-full object-cover"
               @error="e => e.target.style.display='none'" />
          <span v-if="l.status === 'HIGHLIGHTED'"
                class="absolute top-2 left-2 bg-amber-400 text-amber-900 text-xs font-bold px-2 py-0.5 rounded-full">
            ⭐ Kiemelt
          </span>
          <span v-if="l.status === 'DISCARDED'"
                class="absolute top-2 left-2 bg-red-500 text-white text-xs font-bold px-2 py-0.5 rounded-full">
            ✕ Eldobott
          </span>
          <span v-if="l.priceChangeCount > 0"
                class="absolute bottom-2 left-2 bg-blue-600/80 text-white text-[10px] font-semibold px-1.5 py-0.5 rounded-full">
            {{ l.priceChangeCount }}×
          </span>
        </div>

        <!-- Részletek -->
        <div class="flex-1 p-5 flex flex-col gap-2 min-w-0">
          <p class="text-xl font-extrabold text-emerald-700 leading-tight">{{ l.latestPrice || '–' }}</p>
          <p v-if="l.originalPrice && l.originalPrice !== l.latestPrice"
             class="text-xs text-slate-400 line-through -mt-1">Volt: {{ l.originalPrice }}</p>

          <!-- Price history sparkline -->
          <div v-if="sparklineMap[l.id]"
               class="flex items-center gap-2.5 py-1 border-y border-slate-100 -mx-0.5 px-0.5">
            <svg :viewBox="`0 0 ${SVG_W} ${SVG_H}`" :width="SVG_W" :height="SVG_H"
                 class="shrink-0 rounded overflow-hidden">
              <defs>
                <linearGradient :id="`sg-${l.id}`" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%"   :stop-color="sparklineMap[l.id].color" stop-opacity="0.25"/>
                  <stop offset="100%" :stop-color="sparklineMap[l.id].color" stop-opacity="0.02"/>
                </linearGradient>
              </defs>
              <path :d="sparklineMap[l.id].area" :fill="`url(#sg-${l.id})`"/>
              <path :d="sparklineMap[l.id].line" fill="none"
                    :stroke="sparklineMap[l.id].color"
                    stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/>
              <!-- First & last price dots -->
              <circle :cx="SVG_PAD" :cy="SVG_H / 2" r="2"
                      :fill="sparklineMap[l.id].color" opacity="0.5"/>
              <circle :cx="SVG_W - SVG_PAD" :cy="sparklineMap[l.id].trend === 'down' ? SVG_PAD + 1 : SVG_H - SVG_PAD - 1" r="2.5"
                      :fill="sparklineMap[l.id].color"/>
            </svg>
            <div class="min-w-0">
              <p class="text-xs font-bold leading-none"
                 :class="{
                   'text-emerald-600': sparklineMap[l.id].trend === 'down',
                   'text-red-500':     sparklineMap[l.id].trend === 'up',
                   'text-slate-400':   sparklineMap[l.id].trend === 'flat',
                 }">
                {{ sparklineMap[l.id].delta }}
              </p>
              <p class="text-[10px] text-slate-400 mt-0.5">
                {{ sparklineMap[l.id].count - 1 }} változás
              </p>
            </div>
          </div>

          <ul class="space-y-1 text-sm text-slate-600 flex-1">
            <li v-if="l.location">📍 {{ l.location }}</li>
            <li v-if="l.size">📐 Alapterület: {{ l.size }}</li>
            <li v-if="l.plotArea">🏡 Telekterület: {{ l.plotArea }}</li>
            <li v-if="l.rooms">🚪 Szobák: {{ l.rooms }}</li>
            <li class="text-xs text-slate-400">📅 Megtalálva: {{ l.discoveredAt?.slice(0, 10) }}</li>
          </ul>

          <div class="flex flex-wrap gap-2 pt-3 border-t border-slate-100">
            <a v-if="l.url" :href="l.url" target="_blank" rel="noopener"
               class="px-3 py-1.5 text-xs bg-blue-50 text-blue-600 hover:bg-blue-100 border border-blue-200 rounded-lg font-semibold">
              🌐 Megnyitás
            </a>
            <button v-if="l.status !== 'HIGHLIGHTED'" @click="setStatus(l, 'HIGHLIGHTED')"
                    class="px-3 py-1.5 text-xs bg-amber-50 text-amber-700 hover:bg-amber-100 border border-amber-200 rounded-lg font-semibold">
              ⭐ Kiemelés
            </button>
            <button v-else @click="setStatus(l, null)"
                    class="px-3 py-1.5 text-xs bg-slate-100 text-slate-600 hover:bg-slate-200 border border-slate-200 rounded-lg font-semibold">
              ✦ Kiemelés törlése
            </button>
            <button v-if="l.status !== 'DISCARDED'" @click="setStatus(l, 'DISCARDED')"
                    class="px-3 py-1.5 text-xs bg-red-50 text-red-600 hover:bg-red-100 border border-red-200 rounded-lg font-semibold">
              ✕ Eldobás
            </button>
            <button v-else @click="setStatus(l, null)"
                    class="px-3 py-1.5 text-xs bg-slate-100 text-slate-600 hover:bg-slate-200 border border-slate-200 rounded-lg font-semibold">
              ↩ Visszaállítás
            </button>
          </div>

          <!-- Notes textarea – auto-saves on blur -->
          <div class="pt-2 border-t border-slate-100">
            <textarea
              :value="notesEdits[l.id] ?? ''"
              @input="e => notesEdits[l.id] = e.target.value"
              @blur="saveNotes(l.id)"
              rows="2"
              placeholder="📝 Megjegyzés…"
              class="w-full resize-none text-xs text-slate-600 placeholder-slate-300 border-0
                     bg-transparent focus:outline-none focus:bg-slate-50 rounded-lg px-1 py-0.5
                     transition-colors leading-relaxed"
            />
          </div>
        </div>

        <!-- Hitelszámítás panel -->
        <div class="w-72 flex-shrink-0 border-l border-slate-100 p-5 flex flex-col gap-3">
          <p class="text-xs text-slate-500 font-semibold uppercase">Hitelszámítás</p>

          <!-- Gombok -->
          <div class="flex flex-col gap-2">
            <button @click="openCalcModal(l)"
                    class="text-xs py-2 px-3 bg-slate-800 text-white rounded-lg hover:bg-slate-700 font-semibold text-left">
              🔧 Számítás (beállítások alapján)
            </button>
            <button @click="calcWithPreset(l)"
                    :disabled="!hasPreset"
                    class="text-xs py-2 px-3 bg-emerald-600 text-white rounded-lg hover:bg-emerald-700 font-semibold text-left disabled:opacity-40">
              ⚡ Számítás (előbeállítás)
            </button>
          </div>

          <!-- Eredmény -->
          <div v-if="loanLoading.has(l.id)" class="text-xs text-slate-400 text-center py-4">
            Számítás…
          </div>
          <div v-else-if="loanResults[l.id]" class="space-y-1.5 text-xs">
            <LoanResultRow label="Megtakarítás (becsült)" :value="loanResults[l.id].savings?.totalAvailable" />
            <LoanResultRow v-if="loanResults[l.id].transferTaxAmount > 0"
              label="Vagyonszerzési illeték (4%)" :value="loanResults[l.id].transferTaxAmount" warn />
            <LoanResultRow v-else
              label="Vagyonszerzési illeték (CSOK Plusz)" value="Mentes" />
            <LoanResultRow label="Szükséges hitel" :value="loanResults[l.id].totalLoanAmount" />
            <LoanResultRow label="Fedezetlen rész" :value="loanResults[l.id].fundingGap" :warn="loanResults[l.id].fundingGap > 0" />
            <div class="border-t border-slate-100 pt-1.5 mt-1.5">
              <LoanResultRow label="Havi törlesztő" :value="loanResults[l.id].adjustedMonthlyPayment" big />
              <LoanResultRow label="Teljes visszafizetés" :value="loanResults[l.id].adjustedTotalRepayment" />
              <LoanResultRow v-if="loanResults[l.id].totalForgiven > 0"
                label="Gyermek-kedvezmény" :value="loanResults[l.id].totalForgiven" green />
            </div>
            <p v-if="loanResults[l.id].jtmExceeded"
               class="text-red-600 font-semibold mt-1">⚠ JTM-korlát túllépve!</p>
            <p class="text-slate-400 leading-relaxed mt-1">{{ loanResults[l.id].jtmNote }}</p>
          </div>
          <p v-else class="text-xs text-slate-300 text-center py-4">
            Kattintson a számításhoz
          </p>
        </div>
      </article>
    </div>

    <!-- ── Lapozó ─────────────────────────────────────────────────────────── -->
    <div v-if="totalPages > 1" class="flex items-center justify-center gap-3 mt-8">
      <button @click="page--" :disabled="page === 1"
              class="px-4 py-2 bg-white border border-slate-200 rounded-lg text-sm disabled:opacity-40 hover:bg-slate-50">
        ◀ Előző
      </button>
      <span class="text-sm text-slate-600">{{ page }} / {{ totalPages }}</span>
      <button @click="page++" :disabled="page === totalPages"
              class="px-4 py-2 bg-white border border-slate-200 rounded-lg text-sm disabled:opacity-40 hover:bg-slate-50">
        Következő ▶
      </button>
    </div>

    <!-- ══════════════════════════════════════════════════════════════════════
         Hitelszámítás beállítás modal
    ═══════════════════════════════════════════════════════════════════════ -->
    <Teleport to="body">
      <div v-if="calcModal.open"
           class="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4"
           @click.self="calcModal.open = false">
        <div class="bg-white rounded-2xl shadow-2xl w-full max-w-2xl max-h-[90vh] overflow-y-auto">
          <div class="sticky top-0 bg-white border-b border-slate-100 px-6 py-4 flex items-center justify-between">
            <h2 class="font-bold text-slate-800">🔧 Hitelszámítás beállítása</h2>
            <button @click="calcModal.open = false" class="text-slate-400 hover:text-slate-700 text-lg">✕</button>
          </div>
          <div class="p-6 space-y-5">
            <LoanConfigForm v-model="calcModal.config" />
            <div class="flex gap-3 pt-2">
              <button @click="runCalc" :disabled="calcModal.loading"
                      class="flex-1 py-2.5 bg-slate-800 text-white rounded-xl font-semibold hover:bg-slate-700 disabled:opacity-50">
                {{ calcModal.loading ? 'Számítás…' : 'Számítás indítása' }}
              </button>
              <button @click="calcModal.open = false"
                      class="px-4 py-2.5 bg-slate-100 text-slate-600 rounded-xl font-semibold hover:bg-slate-200">
                Mégsem
              </button>
            </div>
          </div>
        </div>
      </div>
    </Teleport>

    <!-- ══════════════════════════════════════════════════════════════════════
         Alapbeállítás modal
    ═══════════════════════════════════════════════════════════════════════ -->
    <Teleport to="body">
      <div v-if="presetModal"
           class="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4"
           @click.self="presetModal = false">
        <div class="bg-white rounded-2xl shadow-2xl w-full max-w-2xl max-h-[90vh] overflow-y-auto">
          <div class="sticky top-0 bg-white border-b border-slate-100 px-6 py-4 flex items-center justify-between">
            <h2 class="font-bold text-slate-800">⚙ Alapbeállítás mentése</h2>
            <button @click="presetModal = false" class="text-slate-400 hover:text-slate-700 text-lg">✕</button>
          </div>
          <div class="p-6 space-y-5">
            <p class="text-sm text-slate-500">
              Ez a beállítás az "Előbeállítás" gombra kattintáskor automatikusan alkalmazódik.
            </p>
            <LoanConfigForm v-model="presetConfig" />
            <div class="flex gap-3 pt-2">
              <button @click="savePreset"
                      class="flex-1 py-2.5 bg-emerald-600 text-white rounded-xl font-semibold hover:bg-emerald-700">
                💾 Mentés alapbeállításként
              </button>
              <button @click="presetModal = false"
                      class="px-4 py-2.5 bg-slate-100 text-slate-600 rounded-xl font-semibold hover:bg-slate-200">
                Mégsem
              </button>
            </div>
          </div>
        </div>
      </div>
    </Teleport>

  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted, defineComponent, h } from 'vue'
import { propertyApi, portfolioApi } from '../api/index.js'
import { formatNum, parseNum } from '../utils/numberFormat.js'
import { useToast } from '../composables/useToast.js'

const { warning: toastWarning, success: toastSuccess } = useToast()

// ── Formázó ───────────────────────────────────────────────────────────────────
const fmt = (val) => val != null
  ? new Intl.NumberFormat('hu-HU', { style: 'currency', currency: 'HUF', maximumFractionDigits: 0 }).format(val)
  : '–'

// ── Kis segédkomponens – eredmény sor ─────────────────────────────────────────
const LoanResultRow = defineComponent({
  props: ['label', 'value', 'big', 'green', 'warn'],
  setup(p) {
    return () => h('div', { class: 'flex justify-between' }, [
      h('span', { class: 'text-slate-500' }, p.label),
      h('span', {
        class: [
          p.big   ? 'font-extrabold text-slate-800' : 'font-semibold',
          p.green ? 'text-emerald-600' : '',
          p.warn  ? 'text-red-600'    : '',
          !p.green && !p.warn && !p.big ? 'text-slate-700' : '',
        ].join(' '),
      }, typeof p.value === 'string' ? p.value : fmt(p.value)),
    ])
  },
})

// ── Hitel-konfig segéd ────────────────────────────────────────────────────────
const defaultConfig = () => ({
  targetYearMonth:    new Date(Date.now() + 365 * 24 * 3600 * 1000).toISOString().slice(0, 7),
  netMonthlyIncome:   null,
  includeBondInterest: true,
  ignoreBondFees:     false,
  applyEmployerBonus: false,
  loans: {
    BABAVARO:    { enabled: false, termYears: 20, childrenUndertaken: 0, childrenBorn: 0 },
    CSOK_PLUSZ:  { enabled: false, termYears: 25, childrenExisting: 0, childrenUndertaken: 2, childrenBorn: 0 },
    OTTHON_START:{ enabled: false, termYears: 25 },
    PIACI:       { enabled: true,  termYears: 25, interestRatePercent: 7.0 },
  },
})

// ── Hitel-konfig form inline komponens ────────────────────────────────────────
const LoanConfigForm = defineComponent({
  props: ['modelValue'],
  emits: ['update:modelValue'],
  setup(props, { emit }) {
    const upd = (key, val) => emit('update:modelValue', { ...props.modelValue, [key]: val })
    const updLoan = (type, key, val) => {
      const loans = { ...props.modelValue.loans, [type]: { ...props.modelValue.loans[type], [key]: val } }
      emit('update:modelValue', { ...props.modelValue, loans })
    }

    const lbl = (text) => h('label', { class: 'block text-xs text-slate-500 mb-1 font-medium' }, text)
    const inp = (opts) => h('input', {
      class: 'w-full border border-slate-200 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-slate-300',
      ...opts,
    })
    const chk = (checked, onChange, label) => h('label', { class: 'flex items-center gap-2 cursor-pointer text-sm' }, [
      h('input', { type: 'checkbox', class: 'rounded', checked, onChange }),
      h('span', label),
    ])

    const loanRows = [
      { key: 'BABAVARO',     label: 'Babaváró Hitel',   hasChildren: true,  hasCsokChildren: false, hasRate: false },
      { key: 'CSOK_PLUSZ',   label: 'CSOK Plusz',       hasChildren: true,  hasCsokChildren: true,  hasRate: false },
      { key: 'OTTHON_START', label: 'OtthonStart Hitel', hasChildren: false, hasCsokChildren: false, hasRate: false },
      { key: 'PIACI',        label: 'Piaci Hitel',       hasChildren: false, hasCsokChildren: false, hasRate: true  },
    ]

    return () => {
      const cfg = props.modelValue
      if (!cfg) return h('p', 'Betöltés…')

      return h('div', { class: 'space-y-4' }, [
        // Alap mezők
        h('div', { class: 'grid grid-cols-2 gap-4' }, [
          h('div', [
            lbl('Célhónap (ÉÉÉÉ-HH)'),
            inp({ type: 'month', value: cfg.targetYearMonth,
              onInput: e => upd('targetYearMonth', e.target.value) }),
          ]),
          h('div', [
            lbl('Havi nettó jövedelem (Ft)'),
            inp({ type: 'text', inputmode: 'numeric', value: formatNum(cfg.netMonthlyIncome),
              onInput: e => upd('netMonthlyIncome', parseNum(e.target.value)) }),
          ]),
        ]),
        h('div', { class: 'flex flex-wrap gap-4' }, [
          chk(cfg.includeBondInterest, e => upd('includeBondInterest', e.target.checked), 'Kötvény kamat beleszámítása'),
          chk(cfg.ignoreBondFees,     e => upd('ignoreBondFees',     e.target.checked), 'Korai díj figyelmen kívül'),
          chk(cfg.applyEmployerBonus, e => upd('applyEmployerBonus', e.target.checked), 'Munkáltatói támogatás (1M Ft/év)'),
        ]),

        // Hitelezési lehetőségek
        h('div', [
          h('p', { class: 'text-xs text-slate-500 font-semibold uppercase mb-2' }, 'Kiválasztott hitelek'),
          h('div', { class: 'space-y-3' },
            loanRows.map(row => {
              const loan = cfg.loans[row.key] || {}
              return h('div', { class: 'border border-slate-200 rounded-xl p-3' }, [
                h('div', { class: 'flex items-center gap-3 mb-2' }, [
                  chk(loan.enabled, e => updLoan(row.key, 'enabled', e.target.checked),
                    h('span', { class: 'font-semibold text-slate-700' }, row.label)),
                ]),
                loan.enabled && h('div', { class: 'grid grid-cols-2 gap-3 mt-2' }, [
                  h('div', [
                    lbl('Futamidő (év)'),
                    inp({ type: 'number', value: loan.termYears,
                      onInput: e => updLoan(row.key, 'termYears', +e.target.value) }),
                  ]),
                  row.hasRate && h('div', [
                    lbl('Kamat (%)'),
                    inp({ type: 'number', value: loan.interestRatePercent, step: '0.1',
                      onInput: e => updLoan(row.key, 'interestRatePercent', +e.target.value) }),
                  ]),
                  row.hasCsokChildren && h('div', [
                    lbl('Meglévő gyermek'),
                    inp({ type: 'number', value: loan.childrenExisting,
                      onInput: e => updLoan(row.key, 'childrenExisting', +e.target.value) }),
                  ]),
                  (row.hasChildren || row.hasCsokChildren) && h('div', [
                    lbl('Vállalt gyermek'),
                    inp({ type: 'number', value: loan.childrenUndertaken,
                      onInput: e => updLoan(row.key, 'childrenUndertaken', +e.target.value) }),
                  ]),
                  (row.hasChildren || row.hasCsokChildren) && h('div', [
                    lbl('Született gyermek'),
                    inp({ type: 'number', value: loan.childrenBorn,
                      onInput: e => updLoan(row.key, 'childrenBorn', +e.target.value) }),
                  ]),
                ].filter(Boolean)),
              ])
            })
          ),
        ]),
      ])
    }
  },
})

// ── Állapot ───────────────────────────────────────────────────────────────────
const activeFilter        = ref('active')
const listings            = ref([])
const settlements         = ref([])
const selectedSettlements = ref([])
const sortOrder           = ref('newest')
const counts              = ref({})
const loading             = ref(false)
const page                = ref(1)
const PER_PAGE            = 10

/** Local notes edits keyed by listing id – synced from backend on load, saved on blur. */
const notesEdits = ref({})

const loanResults  = ref({})    // { [listingId]: result }
const loanLoading  = ref(new Set())

const calcModal = ref({ open: false, listing: null, config: defaultConfig(), loading: false })
const presetModal = ref(false)
const presetConfig = ref(defaultConfig())

const filters = [
  { key: 'active',      label: '🏠 Aktív'       },
  { key: 'highlighted', label: '⭐ Kiemelt'     },
  { key: 'discarded',   label: '✕ Eldobott'    },
]

const hasPreset = computed(() => {
  try { return !!localStorage.getItem('loanPreset') } catch { return false }
})

/** Extract settlement (everything before the first comma) from a location string. */
function extractSettlement(location) {
  if (!location) return ''
  const comma = location.indexOf(',')
  return (comma >= 0 ? location.slice(0, comma) : location).trim()
}

/** Count of listings per settlement in the current loaded set. */
const settlementCounts = computed(() => {
  const counts = {}
  listings.value.forEach(l => {
    const s = extractSettlement(l.location)
    if (s) counts[s] = (counts[s] || 0) + 1
  })
  return counts
})

// ── Price history sparkline ───────────────────────────────────────────────────

const SVG_W = 96, SVG_H = 28, SVG_PAD = 2

/**
 * Computes sparkline SVG paths + trend info for every loaded listing.
 * Keyed by listing id so the template can do O(1) lookups.
 */
const sparklineMap = computed(() => {
  const map = {}
  listings.value.forEach(l => {
    const history = l.priceHistory
    if (!history || history.length < 2) { map[l.id] = null; return }

    // priceHistory is newest-first → reverse to get chronological order
    const nums = [...history].reverse()
      .map(h => parsePrice(h.price))
      .filter(n => n != null)

    if (nums.length < 2) { map[l.id] = null; return }

    const min   = Math.min(...nums)
    const max   = Math.max(...nums)
    const range = max - min || 1

    const pts = nums.map((v, i) => ({
      x: SVG_PAD + (i / (nums.length - 1)) * (SVG_W - 2 * SVG_PAD),
      y: SVG_PAD + (1 - (v - min) / range) * (SVG_H - 2 * SVG_PAD),
    }))

    const line = pts.map((p, i) => `${i === 0 ? 'M' : 'L'} ${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(' ')
    const area = `${line} L ${pts.at(-1).x.toFixed(1)},${SVG_H} L ${SVG_PAD},${SVG_H} Z`

    const diff  = nums.at(-1) - nums[0]
    const trend = diff < -10_000 ? 'down' : diff > 10_000 ? 'up' : 'flat'
    const color = trend === 'down' ? '#10b981' : trend === 'up' ? '#ef4444' : '#94a3b8'

    // Human-readable delta: "−3,5 M" / "+800 E" / "="
    const abs = Math.abs(diff)
    let delta
    if (abs >= 1_000_000)    delta = (diff < 0 ? '−' : '+') + (abs / 1_000_000).toLocaleString('hu-HU', { maximumFractionDigits: 1 }) + ' M'
    else if (abs >= 1_000)   delta = (diff < 0 ? '−' : '+') + (abs / 1_000).toLocaleString('hu-HU', { maximumFractionDigits: 0 }) + ' E'
    else if (abs === 0)      delta = '='
    else                     delta = (diff < 0 ? '−' : '+') + abs.toLocaleString('hu-HU')

    map[l.id] = { line, area, color, trend, delta, count: nums.length }
  })
  return map
})

/** Filter + sort pipeline applied before pagination. */
const filteredListings = computed(() => {
  let result = listings.value

  // ── Settlement filter ─────────────────────────────────────────────────────
  if (selectedSettlements.value.length > 0) {
    result = result.filter(l => selectedSettlements.value.includes(extractSettlement(l.location)))
  }

  // ── Sort ──────────────────────────────────────────────────────────────────
  if (sortOrder.value === 'price-asc' || sortOrder.value === 'price-desc') {
    result = [...result].sort((a, b) => {
      const pa = parsePrice(a.latestPrice)
      const pb = parsePrice(b.latestPrice)
      if (pa == null && pb == null) return 0
      if (pa == null) return 1   // nulls go last
      if (pb == null) return -1
      return sortOrder.value === 'price-asc' ? pa - pb : pb - pa
    })
  }
  // 'newest': backend already returns discoveredAt DESC – no client sort needed

  return result
})

const paginated = computed(() => {
  const start = (page.value - 1) * PER_PAGE
  return filteredListings.value.slice(start, start + PER_PAGE)
})

const totalPages = computed(() => Math.ceil(filteredListings.value.length / PER_PAGE))

// Reset to page 1 whenever filter or sort changes
watch([selectedSettlements, sortOrder], () => { page.value = 1 })

// ── Betöltés ──────────────────────────────────────────────────────────────────
function setFilter(key) {
  activeFilter.value = key
  page.value = 1
}

async function loadListings() {
  loading.value = true
  try {
    let res
    if      (activeFilter.value === 'highlighted') res = await propertyApi.getHighlighted()
    else if (activeFilter.value === 'discarded')   res = await propertyApi.getDiscarded()
    else                                           res = await propertyApi.getActive()
    listings.value = res.data.data
    // Sync notes from backend (only overwrite if user has no pending local edit)
    listings.value.forEach(l => {
      if (notesEdits.value[l.id] === undefined) {
        notesEdits.value[l.id] = l.notes ?? ''
      }
    })
  } finally {
    loading.value = false
  }
}

async function loadCounts() {
  const res = await propertyApi.getCounts()
  counts.value = res.data.data
}

async function setStatus(listing, status) {
  await propertyApi.setStatus(listing.id, status)
  await Promise.all([loadListings(), loadCounts()])
  toastSuccess(status === 'HIGHLIGHTED' ? '⭐ Kiemelve!' : status === 'DISCARDED' ? '✕ Eldobva.' : '↩ Visszaállítva.')
}

async function saveNotes(id) {
  const notes = notesEdits.value[id] ?? ''
  await propertyApi.saveNotes(id, notes || null)
  // Update listing in place so sparklineMap doesn't rebuild
  const l = listings.value.find(x => x.id === id)
  if (l) l.notes = notes || null
}

// ── Hitel-számítás ─────────────────────────────────────────────────────────────
function parsePrice(str) {
  if (!str) return null
  // "89,90 M Ft"  → 89_900_000  (ingatlan.com uses comma as decimal separator + M suffix)
  const mFt = str.match(/([\d\s]+[,.]?\d*)\s*M\s*Ft/i)
  if (mFt) {
    const num = parseFloat(mFt[1].replace(/\s/g, '').replace(',', '.'))
    return isNaN(num) ? null : Math.round(num * 1_000_000)
  }
  // "65 000 000 Ft"  → 65_000_000  (plain digits with spaces)
  const digits = parseInt(str.replace(/[\s\u00a0\u202f]/g, '').replace(/\D/g, ''), 10)
  return isNaN(digits) ? null : digits
}

function buildRequest(listing, config) {
  const loans = Object.entries(config.loans)
    .filter(([, v]) => v.enabled)
    .map(([loanType, v]) => ({
      loanType,
      termYears:            v.termYears          || null,
      interestRatePercent:  v.interestRatePercent || null,
      childrenExisting:     v.childrenExisting    ?? null,
      childrenUndertaken:   v.childrenUndertaken  ?? null,
      childrenBorn:         v.childrenBorn        ?? null,
    }))

  return {
    targetYearMonth:    config.targetYearMonth,
    propertyPrice:      parsePrice(listing.latestPrice),
    includeBondInterest: config.includeBondInterest,
    ignoreBondFees:     config.ignoreBondFees,
    applyEmployerBonus: config.applyEmployerBonus,
    netMonthlyIncome:   config.netMonthlyIncome || null,
    loans,
  }
}

async function callCalc(listing, config) {
  const req = buildRequest(listing, config)
  if (!req.propertyPrice) {
    toastWarning('Nem sikerült felismerni az ingatlan árát. Kérjük ellenőrizze az adatokat.')
    return
  }
  loanLoading.value = new Set([...loanLoading.value, listing.id])
  try {
    const res = await portfolioApi.calculate(req)
    loanResults.value = { ...loanResults.value, [listing.id]: res.data.data }
  } finally {
    loanLoading.value = new Set([...loanLoading.value].filter(id => id !== listing.id))
  }
}

function openCalcModal(listing) {
  calcModal.value = {
    open: true,
    listing,
    config: defaultConfig(),
    loading: false,
  }
}

async function runCalc() {
  calcModal.value.loading = true
  await callCalc(calcModal.value.listing, calcModal.value.config)
  calcModal.value.loading = false
  calcModal.value.open = false
}

async function calcWithPreset(listing) {
  const stored = localStorage.getItem('loanPreset')
  if (!stored) return
  try {
    const config = JSON.parse(stored)
    await callCalc(listing, config)
  } catch {
    toastWarning('Az előbeállítás nem olvasható – kérjük állítsa be újra.')
  }
}

function savePreset() {
  localStorage.setItem('loanPreset', JSON.stringify(presetConfig.value))
  presetModal.value = false
}

// ── Betöltés indítása ─────────────────────────────────────────────────────────
function toggleSettlement(s) {
  if (selectedSettlements.value.includes(s)) {
    selectedSettlements.value = selectedSettlements.value.filter(x => x !== s)
  } else {
    selectedSettlements.value = [...selectedSettlements.value, s]
  }
}

watch(activeFilter, loadListings)
onMounted(() => {
  loadListings()
  loadCounts()
  // Load settlements from backend
  propertyApi.getSettlements().then(res => { settlements.value = res.data.data ?? [] })
  // Előbeállítás betöltése
  try {
    const stored = localStorage.getItem('loanPreset')
    if (stored) presetConfig.value = JSON.parse(stored)
  } catch {}
})
</script>

