<template>
  <div class="space-y-6">
    <div class="bg-white rounded-2xl shadow p-6 space-y-5">
      <h3 class="font-semibold text-slate-700">Albérlet, megtakarítás, célzott ingatlan</h3>
      <div class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <div class="sm:col-span-2 lg:col-span-4 space-y-2">
          <p class="text-xs font-medium text-slate-500">Bérleti díj lépcsők, rezsi nélkül</p>
          <div v-for="(step, i) in form.rentSteps" :key="i" class="flex flex-wrap items-end gap-2">
            <label class="text-xs text-slate-500">
              Ettől a hónaptól
              <input type="month" v-model="step.fromYearMonth"
                     class="mt-1 block border border-slate-200 rounded-lg px-3 py-2 text-sm" />
            </label>
            <label class="text-xs text-slate-500">
              Bérleti díj (Ft)
              <input inputmode="numeric" :value="formatNum(step.monthlyRent)"
                     class="mt-1 block border border-slate-200 rounded-lg px-3 py-2 text-sm w-36"
                     @input="step.monthlyRent = parseNum($event.target.value)" />
            </label>
            <button type="button" class="text-xs text-slate-400 hover:text-red-600 px-2 py-2"
                    @click="form.rentSteps.splice(i, 1)">Törlés</button>
          </div>
          <button type="button" class="text-xs font-semibold text-slate-600"
                  @click="form.rentSteps.push({ fromYearMonth: '', monthlyRent: null })">+ Új lépcső</button>
          <p class="text-[11px] text-slate-400">Ha van kitöltött lépcső, az éves drágulás csúszka nem számít. Az utolsó díj utána sem nő tovább.</p>
        </div>
        <MoneyField label="Rezsi albérletben (Ft/hó)" v-model="form.currentMonthlyRentUtilities" />
        <label class="block text-xs text-slate-500 font-medium" :class="hasRentSteps ? 'opacity-40' : ''">
          Albérlet éves drágulása: {{ form.annualRentInflationPercent }}%
          <input type="range" min="0" max="12" step="0.5" v-model.number="form.annualRentInflationPercent"
                 :disabled="hasRentSteps" class="mt-2 w-full" />
        </label>
        <MoneyField label="Saját jelenlegi megtakarítás (Ft)" v-model="form.userCurrentSavings" />
        <MoneyField label="Saját havi megtakarítás (Ft)" v-model="form.userMonthlySavingsContribution" />
        <MoneyField label="Párod fix hozzájárulása (Ft)" v-model="form.partnerFixedContribution" />
        <label class="block text-xs text-slate-500 font-medium"
               title="Éves nettó hozam, amivel a saját megtakarításod kamatozik, amíg albérletben vársz. A 6% nem havonta 6%, hanem évente 6%, havonta elosztva.">
          Várható éves hozam: {{ form.annualSavingsYieldPercent }}%
          <input type="range" min="0" max="15" step="0.5" v-model.number="form.annualSavingsYieldPercent"
                 title="Éves hozam, havonta kamatosítva. Nem havi kamat."
                 class="mt-2 w-full" />
          <span class="block text-[11px] font-normal text-slate-400 mt-1">Éves százalék, havonta kamatozik.</span>
        </label>
        <MoneyField label="Ingatlan ára most (Ft)" v-model="form.currentPropertyPrice" />
        <label class="block text-xs text-slate-500 font-medium"
               title="Az ingatlan árának éves növekedése. Évente 4,5% körülbelül havi 0,37%, nem havi 4,5%.">
          Éves árnövekedés: {{ form.annualPropertyAppreciationPercent }}%
          <input type="range" min="0" max="12" step="0.5" v-model.number="form.annualPropertyAppreciationPercent"
                 title="Éves árnövekedés, havonta elosztva. Nem havi drágulás."
                 class="mt-2 w-full" />
          <span class="block text-[11px] font-normal text-slate-400 mt-1">Éves százalék, havonta elosztva.</span>
        </label>
        <MoneyField label="Rezsi saját ingatlanban (Ft/hó)" v-model="form.ownedMonthlyUtilities" />
        <label class="block text-xs text-slate-500 font-medium">Karbantartás évente: {{ form.annualMaintenancePercent }}%
          <input type="range" min="0" max="2" step="0.1" v-model.number="form.annualMaintenancePercent" class="mt-2 w-full" />
        </label>
        <label class="block text-xs text-slate-500 font-medium">Vizsgált időtáv: {{ form.horizonYears }} év
          <input type="range" min="10" max="25" step="1" v-model.number="form.horizonYears" class="mt-2 w-full" />
        </label>
      </div>
      <div class="flex flex-wrap gap-4 text-sm text-slate-600">
        <label class="flex items-center gap-2">
          <input type="checkbox" class="rounded" :checked="assumeMarried"
                 @change="$emit('update:assumeMarried', $event.target.checked)" />
          Házasságkötéssel számolva
        </label>
        <label class="flex items-center gap-2">Tervezett gyermekek
          <select :value="plannedChildren" class="border border-slate-200 rounded-lg px-2 py-1 text-sm bg-white"
                  @change="$emit('update:plannedChildren', Number($event.target.value))">
            <option :value="0">0</option><option :value="1">1</option>
            <option :value="2">2</option><option :value="3">3</option>
          </select>
        </label>
        <label class="flex items-center gap-2"><input type="checkbox" class="rounded" v-model="form.isNewBuild" /> Új építésű</label>
        <label class="flex items-center gap-2"><input type="checkbox" class="rounded" v-model="form.isFirstHome" /> Első lakás</label>
        <label class="flex items-center gap-2"><input type="checkbox" class="rounded" v-model="form.isPreferredRuralSettlement" /> Falusi CSOK település</label>
      </div>
      <button type="button" @click="run" :disabled="loading"
              class="px-5 py-2.5 bg-slate-800 text-white rounded-xl text-sm font-semibold disabled:opacity-40">
        {{ loading ? 'Szimuláció…' : 'Mikor érdemes váltani?' }}
      </button>
    </div>

    <div v-if="result?.cliffAlerts?.length" class="rounded-2xl border border-red-200 bg-red-50 p-4 text-sm text-red-800 space-y-1">
      <p class="font-semibold">Támogatási plafon vagy életkori határ</p>
      <p v-for="(c, i) in result.cliffAlerts" :key="i">{{ c.message }}</p>
    </div>

    <div v-if="result" class="space-y-4">
      <div class="bg-white rounded-2xl shadow p-5">
        <p class="text-xs uppercase tracking-wide text-slate-400 font-semibold">Optimális váltási időpont</p>
        <p class="text-lg font-bold text-slate-800 mt-2">{{ result.optimalPurchaseDateLabel }}</p>
        <p class="text-sm text-slate-500 mt-2">{{ result.optimalExplanation }}</p>
      </div>
      <div class="grid grid-cols-1 lg:grid-cols-3 gap-4">
        <div class="bg-white rounded-2xl shadow p-5">
          <p class="text-xs uppercase tracking-wide text-slate-400 font-semibold">Mikor éri meg a saját lakás a kidobott pénz alapján</p>
          <p class="text-lg font-bold text-slate-800 mt-2">{{ monthText(result.unrecoverableCostParityMonth) }}</p>
          <p class="text-sm text-slate-500 mt-2">Az albérleti díj ettől fogva több, mint a kamat, a karbantartás és az illeték együtt. A törlesztő tőkerésze nem kiadás: az a lakásodba épül, akkor is, ha a bank még a tulajdonlapon van.</p>
        </div>
        <div class="bg-white rounded-2xl shadow p-5">
          <p class="text-xs uppercase tracking-wide text-slate-400 font-semibold">Mikor lesz olcsóbb a havi számla</p>
          <p class="text-lg font-bold text-slate-800 mt-2">{{ monthText(result.monthlyCashFlowParityMonth) }}</p>
          <p class="text-sm text-slate-500 mt-2">A teljes törlesztő, a saját rezsi és a karbantartás együtt ekkor csökken az albérlet és a rezsije alá. Ez később jön, mert a törlesztő fix, a bérleti díj viszont nő. Ha az albérlet nagyon olcsó, lehet, hogy a táv végéig nem.</p>
        </div>
        <div class="bg-white rounded-2xl shadow p-5">
          <p class="text-xs uppercase tracking-wide text-slate-400 font-semibold">Mikor lesz nagyobb a vagyonod, mint albérletben</p>
          <p class="text-lg font-bold text-slate-800 mt-2">{{ monthText(result.immediateBuyBreakEvenMonth) }}</p>
          <p class="text-sm text-slate-500 mt-2">A mostani vásárlás vagyona (lakás értéke mínusz fennálló hitel, plusz a megmaradt megtakarítás) ekkor haladja meg azt, ha végig albérletben maradsz és a pénzt befekteted.</p>
        </div>
      </div>
    </div>

    <p v-if="result && Number(result.rentAlreadyPaid) > 0"
       class="rounded-2xl border border-slate-200 bg-slate-50 px-5 py-4 text-sm text-slate-600">
      A bérleti lépcsők kezdete óta albérletre már <strong class="text-slate-800">{{ fmt(result.rentAlreadyPaid) }}</strong> ment el, rezsi nélkül.
      Ez akkor is elveszett, ha most veszel, és akkor is, ha maradsz. A rezsi nincs benne, mert saját lakásban is lenne rezsid.
    </p>

    <div v-if="result" class="bg-white rounded-2xl shadow p-6 space-y-3">
      <h3 class="font-semibold text-slate-700">Várakozás hatása hónapról hónapra (0–60 hónap)</h3>
      <p class="text-xs text-slate-400">Kattints egy hónapra: megmutatja, mennyi lenne akkor az albérlet, és mennyi a törlesztő, ha akkor veszel.</p>
      <div class="h-80">
        <Line :data="timingChart" :options="timingOptions" />
      </div>
      <div v-if="timingPick" class="rounded-xl bg-slate-50 border border-slate-200 p-4 text-sm space-y-1">
        <p class="font-semibold text-slate-800">Ha ekkor veszel: {{ timingPick.dateLabel }}</p>
        <p>Albérlet + rezsi ebben a hónapban: <strong>{{ fmt(timingPick.rentPlusUtilities) }}</strong></p>
        <p>Havi törlesztő vásárlás után: <strong>{{ fmt(timingPick.monthlyMortgagePayment) }}</strong></p>
        <p class="text-slate-500">Ingatlanár {{ fmt(timingPick.projectedPropertyPrice) }}, önerő {{ fmt(timingPick.projectedTotalEquity) }}, szükséges hitel {{ fmt(timingPick.requiredLoanAmount) }}.</p>
        <p v-if="timingPick.cliffWarningMessage" class="text-amber-800">{{ timingPick.cliffWarningMessage }}</p>
      </div>
    </div>

    <div v-if="result" class="bg-white rounded-2xl shadow p-6 space-y-3">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <h3 class="font-semibold text-slate-700">Nettó vagyon és havi kiadás alakulása</h3>
        <div class="flex gap-2">
          <button type="button" class="px-3 py-1 rounded-lg text-xs font-semibold border"
                  :class="chartMode === 'worth' ? 'bg-slate-800 text-white border-slate-800' : 'border-slate-200'"
                  @click="chartMode = 'worth'">Nettó vagyon (Ft)</button>
          <button type="button" class="px-3 py-1 rounded-lg text-xs font-semibold border"
                  :class="chartMode === 'outflow' ? 'bg-slate-800 text-white border-slate-800' : 'border-slate-200'"
                  @click="chartMode = 'outflow'">Havi kiadás (Ft/hó)</button>
          <button type="button" class="px-3 py-1 rounded-lg text-xs font-semibold border"
                  :class="chartMode === 'sunk' ? 'bg-slate-800 text-white border-slate-800' : 'border-slate-200'"
                  @click="chartMode = 'sunk'">Elveszett pénz</button>
        </div>
      </div>
      <p v-if="chartMode === 'sunk'" class="text-xs text-slate-500">
        A havi törlesztő lehet magasabb, mint az albérlet, és közben az albérlet sora még mindig a nagyobb veszteség, mert a bérlemény soha nem lesz a tiéd. A tőke nem veszteség: az a lakásodba épül.
      </p>
      <p v-else class="text-xs text-slate-400">Kattints egy hónapra: az albérlet számlája mellett látod a törlesztőt, és hogy abból mennyi kamat (elvész) és mennyi tőke (a tiéd marad).</p>
      <div class="h-80">
        <Line :data="wealthChart" :options="wealthOptions" />
      </div>
      <div v-if="wealthPick" class="rounded-xl bg-slate-50 border border-slate-200 p-4 text-sm space-y-1">
        <p class="font-semibold text-slate-800">A {{ wealthPick.month }}. hónapban, ha most veszel</p>
        <p>Albérlet + rezsi: <strong>{{ fmt(wealthPick.rentOnlyMonthlyOutflow) }}</strong></p>
        <template v-if="mortgageOf(wealthPick) > 0">
          <p>Törlesztő: <strong>{{ fmt(mortgageOf(wealthPick)) }}</strong></p>
          <p>Ebből kamat, ez elvész: <strong>{{ fmt(wealthPick.buyNowInterest) }}</strong></p>
          <p>Ebből tőke, ez a lakásodba épül: <strong class="text-emerald-700">{{ fmt(wealthPick.buyNowPrincipal) }}</strong></p>
          <p>Saját rezsi és karbantartás: {{ fmt(upkeepOf(wealthPick)) }}</p>
          <p>Teljes havi kiadás tulajdonosként: <strong>{{ fmt(wealthPick.buyNowMonthlyOutflow) }}</strong></p>
        </template>
        <p v-else class="text-slate-500">Ebben a hónapban még az albérletet fizeted. A törlesztő a vásárlást követő hónaptól indul.</p>
      </div>
    </div>

    <div v-if="milestones.length" class="bg-white rounded-2xl shadow overflow-hidden">
      <button type="button" class="w-full flex items-center justify-between px-6 py-4 text-sm font-semibold text-slate-700"
              @click="tableOpen = !tableOpen">
        Havi mérföldkövek
        <span>{{ tableOpen ? '▴' : '▾' }}</span>
      </button>
      <div v-show="tableOpen" class="overflow-x-auto">
        <table class="w-full text-xs">
          <thead class="bg-slate-50 text-slate-500">
            <tr>
              <th class="px-3 py-2 text-left">Hónap</th>
              <th class="px-3 py-2 text-right">Önerő</th>
              <th class="px-3 py-2 text-right">Ingatlanár</th>
              <th class="px-3 py-2 text-right">Hitel</th>
              <th class="px-3 py-2 text-right">Törlesztő</th>
              <th class="px-3 py-2 text-left">Támogatás</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in milestones" :key="row.waitMonths" class="border-t border-slate-100">
              <td class="px-3 py-2">{{ row.dateLabel }}</td>
              <td class="px-3 py-2 text-right">{{ fmt(row.projectedTotalEquity) }}</td>
              <td class="px-3 py-2 text-right">{{ fmt(row.projectedPropertyPrice) }}</td>
              <td class="px-3 py-2 text-right">{{ fmt(row.requiredLoanAmount) }}</td>
              <td class="px-3 py-2 text-right">{{ fmt(row.monthlyMortgagePayment) }}</td>
              <td class="px-3 py-2">{{ row.isSubsidyEligible ? 'elérhető' : 'nem elérhető' }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, computed, watch, onMounted, defineComponent, h } from 'vue'
