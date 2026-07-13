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
        </div>

        <div class="flex gap-3 mt-6">
          <button @click="calculate"
                  class="flex-1 py-2 bg-slate-800 text-white rounded-xl text-sm font-semibold hover:bg-slate-700">
            Calculate
          </button>
          <button @click="save" :disabled="!result"
                  class="flex-1 py-2 bg-emerald-600 text-white rounded-xl text-sm font-semibold hover:bg-emerald-700 disabled:opacity-40">
            Save scenario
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
          <Stat label="Loan amount needed"    :value="fmt(result.loanAmount)"    big />
          <Stat label="Monthly payment"       :value="fmt(result.monthlyPayment)" big accent />
          <Stat label="Total repayment"       :value="fmt(result.totalRepayment)" />
          <Stat label="Total interest paid"   :value="fmt(result.totalRepayment - result.propertyPrice)" />
          <div class="pt-4 border-t border-slate-100 text-xs text-slate-400 space-y-1">
            <p>Property: {{ fmt(result.propertyPrice) }}</p>
            <p>Own cash: {{ fmt(result.ownContribution) }}
              <span v-if="result.csokAmount">  + CSOK {{ fmt(result.csokAmount) }}</span>
              <span v-if="result.babaVaroAmount"> + Babaváró {{ fmt(result.babaVaroAmount) }}</span>
            </p>
          </div>
        </div>
      </div>
    </div>

    <!-- Saved scenarios -->
    <div class="bg-white rounded-2xl shadow overflow-hidden mt-6">
      <div class="px-6 py-4 border-b border-slate-100">
        <h3 class="font-semibold text-slate-600">Saved scenarios ({{ scenarios.length }})</h3>
      </div>
      <p v-if="!scenarios.length" class="text-center text-slate-400 py-10">No saved scenarios yet.</p>
      <table v-else class="w-full text-sm">
        <thead class="bg-slate-50 text-slate-500 text-xs uppercase">
          <tr>
            <th class="px-6 py-3 text-left">Name</th>
            <th class="px-6 py-3 text-right">Price</th>
            <th class="px-6 py-3 text-right">Loan</th>
            <th class="px-6 py-3 text-right">Monthly</th>
            <th class="px-6 py-3 text-right">Rate / Term</th>
            <th class="px-6 py-3"></th>
          </tr>
        </thead>
        <tbody class="divide-y divide-slate-100">
          <tr v-for="s in scenarios" :key="s.id" class="hover:bg-slate-50">
            <td class="px-6 py-3 font-medium">{{ s.name }}</td>
            <td class="px-6 py-3 text-right">{{ fmt(s.propertyPrice) }}</td>
            <td class="px-6 py-3 text-right text-slate-600">{{ fmt(s.loanAmount) }}</td>
            <td class="px-6 py-3 text-right font-semibold text-emerald-700">{{ fmt(s.monthlyPayment) }}</td>
            <td class="px-6 py-3 text-right text-slate-400">{{ s.interestRatePercent }}% / {{ s.termYears }}yr</td>
            <td class="px-6 py-3 text-right">
              <button @click="removeScenario(s.id)" class="text-xs text-red-400 hover:text-red-600">✕</button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted, defineComponent, h } from 'vue'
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
})

const result    = ref(null)
const scenarios = ref([])

const fmt = (val) => val != null
  ? new Intl.NumberFormat('hu-HU', { style: 'currency', currency: 'HUF', maximumFractionDigits: 0 }).format(val)
  : '–'

async function calculate() {
  const res = await loanApi.calculate({ ...form.value })
  result.value = res.data.data
}

async function save() {
  if (!result.value) return
  await loanApi.save({ ...result.value, name: form.value.name || 'Scenario' })
  await loadScenarios()
}

async function removeScenario(id) {
  await loanApi.remove(id)
  await loadScenarios()
}

async function loadScenarios() {
  const res = await loanApi.getAll()
  scenarios.value = res.data.data
}

onMounted(loadScenarios)
</script>

