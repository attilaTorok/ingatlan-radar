<template>
  <div class="space-y-6">
    <div class="bg-white rounded-2xl shadow p-6 space-y-5">
      <div class="flex flex-wrap gap-2">
        <button type="button" class="px-3 py-1.5 rounded-lg text-sm font-semibold border"
                :class="mode === 'property' ? 'bg-slate-800 text-white border-slate-800' : 'border-slate-200 text-slate-600'"
                @click="mode = 'property'">Konkrét ingatlanhoz</button>
        <button type="button" class="px-3 py-1.5 rounded-lg text-sm font-semibold border"
                :class="mode === 'free' ? 'bg-slate-800 text-white border-slate-800' : 'border-slate-200 text-slate-600'"
                @click="mode = 'free'">Szabad paraméteres tervezés (Csak úgy)</button>
      </div>

      <div v-if="mode === 'property'">
        <label class="block text-xs text-slate-500 mb-1 font-medium">Mentett hirdetés</label>
        <select v-model="selectedId" class="w-full border border-slate-200 rounded-lg px-3 py-2 text-sm bg-white">
          <option value="">Válasszon ingatlant…</option>
          <option v-for="p in properties" :key="p.id" :value="p.id">
            {{ p.location || p.id }} — {{ p.latestPrice || 'ár nélkül' }}
          </option>
        </select>
      </div>

      <div class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <MoneyField label="Vételár (Ft)" v-model="form.propertyPrice" />
        <label class="block text-xs text-slate-500 font-medium">Alapterület (m²)
          <input type="number" min="0" v-model.number="form.floorAreaSqm"
                 class="mt-1 w-full border border-slate-200 rounded-lg px-3 py-2 text-sm" />
        </label>
        <label class="block text-xs text-slate-500 font-medium">Típus
          <select v-model="form.propertyType" class="mt-1 w-full border border-slate-200 rounded-lg px-3 py-2 text-sm bg-white">
            <option value="FLAT">Lakás</option>
            <option value="HOUSE">Ház</option>
          </select>
        </label>
        <label class="block text-xs text-slate-500 font-medium">Energetika
          <input v-model="form.energyRating" placeholder="pl. A+"
                 class="mt-1 w-full border border-slate-200 rounded-lg px-3 py-2 text-sm" />
        </label>
      </div>

      <div class="flex flex-wrap gap-4 text-sm text-slate-600">
        <label class="flex items-center gap-2"><input type="checkbox" class="rounded" v-model="form.isNewBuild" /> Új építésű</label>
        <label class="flex items-center gap-2"><input type="checkbox" class="rounded" v-model="form.isPreferredRuralSettlement" /> Preferált kistelepülés (Falusi CSOK)</label>
        <label class="flex items-center gap-2"><input type="checkbox" class="rounded" v-model="form.isFirstHome" /> Első közös lakás</label>
      </div>
    </div>

    <div class="bg-white rounded-2xl shadow p-6 space-y-4">
      <h3 class="font-semibold text-slate-700">Háztartás és önerő</h3>
      <p class="text-sm text-slate-500">
        Saját megtakarítás {{ fmt(defaults?.userCurrentSavings) }}
        + párod fix hozzájárulása {{ fmt(defaults?.partnerFixedContribution) }}
        + Fundamenta {{ fmt(defaults?.fundamentaAmount) }}
        = <strong>{{ fmt(defaults?.availableCashEquity) }}</strong> összes önerő
      </p>
      <div class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <MoneyField label="Felhasznált önerő (Ft)" v-model="form.availableCashEquity" />
        <MoneyField label="Nettó háztartási jövedelem (Ft/hó)" v-model="form.netMonthlyIncome" />
        <MoneyField label="Meglévő törlesztő (Ft/hó)" v-model="form.existingMonthlyDebt" />
        <label class="block text-xs text-slate-500 font-medium">Futamidő (év)
          <input type="number" min="5" max="30" v-model.number="form.preferredTermYears"
                 class="mt-1 w-full border border-slate-200 rounded-lg px-3 py-2 text-sm" />
        </label>
        <label class="block text-xs text-slate-500 font-medium">Saját életkor
          <input type="number" v-model.number="form.applicantAge" class="mt-1 w-full border border-slate-200 rounded-lg px-3 py-2 text-sm" />
        </label>
        <label class="block text-xs text-slate-500 font-medium">Párod életkora
          <input type="number" v-model.number="form.partnerAge" class="mt-1 w-full border border-slate-200 rounded-lg px-3 py-2 text-sm" />
        </label>
        <label class="block text-xs text-slate-500 font-medium">Meglévő gyermekek
          <input type="number" min="0" v-model.number="form.existingChildren" class="mt-1 w-full border border-slate-200 rounded-lg px-3 py-2 text-sm" />
        </label>
        <label class="block text-xs text-slate-500 font-medium">Tervezett gyermekek
          <select :value="plannedChildren" class="mt-1 w-full border border-slate-200 rounded-lg px-3 py-2 text-sm bg-white"
                  @change="$emit('update:plannedChildren', Number($event.target.value))">
            <option :value="0">0</option>
            <option :value="1">1</option>
            <option :value="2">2</option>
            <option :value="3">3</option>
          </select>
        </label>
        <label class="block text-xs text-slate-500 font-medium">Piaci kamat (%)
          <input type="number" step="0.05" v-model.number="form.marketInterestRate"
                 class="mt-1 w-full border border-slate-200 rounded-lg px-3 py-2 text-sm" />
        </label>
      </div>
      <label class="flex items-start gap-3 text-sm text-slate-600">
        <input type="checkbox" class="mt-1 rounded" :checked="assumeMarried"
               @change="$emit('update:assumeMarried', $event.target.checked)" />
        <span>
          <span class="font-medium">Házasságkötéssel számolva a vásárláskor</span>
          <span class="block text-xs text-slate-400">A mentett profil házas állapota nem változik. Jelenleg: {{ defaults?.married ? 'házasok' : 'nem házasok' }}.</span>
        </span>
      </label>
      <button type="button" @click="run" :disabled="loading"
              class="px-5 py-2.5 bg-slate-800 text-white rounded-xl text-sm font-semibold disabled:opacity-40">
        {{ loading ? 'Számítás…' : 'Melyik hitelkonstrukció a legjobb?' }}
      </button>
    </div>

    <div v-if="result?.warnings?.length" class="rounded-2xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900 space-y-1">
      <p v-for="(w, i) in result.warnings" :key="i">{{ w }}</p>
      <p v-if="result.maxAffordablePropertyPrice">
        JTM szerint még elérhető ár: <strong>{{ fmt(result.maxAffordablePropertyPrice) }}</strong>
      </p>
    </div>

    <div v-if="result" class="grid grid-cols-1 xl:grid-cols-3 gap-4">
      <article v-for="(s, i) in result.strategies" :key="i"
               class="bg-white rounded-2xl shadow p-5 space-y-3 border-2"
               :class="s.recommended ? 'border-emerald-500' : 'border-transparent'">
        <div class="flex flex-wrap gap-2">
          <span v-if="s.recommended" class="text-xs font-bold bg-emerald-600 text-white rounded-full px-2 py-0.5">Legjobb konstrukció</span>
          <span class="text-xs font-semibold bg-slate-100 text-slate-600 rounded-full px-2 py-0.5">{{ s.badgeText }}</span>
          <span v-if="s.requiresMarriage" class="text-xs font-semibold bg-amber-100 text-amber-800 rounded-full px-2 py-0.5">Házasságkötés szükséges</span>
        </div>
        <h3 class="font-bold text-slate-800">{{ s.strategyName }}</h3>
        <p class="text-sm text-slate-500">1. év: <strong class="text-slate-800">{{ fmt(s.totalMonthlyPaymentYear1) }}</strong> / hó</p>
        <p class="text-sm text-slate-500">2. évtől: <strong class="text-emerald-700">{{ fmt(s.totalMonthlyPaymentPostYear1) }}</strong> / hó</p>
        <p class="text-sm text-slate-500">Készpénz a vásárláskor: {{ fmt(s.requiredCashDownPayment) }}</p>
        <p v-if="Number(s.transferTaxSaved) > 0" class="text-sm text-emerald-700 font-medium">
          Illetékmegtakarítás: {{ fmt(s.transferTaxSaved) }} (4%)
        </p>
        <p v-if="Number(s.expectedPrincipalForgiveness) > 0" class="text-sm text-emerald-700">
          Várható tőkeelengedés: {{ fmt(s.expectedPrincipalForgiveness) }}
        </p>
        <div>
          <div class="flex justify-between text-xs text-slate-500 mb-1">
            <span>JTM {{ Number(s.jtmRatioPercent).toFixed(1) }}%</span>
            <span>{{ s.jtmCompliant ? 'belefér' : 'túllépi' }}</span>
          </div>
          <div class="h-2 bg-slate-100 rounded-full overflow-hidden">
            <div class="h-full rounded-full" :style="{ width: Math.min(Number(s.jtmRatioPercent), 100) + '%' }"
                 :class="jtmBar(s)" />
          </div>
        </div>
        <ul class="text-xs text-slate-500 space-y-1">
          <li v-for="c in s.components" :key="c.loanType">
            {{ c.loanTypeName }}: {{ fmt(c.approvedAmount) }} · {{ c.interestRatePercent }}%
          </li>
        </ul>
        <p v-for="(n, ni) in s.eligibilityNotes" :key="'n'+ni" class="text-xs text-slate-400">{{ n }}</p>
        <p v-for="(w, wi) in s.warnings" :key="'w'+wi" class="text-xs text-red-600">{{ w }}</p>
        <p v-if="s.maxAffordablePropertyPrice" class="text-xs text-red-700">
          Max. még vállalható ár: {{ fmt(s.maxAffordablePropertyPrice) }}
        </p>
      </article>
      <p v-if="!result.strategies?.length" class="text-sm text-slate-500 xl:col-span-3">
        Ezekkel a számokkal nincs javasolható, szabályos konstrukció.
      </p>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, watch, onMounted, defineComponent, h } from 'vue'