import { Line } from 'vue-chartjs'
import {
  Chart as ChartJS, CategoryScale, LinearScale, PointElement, LineElement, Tooltip, Legend, Filler,
} from 'chart.js'
import { loanApi, propertyApi } from '../../api/index.js'
import { formatNum, parseNum } from '../../utils/numberFormat.js'

ChartJS.register(CategoryScale, LinearScale, PointElement, LineElement, Tooltip, Legend, Filler)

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

const loading = ref(false)
const result = ref(null)
const timingPick = ref(null)
const wealthPick = ref(null)
const chartMode = ref('worth')
const tableOpen = ref(false)
const filled = ref(false)
const form = reactive({
  currentMonthlyRent: 110000,
  currentMonthlyRentUtilities: 20000,
  annualRentInflationPercent: 5,
  rentSteps: [
    { fromYearMonth: '2024-03', monthlyRent: 110000 },
    { fromYearMonth: '2026-07', monthlyRent: 120000 },
    { fromYearMonth: '2027-01', monthlyRent: 150000 },
  ],
  userCurrentSavings: null,
  userMonthlySavingsContribution: null,
  partnerFixedContribution: null,
  annualSavingsYieldPercent: 6,
  currentPropertyPrice: null,
  annualPropertyAppreciationPercent: 4.5,
  ownedMonthlyUtilities: 45000,
  annualMaintenancePercent: 0.5,
  horizonYears: 15,
  isNewBuild: false,
  isFirstHome: true,
  isPreferredRuralSettlement: false,
  floorAreaSqm: null,
  propertyType: 'FLAT',
  energyRating: '',
})

