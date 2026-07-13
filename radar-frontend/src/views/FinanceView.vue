<template>
  <div>
    <h2 class="text-xl font-bold text-slate-700 mb-6">📊 Finance – Monthly Projections</h2>

    <!-- Projection chart placeholder -->
    <div class="bg-white rounded-2xl shadow p-6 mb-6">
      <div class="flex items-center justify-between mb-4">
        <h3 class="font-semibold text-slate-600">Cumulative savings projection</h3>
        <select v-model="projectionMonths" class="text-sm border rounded-lg px-3 py-1.5">
          <option :value="6">6 months</option>
          <option :value="12">12 months</option>
          <option :value="24">24 months</option>
          <option :value="36">36 months</option>
        </select>
      </div>
      <!-- Chart.js line chart will go here -->
      <div class="h-64 flex items-center justify-center text-slate-300 text-sm border-2 border-dashed border-slate-200 rounded-xl">
        Chart coming soon – add monthly data below to generate a projection.
      </div>
    </div>

    <!-- Monthly snapshot list -->
    <div class="bg-white rounded-2xl shadow overflow-hidden">
      <div class="px-6 py-4 border-b border-slate-100 flex items-center justify-between">
        <h3 class="font-semibold text-slate-600">Recorded months</h3>
        <button @click="showForm = !showForm"
                class="text-sm px-4 py-1.5 bg-slate-800 text-white rounded-lg hover:bg-slate-700">
          + Add month
        </button>
      </div>

      <p v-if="!snapshots.length" class="text-center text-slate-400 py-10">
        No data yet. Add your first monthly snapshot above.
      </p>

      <table v-else class="w-full text-sm">
        <thead class="bg-slate-50 text-slate-500 text-xs uppercase">
          <tr>
            <th class="px-6 py-3 text-left">Month</th>
            <th class="px-6 py-3 text-right">Income</th>
            <th class="px-6 py-3 text-right">Expenses</th>
            <th class="px-6 py-3 text-right">Saved</th>
            <th class="px-6 py-3 text-right">Cumulative</th>
            <th class="px-6 py-3"></th>
          </tr>
        </thead>
        <tbody class="divide-y divide-slate-100">
          <tr v-for="s in snapshots" :key="s.id" class="hover:bg-slate-50">
            <td class="px-6 py-3 font-medium">{{ s.yearMonth }}</td>
            <td class="px-6 py-3 text-right">{{ fmt(s.incomeAmount) }}</td>
            <td class="px-6 py-3 text-right text-red-500">{{ fmt(s.expenseAmount) }}</td>
            <td class="px-6 py-3 text-right text-emerald-600 font-semibold">{{ fmt(s.savingsAdded) }}</td>
            <td class="px-6 py-3 text-right text-blue-600 font-bold">{{ fmt(s.cumulativeSavings) }}</td>
            <td class="px-6 py-3 text-right">
              <button @click="remove(s.id)" class="text-xs text-red-400 hover:text-red-600">✕</button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { financeApi } from '../api/index.js'

const snapshots        = ref([])
const projectionMonths = ref(12)
const showForm         = ref(false)

const fmt = (val) => val != null
  ? new Intl.NumberFormat('hu-HU', { style: 'currency', currency: 'HUF', maximumFractionDigits: 0 }).format(val)
  : '–'

async function load() {
  const res = await financeApi.getAll()
  snapshots.value = res.data.data.filter(s => !s.projection)
}

async function remove(id) {
  await financeApi.remove(id)
  await load()
}

onMounted(load)
</script>