import { loanApi, propertyApi } from '../../api/index.js'
import { formatNum, parseNum } from '../../utils/numberFormat.js'

const props = defineProps({
  defaults: { type: Object, default: null },
  propertyId: { type: String, default: '' },
  assumeMarried: { type: Boolean, default: false },
  plannedChildren: { type: Number, default: 0 },
})
defineEmits(['update:assumeMarried', 'update:plannedChildren'])

const MoneyField = defineComponent({
  props: ['label', 'modelValue'],
  emits: ['update:modelValue'],
  setup(p, { emit }) {
    return () => h('label', { class: 'block text-xs text-slate-500 font-medium' }, [
      p.label,
      h('input', {
        class: 'mt-1 w-full border border-slate-200 rounded-lg px-3 py-2 text-sm',
        inputmode: 'numeric',
        value: formatNum(p.modelValue),
        onInput: (e) => emit('update:modelValue', parseNum(e.target.value)),
      }),
    ])
  },
})

const mode = ref('free')
const properties = ref([])
const selectedId = ref('')
const loading = ref(false)
const result = ref(null)
const filled = ref(false)

const form = reactive({
  propertyPrice: null,
  floorAreaSqm: null,
  propertyType: 'FLAT',
  isNewBuild: false,
  isPreferredRuralSettlement: false,
  energyRating: '',
  availableCashEquity: null,
  netMonthlyIncome: null,
  existingMonthlyDebt: null,
  applicantAge: 30,
  partnerAge: 26,
  existingChildren: 0,
  isFirstHome: true,
  preferredTermYears: 25,
  marketInterestRate: 6.75,
})