watch(() => props.defaults, (d) => {
  if (!d || filled.value) return
  form.userCurrentSavings = num(d.userCurrentSavings)
  form.userMonthlySavingsContribution = num(d.userMonthlySavingsContribution)
  form.partnerFixedContribution = num(d.partnerFixedContribution)
  form.annualSavingsYieldPercent = Number(d.annualSavingsYieldPercent ?? 6)
  form.isFirstHome = d.firstHome !== false
  filled.value = true
}, { immediate: true })

watch(() => props.propertyId, (id) => { if (id) loadProperty(id) }, { immediate: true })
onMounted(() => { if (props.propertyId) loadProperty(props.propertyId) })

async function loadProperty(id) {
  try {
    const res = await propertyApi.getActive()
    const listing = (res.data.data ?? []).find(p => p.id === id)
    if (!listing) return
    form.currentPropertyPrice = parsePrice(listing.latestPrice)
    const sqm = parseSqm(listing.size)
    form.floorAreaSqm = sqm ? Math.round(sqm) : null
  } catch { /* toast */ }
}

async function run() {
  loading.value = true
  timingPick.value = null
  wealthPick.value = null
  try {
    const d = props.defaults
    const res = await loanApi.rentVsBuy({
      propertyId: props.propertyId || null,
      currentMonthlyRent: form.currentMonthlyRent,
      currentMonthlyRentUtilities: form.currentMonthlyRentUtilities,
      annualRentInflationPercent: hasRentSteps.value ? null : form.annualRentInflationPercent,
      rentSteps: form.rentSteps
        .filter(step => step.fromYearMonth && step.monthlyRent != null)
        .map(step => ({ fromYearMonth: step.fromYearMonth, monthlyRent: step.monthlyRent })),
      userCurrentSavings: form.userCurrentSavings,
      partnerFixedContribution: form.partnerFixedContribution,
      userMonthlySavingsContribution: form.userMonthlySavingsContribution,
      annualSavingsYieldPercent: form.annualSavingsYieldPercent,
      currentPropertyPrice: form.currentPropertyPrice,
      annualPropertyAppreciationPercent: form.annualPropertyAppreciationPercent,
      ownedMonthlyUtilities: form.ownedMonthlyUtilities,
      annualMaintenancePercent: form.annualMaintenancePercent,
      applicantAge: d?.applicantAge ?? 30,
      partnerAge: d?.partnerAge ?? 26,
      assumeMarriedAtPurchase: props.assumeMarried,
      isMarried: !!d?.married,
      existingChildren: d?.existingChildren ?? 0,
      plannedChildren: props.plannedChildren,
      isFirstHome: form.isFirstHome,
      propertyType: form.propertyType,
      isNewBuild: form.isNewBuild,
      floorAreaSqm: form.floorAreaSqm,
      isPreferredRuralSettlement: form.isPreferredRuralSettlement,
      energyRating: form.energyRating || null,
      netMonthlyIncome: num(d?.netHouseholdIncome),
      existingMonthlyDebt: num(d?.existingMonthlyDebt),
      evaluationHorizonMonths: form.horizonYears * 12,
      maxWaitMonthsToSimulate: 60,
    })
    result.value = res.data.data
  } finally {
    loading.value = false
  }
}

