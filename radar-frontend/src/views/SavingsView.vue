<template>
  <div>
    <h2 class="text-xl font-bold text-slate-700 mb-6">💰 Savings – Állampapír Portfolio</h2>

    <!-- Portfolio summary -->
    <div class="grid grid-cols-1 sm:grid-cols-3 gap-4 mb-6">
      <div class="bg-white rounded-2xl shadow p-5">
        <p class="text-xs text-slate-400 uppercase font-semibold mb-1">Total invested</p>
        <p class="text-2xl font-bold text-slate-700">{{ fmt(totalInvested) }}</p>
      </div>
      <div class="bg-white rounded-2xl shadow p-5">
        <p class="text-xs text-slate-400 uppercase font-semibold mb-1">Expected maturity value</p>
        <p class="text-2xl font-bold text-emerald-700">{{ fmt(totalMaturity) }}</p>
      </div>
      <div class="bg-white rounded-2xl shadow p-5">
        <p class="text-xs text-slate-400 uppercase font-semibold mb-1">Total gain</p>
        <p class="text-2xl font-bold text-blue-600">{{ fmt(totalGain) }}</p>
      </div>
    </div>

    <!-- Bond list -->
    <div class="bg-white rounded-2xl shadow overflow-hidden">
      <div class="px-6 py-4 border-b border-slate-100 flex items-center justify-between">
        <h3 class="font-semibold text-slate-600">Bond holdings ({{ bonds.length }})</h3>
        <button @click="showForm = !showForm"
                class="text-sm px-4 py-1.5 bg-slate-800 text-white rounded-lg hover:bg-slate-700">
          + Add bond
        </button>
      </div>

      <p v-if="!bonds.length" class="text-center text-slate-400 py-10">No bonds recorded yet.</p>

      <table v-else class="w-full text-sm">
        <thead class="bg-slate-50 text-slate-500 text-xs uppercase">
          <tr>
            <th class="px-6 py-3 text-left">Name / Type</th>
            <th class="px-6 py-3 text-right">Invested</th>
            <th class="px-6 py-3 text-right">Rate</th>
            <th class="px-6 py-3 text-right">Maturity</th>
            <th class="px-6 py-3 text-right">Expected payout</th>
            <th class="px-6 py-3"></th>
          </tr>
        </thead>
        <tbody class="divide-y divide-slate-100">
          <tr v-for="b in bonds" :key="b.id" class="hover:bg-slate-50">
            <td class="px-6 py-3">
              <p class="font-medium">{{ b.name || b.bondType }}</p>
              <p class="text-xs text-slate-400">{{ b.bondType }}</p>
            </td>
            <td class="px-6 py-3 text-right">{{ fmt(b.faceValue) }}</td>
            <td class="px-6 py-3 text-right">{{ b.interestRatePercent }}%</td>
            <td class="px-6 py-3 text-right">{{ b.maturityDate }}</td>
            <td class="px-6 py-3 text-right font-semibold text-emerald-700">{{ fmt(b.expectedMaturityValue) }}</td>
            <td class="px-6 py-3 text-right">
              <button @click="remove(b.id)" class="text-xs text-red-400 hover:text-red-600">✕</button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { savingsApi } from '../api/index.js'

const bonds    = ref([])
const showForm = ref(false)

const fmt = (val) => val != null
  ? new Intl.NumberFormat('hu-HU', { style: 'currency', currency: 'HUF', maximumFractionDigits: 0 }).format(val)
  : '–'

const totalInvested = computed(() =>
  bonds.value.reduce((s, b) => s + (b.faceValue ?? 0), 0))

const totalMaturity = computed(() =>
  bonds.value.reduce((s, b) => s + (b.expectedMaturityValue ?? b.faceValue ?? 0), 0))

const totalGain = computed(() => totalMaturity.value - totalInvested.value)

async function load() {
  const res = await savingsApi.getAll()
  bonds.value = res.data.data
}

async function remove(id) {
  await savingsApi.remove(id)
  await load()
}

onMounted(load)
</script>