watch(() => props.defaults, (d) => {
  if (!d || filled.value) return
  form.availableCashEquity = num(d.availableCashEquity)
  form.netMonthlyIncome = num(d.netHouseholdIncome)
  form.existingMonthlyDebt = num(d.existingMonthlyDebt)
  form.applicantAge = d.applicantAge ?? 30
  form.partnerAge = d.partnerAge ?? 26
  form.existingChildren = d.existingChildren ?? 0
  form.isFirstHome = d.firstHome !== false
  filled.value = true
}, { immediate: true })

watch(() => props.propertyId, (id) => {
  if (!id) return
  mode.value = 'property'
  selectedId.value = id
}, { immediate: true })

watch(selectedId, () => {
  const listing = properties.value.find(p => p.id === selectedId.value)
  if (!listing) return
  form.propertyPrice = parsePrice(listing.latestPrice)
  const sqm = parseSqm(listing.size)
  form.floorAreaSqm = sqm ? Math.round(sqm) : null
})

onMounted(async () => {
  try {
    const res = await propertyApi.getActive()
    properties.value = res.data.data ?? []
    if (selectedId.value) {
      const listing = properties.value.find(p => p.id === selectedId.value)
      if (listing) {
        form.propertyPrice = parsePrice(listing.latestPrice)
        const sqm = parseSqm(listing.size)
        form.floorAreaSqm = sqm ? Math.round(sqm) : null
      }
    }
  } catch { /* toast */ }
})

