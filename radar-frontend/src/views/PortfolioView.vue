<template>
  <div class="space-y-6">
    <div>
      <h2 class="text-xl font-bold text-slate-700">📊 Ingatlan megfizethetőség</h2>
      <p class="text-sm text-slate-400 mt-1">
        A tervezett megtakarítást és a hitelkombinációt egy helyen számítja ki: megmutatja, mire lesz elég egy adott célhónapra.
      </p>
    </div>

    <div class="grid grid-cols-1 xl:grid-cols-3 gap-6 items-start">

      <!-- ── BAL OSZLOP ────────────────────────────────────────────────────── -->
      <div class="xl:col-span-2 space-y-6">

        <!-- Célparaméterek -->
        <div class="bg-white rounded-2xl shadow p-6">
          <h3 class="font-semibold text-slate-600 mb-4">Célparaméterek</h3>
          <div class="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div class="sm:col-span-2">
              <label class="block text-xs text-slate-500 mb-1 font-medium">Célhónap (mikor tervez vásárolni)</label>
              <input type="month" v-model="form.targetYearMonth"
                     class="border border-slate-200 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-slate-400 w-full sm:w-auto" />
            </div>
            <Field label="Ingatlan ára (Ft)"             v-model.number="form.propertyPrice"    type="number" :format="true" />
            <Field label="Havi nettó jövedelem (Ft)"     v-model.number="form.netMonthlyIncome" type="number" :format="true" />
          </div>

          <!-- Kötvény + bónusz beállítások -->
          <div class="mt-5 pt-5 border-t border-slate-100 space-y-2.5">
            <label class="flex items-center gap-2.5 cursor-pointer select-none text-sm text-slate-600">
              <input type="checkbox" v-model="form.includeBondInterest"
                     class="h-4 w-4 rounded border-slate-300 accent-slate-700" />
              Kötvénykamat beleszámítása a vetített megtakarításba
            </label>
            <label class="flex items-center gap-2.5 cursor-pointer select-none text-sm text-slate-600">
              <input type="checkbox" v-model="form.ignoreBondFees"
                     class="h-4 w-4 rounded border-slate-300 accent-slate-700" />
              Korai kiváltási díj figyelmen kívül (díjmentes visszaváltás)
            </label>
            <label class="flex items-center gap-2.5 cursor-pointer select-none text-sm text-slate-600">
              <input type="checkbox" v-model="form.applyEmployerBonus"
                     class="h-4 w-4 rounded border-slate-300 accent-slate-700" />
              <span>
                Munkáltatói lakáscélú támogatás
                <span class="text-slate-400 text-xs ml-1">(1 M Ft/év levonva a visszafizetésből)</span>
              </span>
            </label>
          </div>
        </div>

        <!-- Hitelkonstrukciók -->
        <div>
          <h3 class="font-semibold text-slate-600 mb-3">Hitelkombináció kiválasztása</h3>
          <p class="text-xs text-slate-400 mb-3">
            A hiteleket automatikusan osztja el prioritási sorrendben: Babaváró → CSOK Plusz → Wekerle+ → Piaci. Wekerle+ mindig 5% (építés éve nincs tárolva).
            Minden hitel a fennmaradó részt fedezi törvényi maximumig.
          </p>

          <div v-if="loadingTypes" class="text-center text-slate-400 py-10 text-sm">Hitelkonstrukciók betöltése…</div>
          <div v-else-if="typeError" class="bg-red-50 border border-red-200 text-red-600 rounded-xl p-4 text-sm">{{ typeError }}</div>

          <div v-else class="space-y-3">
            <div v-for="comp in loanCards" :key="comp.code"
                 class="bg-white rounded-2xl shadow overflow-hidden border-2 transition-all duration-150"
                 :class="comp.enabled ? 'border-slate-700' : 'border-transparent'">

              <div class="flex items-start gap-4 px-6 py-4 cursor-pointer" @click="comp.enabled = !comp.enabled">
                <div class="pt-0.5 shrink-0">
                  <input type="checkbox" :checked="comp.enabled" @click.stop="comp.enabled = !comp.enabled"
                         class="h-5 w-5 rounded border-slate-300 accent-slate-700 cursor-pointer" />
                </div>
                <div class="flex-1 min-w-0">
                  <p class="font-semibold text-slate-700">{{ comp.displayName }}</p>
                  <p class="text-xs text-slate-400 mt-0.5 leading-relaxed">{{ comp.notes }}</p>
                </div>
                <div class="shrink-0 text-right text-xs text-slate-500 space-y-0.5">
                  <p class="font-semibold text-slate-700">
                    {{ comp.fixedInterestRatePercent != null ? comp.fixedInterestRatePercent + ' %' : 'Piaci kamat' }}
                  </p>
                  <p v-if="comp.maxAmount">max {{ fmtShort(comp.maxAmount) }}</p>
                  <p>max {{ comp.maxTermYears }} év</p>
                </div>
              </div>

              <transition name="slide">
                <div v-if="comp.enabled"
                     class="border-t border-slate-100 px-6 pt-4 pb-5 grid grid-cols-1 sm:grid-cols-2 gap-4 bg-slate-50/60">

                  <Field :label="`Futamidő (év, max ${comp.maxTermYears})`"
                         v-model.number="comp.termYears"
                         type="number" :placeholder="`Üres → max (${comp.maxTermYears})`" />

                  <Field v-if="comp.requiresUserRate"
                         label="Kamatláb (%) – kötelező"
                         v-model.number="comp.interestRatePercent"
                         type="number" step="0.1" placeholder="pl. 7.0" />

                  <template v-if="comp.hasChildEvents">
                    <Field v-if="comp.code === 'CSOK_PLUSZ'"
                           label="Meglévő gyermekek száma"
                           v-model.number="comp.childrenExisting"
                           type="number" placeholder="0" />
                    <Field :label="comp.code === 'BABAVARO' ? 'Vállalt gyermekek' : 'Összes gyermek (meglévő + vállalt)'"
                           v-model.number="comp.childrenUndertaken"
                           type="number" placeholder="0" />
                    <Field label="Igénylés óta született gyermekek"
                           v-model.number="comp.childrenBorn"
                           type="number" placeholder="0" />
                  </template>
                </div>
              </transition>
            </div>
          </div>
        </div>

        <!-- Calculate -->
        <div class="flex gap-3">
          <button @click="calculate" :disabled="calculating || !canCalculate"
                  class="flex-1 py-3 bg-slate-800 text-white rounded-xl text-sm font-semibold
                         hover:bg-slate-700 disabled:opacity-40 disabled:cursor-not-allowed transition-colors">
            {{ calculating ? '⏳ Számítás folyamatban…' : '⚡ Megfizethetőség kiszámítása' }}
          </button>
          <button @click="resetForm"
                  class="px-5 py-3 border border-slate-200 text-slate-500 rounded-xl text-sm hover:bg-slate-50 transition-colors">
            Törlés
          </button>
        </div>

        <p v-if="calcError" class="text-red-500 text-sm bg-red-50 border border-red-200 rounded-xl px-4 py-3">
          {{ calcError }}
        </p>
      </div>

      <!-- ── RIGHT COLUMN: results ──────────────────────────────────────────── -->
      <div class="xl:sticky xl:top-6 space-y-4">
        <div class="bg-white rounded-2xl shadow p-6">
          <h3 class="font-semibold text-slate-600 mb-4">Eredmények</h3>

          <div v-if="!result" class="flex flex-col items-center justify-center py-12 text-center">
            <p class="text-3xl mb-2">🎯</p>
            <p class="text-slate-400 text-sm">Adja meg a célparamétereket, válasszon hiteleket, és kattintson a <strong>Kiszámítása</strong> gombra.</p>
          </div>

          <div v-else class="space-y-5">

            <!-- Savings projection breakdown -->
            <div class="rounded-xl bg-emerald-50 border border-emerald-200 p-4 space-y-1.5 text-xs">
              <p class="font-semibold text-emerald-800 text-sm mb-2">
                💰 Megtakarítás {{ form.targetYearMonth }}-ra
              </p>
              <div class="flex justify-between text-slate-600">
                <span>Jelenlegi megtakarítás</span>
                <span class="font-medium">{{ fmt(result.savings.currentSavings) }}</span>
              </div>
              <div class="flex justify-between text-slate-600">
                <span>Havi felhalmozás ({{ result.savings.monthsAccumulated }} hó)</span>
                <span class="font-medium text-emerald-700">+ {{ fmt(result.savings.monthlySavingsTotal) }}</span>
              </div>
              <div v-if="result.savings.partnerContribution" class="flex justify-between text-slate-600">
                <span>Partner hozzájárulás</span>
                <span class="font-medium text-emerald-700">+ {{ fmt(result.savings.partnerContribution) }}</span>
              </div>
              <div v-if="result.savings.fundamentaAmount" class="flex justify-between text-slate-600">
                <span>Fundamenta</span>
                <span class="font-medium text-emerald-700">+ {{ fmt(result.savings.fundamentaAmount) }}</span>
              </div>
              <div v-if="result.savings.bondInterestEarned" class="flex justify-between text-slate-600">
                <span>Kötvénykamat nyeresége</span>
                <span class="font-medium text-emerald-700">+ {{ fmt(result.savings.bondInterestEarned) }}</span>
              </div>
              <div v-if="result.savings.bondFeesDeducted" class="flex justify-between text-slate-600">
                <span>Korai visszaváltási díj</span>
                <span class="font-medium text-red-500">− {{ fmt(result.savings.bondFeesDeducted) }}</span>
              </div>
              <div class="flex justify-between border-t border-emerald-200 pt-2 mt-1 font-bold text-emerald-900 text-sm">
                <span>Rendelkezésre álló önerő</span>
                <span>{{ fmt(result.ownContribution) }}</span>
              </div>
            </div>

            <!-- Cost breakdown -->
            <div class="rounded-xl bg-slate-50 border border-slate-200 p-4 space-y-1.5 text-xs">
              <p class="font-semibold text-slate-700 text-sm mb-2">🏠 Költségbontás</p>
              <div class="flex justify-between text-slate-600">
                <span>Ingatlan ára</span>
                <span class="font-medium">{{ fmt(result.propertyPrice) }}</span>
              </div>
              <div v-if="result.transferTaxAmount > 0" class="flex justify-between text-slate-600">
                <span>Vagyonszerzési illeték (4%)</span>
                <span class="font-medium text-amber-700">+ {{ fmt(result.transferTaxAmount) }}</span>
              </div>
              <div v-else class="flex justify-between text-slate-500 italic">
                <span>Vagyonszerzési illeték</span>
                <span>Elengedve (CSOK Plusz)</span>
              </div>
            </div>

            <!-- Loan summary stats -->
            <div class="space-y-3">
              <Stat label="Szükséges hitel összesen"         :value="fmt(result.totalLoanAmount)"          big />
              <Stat label="Havi törlesztő (2. évtől)" :value="fmt(result.totalMonthlyPayment)"       big accent />
              <Stat v-if="result.employerBonusEnabled"
                    label="Munkáltatói bónusz után (2. évtől)" :value="fmt(result.adjustedMonthlyPayment)"   big />
              <Stat label="Teljes visszafizetés" :value="fmt(result.effectiveTotalRepayment)" />
              <Stat v-if="result.totalForgiven > 0"
                    label="Elengedett tőke"         :value="fmt(result.totalForgiven)" />
              <Stat v-if="result.employerBonusEnabled"
                    label="Munkáltatói bónusz összesen"       :value="fmt(result.employerBonusTotalReduction)" />
            </div>

            <!-- Funding gap banner -->
            <div class="rounded-xl px-4 py-3 text-sm font-medium"
                 :class="result.fundingGap > 0
                   ? 'bg-red-50 border border-red-200 text-red-700'
                   : 'bg-emerald-50 border border-emerald-200 text-emerald-700'">
              <span v-if="result.fundingGap > 0">
                ⚠ Fedezetlen rész: {{ fmt(result.fundingGap) }}
              </span>
              <span v-else>✅ Teljesen fedezve – nincs fedezetlen rész</span>
            </div>

            <!-- JTM gauge -->
            <div class="space-y-2">
              <p class="text-xs font-semibold text-slate-500 uppercase tracking-wide">📊 JTM Megfelelőség</p>
              <div v-if="!jtmStats" class="text-xs text-slate-400 italic bg-slate-50 rounded-lg px-3 py-2">
                {{ result.jtmNote }}
              </div>
              <template v-else>
                <div class="relative pt-6">
                  <div class="absolute top-0 -translate-x-1/2 text-[10px] font-semibold whitespace-nowrap"
                       :style="`left: ${jtmStats.limitPct}%`"
                       :class="jtmStats.isExceeded ? 'text-red-600' : 'text-slate-500'">
                    {{ jtmStats.limitPct }}% JTM limit
                  </div>
                  <div class="relative h-4 bg-slate-100 rounded-full overflow-hidden">
                    <div class="h-full rounded-full transition-all duration-700"
                         :style="`width: ${jtmStats.barPct}%`"
                         :class="{
                           'bg-emerald-500': jtmStats.status === 'safe',
                           'bg-amber-400':   jtmStats.status === 'warning',
                           'bg-red-500':     jtmStats.status === 'exceeded',
                         }" />
                  </div>
                  <div class="absolute top-6 bottom-0 w-0.5 -translate-x-1/2 pointer-events-none"
                       :style="`left: ${jtmStats.limitPct}%`"
                       :class="jtmStats.isExceeded ? 'bg-red-500' : 'bg-slate-500'" />
                </div>
                <div class="flex justify-between text-[10px] text-slate-400 px-0.5">
                  <span>0 %</span>
                  <span :class="{
                    'text-emerald-600 font-semibold': jtmStats.status === 'safe',
                    'text-amber-600 font-semibold':   jtmStats.status === 'warning',
                    'text-red-600 font-bold':          jtmStats.status === 'exceeded',
                   }">{{ jtmStats.usedPct }} % kihasznált</span>
                  <span>100 %</span>
                </div>
                <div class="flex items-center justify-between text-xs pt-1 border-t border-slate-100">
                  <span class="text-slate-500">Havi törlesztő: <strong>{{ fmt(jtmStats.monthly) }}</strong></span>
                  <span class="text-slate-500">Korlát: <strong>{{ fmt(jtmStats.limit) }}</strong></span>
                </div>
                <div v-if="jtmStats.isExceeded"
                     class="bg-red-50 border border-red-200 text-red-700 rounded-xl px-3 py-2 text-xs font-semibold">
                  ⚠ Havi törlesztő túllépi a JTM-korlátot {{ fmt(jtmStats.monthly - jtmStats.limit) }}-vel!
                </div>
                <div v-else-if="jtmStats.status === 'warning'"
                     class="bg-amber-50 border border-amber-200 text-amber-700 rounded-xl px-3 py-2 text-xs">
                  ⚡ Közel a JTM-korláthoz – csak {{ fmt(jtmStats.limit - jtmStats.monthly) }} tartalék maradt.
                </div>
              </template>
            </div>

            <!-- Per-loan breakdown -->
            <div v-if="result.loans?.length" class="space-y-2">
              <p class="text-xs font-semibold text-slate-500 uppercase tracking-wide">Hitelenként</p>
              <div v-for="loan in result.loans" :key="loan.loanType"
                   class="bg-slate-50 rounded-xl p-4 text-xs space-y-1">
                <p class="font-semibold text-slate-700 text-sm">{{ loan.loanTypeName }}</p>
                <div class="grid grid-cols-2 gap-x-4 gap-y-0.5 text-slate-500">
                  <span>Jóváhagyott</span>     <span class="text-right font-medium text-slate-700">{{ fmt(loan.appliedAmount) }}</span>
                  <span>Kamat</span>       <span class="text-right">{{ loan.interestRatePercent }} %</span>
                  <span>Futamidő</span>       <span class="text-right">{{ loan.termYears }} év</span>
                  <span>Havi (2. évtől)</span> <span class="text-right font-medium text-emerald-700">{{ fmt(loan.monthlyPayment) }}</span>
                  <template v-if="loan.totalForgiven > 0">
                    <span>Elengedve</span> <span class="text-right font-medium text-emerald-600">{{ fmt(loan.totalForgiven) }}</span>
                  </template>
                </div>
                <div v-if="loan.events?.length" class="mt-1.5 pt-1.5 border-t border-slate-200 space-y-0.5">
                  <p v-for="(ev, i) in loan.events" :key="i" class="text-slate-400 leading-snug">
                    • {{ ev.description }}
                  </p>
                </div>
              </div>
            </div>

          </div>
        </div>
      </div>

    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, defineComponent, h } from 'vue'