const milestones = computed(() => {
  const rows = result.value?.timingComparisonSeries ?? []
  return [0, 3, 6, 12, 18, 24, 36, 48, 60]
    .map(m => rows.find(r => r.waitMonths === m))
    .filter(Boolean)
})

const timingChart = computed(() => {
  const rows = result.value?.timingComparisonSeries ?? []
  const line = (label, key, color, axis) => ({
    label, data: rows.map(r => num(r[key])), borderColor: color, backgroundColor: color,
    yAxisID: axis, tension: 0.25, pointRadius: 0, pointHitRadius: 14, borderWidth: 2,
  })
  return {
    labels: rows.map(r => String(r.waitMonths)),
    datasets: [
      line('Önerő', 'projectedTotalEquity', '#059669', 'y'),
      line('Ingatlanár', 'projectedPropertyPrice', '#334155', 'y'),
      line('Szükséges hitel', 'requiredLoanAmount', '#d97706', 'y'),
      line('Vagyon a táv végén', 'terminalNetWorthAtHorizon', '#4f46e5', 'y1'),
    ],
  }
})

const hasRentSteps = computed(() =>
  form.rentSteps.some(step => step.fromYearMonth && step.monthlyRent != null)
)

const wealthSample = computed(() => {
  const rows = result.value?.wealthTrajectories ?? []
  if (chartMode.value === 'sunk') return rows
  return rows.filter((r, i) => i % 3 === 0 || i === rows.length - 1)
})

