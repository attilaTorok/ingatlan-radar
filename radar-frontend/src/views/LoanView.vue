<template>
  <div>
    <h2 class="text-xl font-bold text-slate-700 mb-6">🏦 Loan Calculator</h2>

    <div class="grid grid-cols-1 lg:grid-cols-2 gap-6">
      <!-- Input panel -->
      <div class="bg-white rounded-2xl shadow p-6">
        <h3 class="font-semibold text-slate-600 mb-4">Scenario inputs</h3>

        <div class="space-y-4">
          <Field label="Scenario name"          v-model="form.name"              type="text"   />
          <Field label="Property price (HUF)"   v-model.number="form.propertyPrice"   type="number" :format="true" />
          <Field label="Own contribution (HUF)" v-model.number="form.ownContribution" type="number" :format="true" />
          <Field label="CSOK grant (HUF)"        v-model.number="form.csokAmount"      type="number" placeholder="0" :format="true" />
          <Field label="Babaváró (HUF)"          v-model.number="form.babaVaroAmount"  type="number" placeholder="0" :format="true" />
          <Field label="Interest rate (%)"       v-model.number="form.interestRatePercent" type="number" step="0.1" />
          <Field label="Term (years)"            v-model.number="form.termYears"       type="number" />

          <!-- Renovation / acquisition cost toggle -->
          <label class="flex items-start gap-3 cursor-pointer select-none pt-1">
            <input type="checkbox" v-model="form.includeRenovationCosts"
                   class="mt-0.5 h-4 w-4 rounded border-slate-300 text-slate-700 accent-slate-700 cursor-pointer" />
            <span class="text-sm text-slate-600">
              <span class="font-medium">Include renovation &amp; acquisition costs</span>
              <span class="block text-xs text-slate-400 mt-0.5">
                Adds <strong>10 % renovation</strong> + <strong>4 % transfer tax</strong>
                on top of the property price (e.g. 80 M → 88 M + 3.2 M = 91.2 M total)
              </span>
            </span>
          </label>
        </div>

        <div class="flex gap-3 mt-6">
          <button @click="calculate"
                  class="flex-1 py-2 bg-slate-800 text-white rounded-xl text-sm font-semibold hover:bg-slate-700">
            Calculate
          </button>
        </div>
      </div>

      <!-- Result panel -->
      <div class="bg-white rounded-2xl shadow p-6">
        <h3 class="font-semibold text-slate-600 mb-4">Results</h3>

        <div v-if="!result" class="h-full flex items-center justify-center text-slate-300 text-sm">
          Fill in the form and click Calculate.
        </div>

        <div v-else class="space-y-4">
          <Stat label="Loan amount needed"    :value="fmt(result.totalLoanAmount)"           big />
          <Stat label="Monthly payment"       :value="fmt(result.totalMonthlyPayment)"        big accent />
          <Stat label="Total repayment"       :value="fmt(result.totalEffectiveRepayment)" />
          <Stat label="Funding gap"           :value="fmt(result.fundingGap)" />

          <!-- Acquisition cost breakdown (only shown when renovation flag is on) -->
          <div v-if="result.renovationCosts != null"
               class="rounded-xl bg-amber-50 border border-amber-200 p-4 space-y-1 text-sm">
            <p class="font-semibold text-amber-800 mb-2">📐 Acquisition cost breakdown</p>
            <div class="flex justify-between text-slate-600">
              <span>Property price</span>
              <span class="font-medium">{{ fmt(result.propertyPrice) }}</span>
            </div>
            <div class="flex justify-between text-slate-600">
              <span>Renovation reserve (10 %)</span>
              <span class="font-medium text-amber-700">+ {{ fmt(result.renovationCosts) }}</span>
            </div>
            <div class="flex justify-between text-slate-600">
              <span>Transfer tax / illeték (4 %)</span>
              <span class="font-medium text-amber-700">+ {{ fmt(result.transferTax) }}</span>
            </div>
            <div class="flex justify-between border-t border-amber-200 pt-2 mt-1 font-bold text-amber-900">
              <span>Total acquisition cost</span>
              <span>{{ fmt(result.totalAcquisitionCost) }}</span>
            </div>
          </div>

          <div class="pt-4 border-t border-slate-100 text-xs text-slate-400 space-y-1">
            <p>Property: {{ fmt(result.propertyPrice) }}</p>
            <p>Own cash: {{ fmt(result.ownContribution) }}</p>
            <p v-if="result.jtmNote" class="italic">{{ result.jtmNote }}</p>
            <p v-if="result.jtmExceeded" class="text-red-500 font-semibold">⚠ Monthly payment exceeds JTM limit!</p>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, defineComponent, h } from 'vue'
import { loanApi } from '../api/index.js'
import { formatNum, parseNum } from '../utils/numberFormat.js'

// Tiny inline helper components
const Field = defineComponent({
  props: ['label', 'modelValue', 'type', 'placeholder', 'step', 'format'],
  emits: ['update:modelValue'],
  setup(props, { emit }) {
    return () => {
      const isFormatted = props.format && props.type === 'number'
      return h('div', [
        h('label', { class: 'block text-xs text-slate-500 mb-1 font-medium' }, props.label),
        h('input', {
          class: 'w-full border border-slate-200 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-slate-400',
          type: isFormatted ? 'text' : (props.type ?? 'text'),
          inputmode: isFormatted ? 'numeric' : undefined,
          placeholder: props.placeholder ?? '',
          step: isFormatted ? undefined : props.step,
          value: isFormatted ? formatNum(props.modelValue) : props.modelValue,
          onInput: e => emit('update:modelValue', isFormatted ? parseNum(e.target.value) : e.target.value),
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

const form = ref({
  name: '',
  propertyPrice: null,
  ownContribution: null,
  csokAmount: null,
  babaVaroAmount: null,
  interestRatePercent: null,
  termYears: null,
  includeRenovationCosts: false,
})

const result    = ref(null)

const fmt = (val) => val != null
  ? new Intl.NumberFormat('hu-HU', { style: 'currency', currency: 'HUF', maximumFractionDigits: 0 }).format(val)
  : '–'

async function calculate() {
  const res = await loanApi.calculate({ ...form.value })
  result.value = res.data.data
}
</script>