import { loanApi, portfolioApi } from '../api/index.js'
import { formatNum, parseNum } from '../utils/numberFormat.js'

// ── Inline helper components ──────────────────────────────────────────────────

const Field = defineComponent({
  props: ['label', 'modelValue', 'type', 'placeholder', 'step', 'format'],
  emits: ['update:modelValue'],
  setup(props, { emit }) {
    return () => {
      const isFormatted = props.format && props.type === 'number'
      return h('div', [
        h('label', { class: 'block text-xs text-slate-500 mb-1 font-medium' }, props.label),
        h('input', {
          class: 'w-full border border-slate-200 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-slate-400 bg-white',
          type: isFormatted ? 'text' : (props.type ?? 'text'),
          inputmode: isFormatted ? 'numeric' : undefined,
          placeholder: props.placeholder ?? '',
          step: isFormatted ? undefined : (props.step ?? undefined),
          value: isFormatted ? formatNum(props.modelValue) : (props.modelValue ?? ''),
          onInput: e => emit('update:modelValue',
            isFormatted
              ? parseNum(e.target.value)
              : (props.type === 'number' ? (e.target.value === '' ? null : Number(e.target.value)) : e.target.value)
          ),
        }),
      ])
    }
  },
})

const Stat = defineComponent({
  props: ['label', 'value', 'big', 'accent'],
  setup(props) {
    return () => h('div', [
      h('p', { class: 'text-xs text-slate-400 mb-0.5' }, props.label),
      h('p', {
        class: [
          props.big ? 'text-2xl font-extrabold' : 'text-base font-semibold',
          props.accent ? 'text-emerald-700' : 'text-slate-800',
        ].join(' '),
      }, props.value),
    ])
  },
})