const wealthChart = computed(() => {
  const sampled = wealthSample.value
  const worth = chartMode.value === 'worth'
  const sunk = chartMode.value === 'sunk'
  return {
    labels: sampled.map(r => String(r.month)),
    datasets: sunk
      ? [
          series('Jövőbeli albérlet (elvész)', sampled, 'cumulativeRentPaid', '#64748b'),
          series('Kamat, karbantartás, illeték (elvész)', sampled, 'cumulativeOwnershipSunk', '#dc2626'),
          series('Törlesztett tőke (a tiéd marad)', sampled, 'cumulativePrincipalPaid', '#059669'),
        ]
      : [
          series('Maradsz albérletben', sampled, worth ? 'rentOnlyNetWorth' : 'rentOnlyMonthlyOutflow', '#64748b'),
          series('Vásárlás most', sampled, worth ? 'buyNowNetWorth' : 'buyNowMonthlyOutflow', '#059669'),
          series('Vásárlás az optimális hónapban', sampled, worth ? 'buyOptimalNetWorth' : 'buyOptimalMonthlyOutflow', '#4f46e5'),
        ],
  }
  function series(label, data, key, color) {
    return {
      label, data: data.map(r => num(r[key])), borderColor: color,
      tension: 0.2, pointRadius: 0, pointHitRadius: 14, borderWidth: 2,
    }
  }
})

