<template>
  <div class="space-y-6">
    <div class="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
      <h2 class="text-xl font-bold text-slate-700">🏦 Hiteltervező</h2>
      <div class="flex flex-wrap gap-2">
        <button v-for="item in tabs" :key="item.id" type="button"
                class="px-3 py-2 rounded-xl text-sm font-semibold border transition-colors"
                :class="tab === item.id
                  ? 'bg-slate-800 text-white border-slate-800'
                  : 'bg-white text-slate-600 border-slate-200 hover:bg-slate-50'"
                @click="selectTab(item.id)">
          {{ item.label }}
        </button>
      </div>
    </div>

    <ManualLoanTab v-show="tab === 'manual'"
                   :defaults="defaults"
                   :assume-married="assumeMarried"
                   @update:assume-married="assumeMarried = $event" />
    <LoanOptimizerTab v-show="tab === 'optimizer'"
                      :defaults="defaults"
                      :property-id="propertyId"
                      :assume-married="assumeMarried"
                      :planned-children="plannedChildren"
                      @update:assume-married="assumeMarried = $event"
                      @update:planned-children="plannedChildren = $event" />
    <RentVsBuyTab v-show="tab === 'rent-vs-buy'"
                  :defaults="defaults"
                  :property-id="propertyId"
                  :assume-married="assumeMarried"
                  :planned-children="plannedChildren"
                  @update:assume-married="assumeMarried = $event"
                  @update:planned-children="plannedChildren = $event" />
  </div>
</template>

<script setup>
import { ref, computed, onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { loanApi } from '../api/index.js'
import ManualLoanTab from '../components/loans/ManualLoanTab.vue'
import LoanOptimizerTab from '../components/loans/LoanOptimizerTab.vue'
import RentVsBuyTab from '../components/loans/RentVsBuyTab.vue'

const route = useRoute()
const router = useRouter()
const defaults = ref(null)
const assumeMarried = ref(false)
const plannedChildren = ref(0)

const tabs = [
  { id: 'manual', label: 'Hitelkalkulátor (Manuális)' },
  { id: 'optimizer', label: 'Hitelajánló (Optimalizáló)' },
  { id: 'rent-vs-buy', label: 'Albérlet vs. Hitel és időzítés' },
]

const tab = computed(() => {
  const value = route.query.tab
  return value === 'optimizer' || value === 'rent-vs-buy' ? value : 'manual'
})
const propertyId = computed(() => (route.query.propertyId ? String(route.query.propertyId) : ''))

function selectTab(next) {
  router.replace({ path: '/hitel', query: { ...route.query, tab: next } })
}

watch(defaults, (value) => {
  if (!value) return
  plannedChildren.value = Number(value.plannedChildren ?? 0)
}, { immediate: true })

onMounted(async () => {
  try {
    const res = await loanApi.defaults()
    defaults.value = res.data.data
  } catch {
    /* a globális toast már jelzi */
  }
})
</script>