// ── State ─────────────────────────────────────────────────────────────────────

const loadingTypes = ref(true)
const typeError    = ref(null)
const calculating  = ref(false)
const calcError    = ref(null)
const result       = ref(null)
const loanCards    = ref([])

const nextYear = new Date()
nextYear.setFullYear(nextYear.getFullYear() + 1)

const form = ref({
  targetYearMonth:     nextYear.toISOString().slice(0, 7),
  propertyPrice:       null,
  netMonthlyIncome:    null,
  includeBondInterest: true,
  ignoreBondFees:      false,
  applyEmployerBonus:  false,
})

// ── Lifecycle ─────────────────────────────────────────────────────────────────

onMounted(async () => {
  try {
    const res = await loanApi.getTypes()
    loanCards.value = (res.data.data ?? []).map(lt => ({
      code:                     lt.code,
      displayName:              lt.displayName,
      fixedInterestRatePercent: lt.fixedInterestRatePercent,
      maxAmount:                lt.maxAmount,
      maxTermYears:             lt.maxTermYears,
      requiresUserRate:         lt.requiresUserRate,
      hasChildEvents:           lt.hasChildEvents,
      notes:                    lt.notes,
      enabled:             false,
      termYears:           null,
      interestRatePercent: null,
      childrenExisting:    null,
      childrenUndertaken:  null,
      childrenBorn:        null,
    }))
  } catch {
    typeError.value = 'Nem sikerült betölteni a hitelkonstrukciókat. Fut a backend?'
  } finally {
    loadingTypes.value = false
  }
})