const timingOptions = {
  responsive: true,
  maintainAspectRatio: false,
  interaction: { mode: 'index', intersect: false },
  onClick: (_event, elements) => {
    if (!elements?.length) return
    const row = result.value?.timingComparisonSeries?.[elements[0].index]
    if (row) timingPick.value = row
  },
  plugins: { legend: { position: 'bottom' } },
  scales: {
    y: { ticks: { callback: (v) => compact(v) } },
    y1: { position: 'right', grid: { drawOnChartArea: false }, ticks: { callback: (v) => compact(v) } },
  },
}
const wealthOptions = {
  responsive: true,
  maintainAspectRatio: false,
  interaction: { mode: 'index', intersect: false },
  onClick: (_event, elements) => {
    if (!elements?.length) return
    const row = wealthSample.value[elements[0].index]
    if (row) wealthPick.value = row
  },
  plugins: { legend: { position: 'bottom' } },
  scales: { y: { ticks: { callback: (v) => compact(v) } } },
}

function mortgageOf(row) {
  return num(row.buyNowInterest) + num(row.buyNowPrincipal)
}
function upkeepOf(row) {
  return Math.max(0, num(row.buyNowMonthlyOutflow) - mortgageOf(row))
}

function monthText(month) {
  if (month == null) return 'A vizsgált távon belül nem'
  if (month === 0) return 'Már most'
  return `${month}. hónap`
}
function num(v) { return v == null ? null : Number(v) }
function fmt(v) {
  if (v == null || v === '') return '–'
  return new Intl.NumberFormat('hu-HU', { maximumFractionDigits: 0 }).format(Number(v)) + ' Ft'
}
function compact(v) {
  const n = Number(v)
  if (Math.abs(n) >= 1_000_000) return (n / 1_000_000).toFixed(1) + ' M'
  if (Math.abs(n) >= 1_000) return Math.round(n / 1_000) + ' E'
  return String(n)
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