async function run() {
  loading.value = true
  try {
    const res = await loanApi.recommend({
      propertyId: mode.value === 'property' ? (selectedId.value || null) : null,
      propertyPrice: form.propertyPrice,
      floorAreaSqm: form.floorAreaSqm,
      propertyType: form.propertyType,
      isNewBuild: form.isNewBuild,
      isPreferredRuralSettlement: form.isPreferredRuralSettlement,
      energyRating: form.energyRating || null,
      availableCashEquity: form.availableCashEquity,
      netMonthlyIncome: form.netMonthlyIncome,
      existingMonthlyDebt: form.existingMonthlyDebt,
      assumeMarriedAtPurchase: props.assumeMarried,
      isMarried: !!props.defaults?.married,
      applicantAge: form.applicantAge,
      partnerAge: form.partnerAge,
      existingChildren: form.existingChildren,
      plannedChildren: props.plannedChildren,
      isFirstHome: form.isFirstHome,
      preferredTermYears: form.preferredTermYears,
      marketInterestRate: form.marketInterestRate,
    })
    result.value = res.data.data
  } finally {
    loading.value = false
  }
}

function jtmBar(strategy) {
  const pct = Number(strategy.jtmRatioPercent)
  if (!strategy.jtmCompliant || pct > 60) return 'bg-red-500'
  if (pct >= 50) return 'bg-amber-400'
  return 'bg-emerald-500'
}
function num(v) { return v == null ? null : Number(v) }
function fmt(v) {
  if (v == null || v === '') return '–'
  return new Intl.NumberFormat('hu-HU', { maximumFractionDigits: 0 }).format(Number(v)) + ' Ft'
}
function parsePrice(str) {
  if (!str) return null
  const mFt = str.match(/([\d\s]+[,.]?\d*)\s*M\s*Ft/i)
  if (mFt) {
    const n = parseFloat(mFt[1].replace(/\s/g, '').replace(',', '.'))
    return Number.isNaN(n) ? null : Math.round(n * 1_000_000)
  }
  const digits = parseInt(String(str).replace(/[\s\u00a0\u202f]/g, '').replace(/\D/g, ''), 10)
  return Number.isNaN(digits) ? null : digits
}
function parseSqm(str) {
  if (!str) return null
  const m = str.match(/(\d+(?:[.,]\d+)?)\s*(m²|m2|négyzetméter)/i)
  if (m) return parseFloat(m[1].replace(',', '.'))
  const d = str.match(/^(\d+(?:[.,]\d+)?)/)
  return d ? parseFloat(d[1].replace(',', '.')) : null
}
</script>