// ── Computed ──────────────────────────────────────────────────────────────────

const canCalculate = computed(() =>
  form.value.propertyPrice > 0 && form.value.targetYearMonth && loanCards.value.some(c => c.enabled)
)

const jtmStats = computed(() => {
  const r = result.value
  if (!r || !r.jtmLimit || !form.value.netMonthlyIncome) return null
  const income  = Number(form.value.netMonthlyIncome)
  const monthly = Number(r.employerBonusEnabled ? r.adjustedMonthlyPayment : r.totalMonthlyPayment)
  const limit   = Number(r.jtmLimit)
  const usedPct   = Math.round((monthly / income) * 100)
  const limitPct  = Math.round((limit   / income) * 100)
  const barPct    = Math.min(usedPct, 100)
  const isExceeded = r.jtmExceeded
  const status  = isExceeded ? 'exceeded' : usedPct >= limitPct - 10 ? 'warning' : 'safe'
  return { income, monthly, limit, usedPct, limitPct, barPct, isExceeded, status }
})

// ── Actions ───────────────────────────────────────────────────────────────────

async function calculate() {
  calcError.value = null
  calculating.value = true
  try {
    const payload = {
      targetYearMonth:     form.value.targetYearMonth,
      propertyPrice:       form.value.propertyPrice,
      netMonthlyIncome:    form.value.netMonthlyIncome,
      includeBondInterest: form.value.includeBondInterest,
      ignoreBondFees:      form.value.ignoreBondFees,
      applyEmployerBonus:  form.value.applyEmployerBonus,
      loans: loanCards.value
        .filter(c => c.enabled)
        .map(c => ({
          loanType:             c.code,
          termYears:            c.termYears            || null,
          interestRatePercent:  c.interestRatePercent  || null,
          childrenExisting:     c.childrenExisting      ?? null,
          childrenUndertaken:   c.childrenUndertaken    ?? null,
          childrenBorn:         c.childrenBorn          ?? null,
        })),
    }
    const res = await portfolioApi.calculate(payload)
    result.value = res.data.data
  } catch (e) {
    calcError.value = e?.response?.data?.message ?? 'Számítás sikertelen – ellenőrizze a backend naplókat.'
  } finally {
    calculating.value = false
  }
}

function resetForm() {
  form.value = {
    targetYearMonth:     nextYear.toISOString().slice(0, 7),
    propertyPrice:       null,
    netMonthlyIncome:    null,
    includeBondInterest: true,
    ignoreBondFees:      false,
    applyEmployerBonus:  false,
  }
  loanCards.value.forEach(c => Object.assign(c, {
    enabled: false, termYears: null, interestRatePercent: null,
    childrenExisting: null, childrenUndertaken: null, childrenBorn: null,
  }))
  result.value  = null
  calcError.value = null
}

// ── Formatting ────────────────────────────────────────────────────────────────

const fmt = (val) => val != null
  ? new Intl.NumberFormat('hu-HU', { style: 'currency', currency: 'HUF', maximumFractionDigits: 0 }).format(val)
  : '–'

function fmtShort(val) {
  if (val == null) return '–'
  const n = Number(val)
  if (n >= 1_000_000) return (n / 1_000_000).toLocaleString('hu-HU', { maximumFractionDigits: 0 }) + ' M'
  if (n >= 1_000)     return (n / 1_000).toLocaleString('hu-HU', { maximumFractionDigits: 0 }) + ' E'
  return String(n)
}
</script>

<style scoped>
.slide-enter-active, .slide-leave-active {
  transition: max-height 0.25s ease, opacity 0.2s ease;
  overflow: hidden;
}
.slide-enter-from, .slide-leave-to   { max-height: 0;    opacity: 0; }
.slide-enter-to,   .slide-leave-from { max-height: 600px; opacity: 1; }
</style>

