<template>
  <div class="space-y-8">

    <!-- ════════════════════════════════════════════════════════════════════
         1. PROFIL – jelenlegi megtakarítások
    ═════════════════════════════════════════════════════════════════════ -->
    <section class="bg-white rounded-2xl shadow p-6">
      <div class="flex items-center justify-between mb-5">
        <h2 class="text-lg font-bold text-slate-800">💼 Pénzügyi profil</h2>
        <button @click="saveProfile" :disabled="profileSaving"
                class="px-4 py-1.5 bg-slate-800 text-white text-sm rounded-lg hover:bg-slate-700 disabled:opacity-50 font-semibold">
          {{ profileSaving ? 'Mentés…' : '💾 Mentés' }}
        </button>
      </div>

      <div class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <ProfileField
          label="Jelenlegi megtakarítás (Ft)"
          hint="Tartalmazza a kötvények névértékét is"
          v-model.number="profile.currentSavings" />
        <ProfileField
          label="Havi félretétel (Ft)"
          hint="Fizetésből félretett összeg havonta"
          v-model.number="profile.monthlyContribution" />
        <ProfileField
          label="Partner hozzájárulás (Ft)"
          hint="Barátnő egyszeri összege"
          v-model.number="profile.partnerContribution" />
        <ProfileField
          label="Fundamenta (Ft)"
          hint="Fundamenta szerződés kifizetése"
          v-model.number="profile.fundamentaAmount" />
      </div>

      <div class="mt-6 border-t border-slate-100 pt-5">
        <button type="button"
                class="flex items-center gap-2 text-sm font-semibold text-slate-700"
                @click="householdOpen = !householdOpen">
          <span class="text-slate-400">{{ householdOpen ? '▾' : '▸' }}</span>
          Hitelfelvételi és családi alapadatok
        </button>
        <p class="text-xs text-slate-400 mt-1">
          Ezekből számol a hitelajánló és az albérlet–vásárlás összehasonlítás. A házasság itt a jelenlegi állapot; a szimulációban külön bekapcsolható a vásárláskori házasságkötés.
        </p>

        <div v-show="householdOpen" class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4 mt-4">
          <ProfileField label="Saját életkor" hint="pl. 30" v-model.number="profile.applicantAge" />
          <ProfileField label="Párod életkora" hint="pl. 26" v-model.number="profile.partnerAge" />
          <div>
            <label class="block text-xs text-slate-500 mb-1 font-medium">Jelenlegi családi állapot</label>
            <select v-model="profile.isMarried"
                    class="w-full border border-slate-200 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-slate-300 bg-white">
              <option :value="true">Házasok vagyunk</option>
              <option :value="false">Nem vagyunk házasok</option>
            </select>
          </div>
          <div>
            <label class="block text-xs text-slate-500 mb-1 font-medium">Meglévő gyermekek</label>
            <input type="number" min="0" max="10" v-model.number="profile.existingChildren"
                   class="w-full border border-slate-200 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-slate-300" />
          </div>
          <div>
            <label class="block text-xs text-slate-500 mb-1 font-medium">Tervezett gyermekek</label>
            <select v-model.number="profile.plannedChildren"
                    class="w-full border border-slate-200 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-slate-300 bg-white">
              <option :value="0">0</option>
              <option :value="1">1</option>
              <option :value="2">2</option>
              <option :value="3">3</option>
            </select>
          </div>
          <div class="flex items-end">
            <label class="flex items-center gap-2 text-sm text-slate-600 cursor-pointer pb-2">
              <input type="checkbox" class="rounded" v-model="profile.isFirstHome" />
              Első közös lakás
            </label>
          </div>
          <ProfileField
            label="Háztartás nettó havi jövedelme (Ft)"
            hint="JTM számításhoz, ketten együtt"
            v-model.number="profile.netHouseholdIncome" />
          <ProfileField
            label="Meglévő hiteltörlesztő (Ft/hó)"
            hint="Már futó hitelek törlesztője"
            v-model.number="profile.existingMonthlyDebt" />
        </div>
      </div>
    </section>

    <!-- ════════════════════════════════════════════════════════════════════
         2. VETÍTÉS – mennyim lesz adott dátumra?
    ═════════════════════════════════════════════════════════════════════ -->
    <section class="bg-white rounded-2xl shadow p-6">
      <h2 class="text-lg font-bold text-slate-800 mb-5">📈 Megtakarítás-vetítés</h2>

      <div class="flex flex-wrap items-end gap-4 mb-6">
        <div>
          <label class="block text-xs text-slate-500 mb-1 font-medium">Célhónap (ÉÉÉÉ-HH)</label>
          <input type="month" v-model="projection.targetYearMonth"
                 class="border border-slate-200 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-slate-300" />
        </div>
        <label class="flex items-center gap-2 text-sm cursor-pointer pb-2">
          <input type="checkbox" class="rounded" v-model="projection.includeBondInterest" />
          Kötvény kamat beleszámítása
        </label>
        <label class="flex items-center gap-2 text-sm cursor-pointer pb-2">
          <input type="checkbox" class="rounded" v-model="projection.ignoreFees" />
          Korai kiváltási díj figyelmen kívül
        </label>
        <button @click="runProjection" :disabled="projection.loading"
                class="px-5 py-2 bg-emerald-600 text-white text-sm rounded-lg hover:bg-emerald-700 disabled:opacity-50 font-semibold pb-2">
          {{ projection.loading ? 'Számítás…' : '▶ Vetítés számítása' }}
        </button>
      </div>

      <!-- Eredmény -->
      <div v-if="projection.result" class="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 gap-4">
        <SummaryCard label="Jelenlegi megtakarítás"    :value="projection.result.currentSavings"     />
        <SummaryCard label="Havi félretétel összesen"  :value="projection.result.monthlySavingsTotal"
                     :sub="`${projection.result.monthsAccumulated} hónap`" />
        <SummaryCard label="Partner hozzájárulás"      :value="projection.result.partnerContribution" />
        <SummaryCard label="Fundamenta"                :value="projection.result.fundamentaAmount"    />
        <SummaryCard v-if="projection.result.bondInterestEarned"
                     label="Kötvény kamat"             :value="projection.result.bondInterestEarned"  green />
        <SummaryCard v-if="projection.result.bondFeesDeducted"
                     label="Korai kiváltási díj"       :value="-projection.result.bondFeesDeducted"   warn />
        <SummaryCard label="📦 Összesen elérhető"      :value="projection.result.totalAvailable"      big green />
      </div>
      <p v-else-if="!projection.loading" class="text-slate-400 text-sm text-center py-6">
        Válasszon célhónapot, majd kattintson a "Vetítés számítása" gombra.
      </p>
    </section>

    <!-- ════════════════════════════════════════════════════════════════════
         2b. MEGTAKARÍTÁSI GÖRBE – havi trajektória
    ═════════════════════════════════════════════════════════════════════ -->
    <section v-if="profile.currentSavings || profile.monthlyContribution" class="bg-white rounded-2xl shadow p-6">
      <div class="flex flex-wrap items-end gap-4 mb-5">
        <h2 class="text-lg font-bold text-slate-800 mr-auto">📈 Megtakarítási trajektória</h2>
        <div>
          <label class="block text-xs text-slate-500 mb-1 font-medium">Ingatlan cél (Ft, opcionális)</label>
          <input type="text" inputmode="numeric"
                 :value="formatNum(trajectoryGoal)"
                 @input="e => trajectoryGoal = parseNum(e.target.value)"
                 placeholder="pl. 80 000 000"
                 class="border border-slate-200 rounded-lg px-3 py-1.5 text-sm focus:outline-none focus:ring-2 focus:ring-slate-300 w-48" />
        </div>
      </div>

      <div class="rounded-xl border border-slate-200 bg-slate-50/40 p-4">
        <!-- Chart -->
        <svg :viewBox="`0 0 ${CHT_W} ${CHT_H}`" class="w-full" preserveAspectRatio="none">
          <defs>
            <linearGradient id="savingsGrad" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%"   stop-color="#10b981" stop-opacity="0.3"/>
              <stop offset="100%" stop-color="#10b981" stop-opacity="0.03"/>
            </linearGradient>
          </defs>

          <!-- Goal line -->
          <line v-if="trajectoryGoal && trajectoryChartData.goalY != null"
                :x1="0" :y1="trajectoryChartData.goalY"
                :x2="CHT_W" :y2="trajectoryChartData.goalY"
                stroke="#ef4444" stroke-width="1.5" stroke-dasharray="5,4" />

          <!-- Area fill -->
          <path :d="trajectoryChartData.area" fill="url(#savingsGrad)" />
          <!-- Savings line -->
          <path :d="trajectoryChartData.line" fill="none" stroke="#10b981" stroke-width="2"
                stroke-linecap="round" stroke-linejoin="round" />

          <!-- Bond maturity markers -->
          <g v-for="m in trajectoryChartData.maturities" :key="m.x">
            <line :x1="m.x" :y1="0" :x2="m.x" :y2="CHT_H"
                  stroke="#f59e0b" stroke-width="1" stroke-dasharray="3,3" opacity="0.6"/>
            <circle :cx="m.x" :cy="m.cy" r="4"
                    fill="#f59e0b" stroke="white" stroke-width="1.5"/>
          </g>

          <!-- Year tick labels (render every January) -->
          <text v-for="t in trajectoryChartData.yearTicks" :key="t.x"
                :x="t.x" :y="CHT_H - 2"
                text-anchor="middle" font-size="9" fill="#94a3b8">{{ t.label }}</text>
        </svg>

        <!-- Legend -->
        <div class="flex flex-wrap items-center gap-4 mt-3 text-[10px] text-slate-400">
          <span class="flex items-center gap-1.5">
            <span class="w-4 h-0.5 bg-emerald-500 inline-block rounded"/>Megtakarítás
          </span>
          <span v-if="trajectoryChartData.maturities.length" class="flex items-center gap-1.5">
            <span class="w-2.5 h-2.5 rounded-full bg-amber-400 inline-block"/>Kötvény lejárat
          </span>
          <span v-if="trajectoryGoal" class="flex items-center gap-1.5">
            <span class="w-4 h-0 border-t-2 border-dashed border-red-400 inline-block"/>Ingatlan cél
          </span>
          <span class="ml-auto italic">
            Vetítés: {{ trajectoryChartData.horizonMonths }} hónap
            · Záró összeg: {{ fmt(trajectoryChartData.finalValue) }}
          </span>
        </div>
      </div>
    </section>

    <!-- ════════════════════════════════════════════════════════════════════
         3. ÁLLAMPAPÍROK – kötvény portfólió
    ═════════════════════════════════════════════════════════════════════ -->
    <section class="bg-white rounded-2xl shadow overflow-hidden">
      <div class="px-6 py-4 border-b border-slate-100 flex flex-wrap items-center gap-3">
        <h2 class="text-lg font-bold text-slate-800 mr-auto">🏦 Állampapír portfólió</h2>

        <!-- Dátum szűrő -->
        <div class="flex items-center gap-2">
          <label class="text-xs text-slate-500 font-medium">Értékelés napja:</label>
          <input type="date" v-model="bondDate"
                 class="border border-slate-200 rounded-lg px-3 py-1.5 text-sm focus:outline-none focus:ring-2 focus:ring-slate-300" />
          <button @click="loadBonds"
                  class="px-3 py-1.5 text-xs bg-slate-100 hover:bg-slate-200 text-slate-700 rounded-lg font-semibold">
            ↻ Frissítés
          </button>
        </div>

        <button @click="bondModal.open = true"
                class="px-4 py-1.5 bg-slate-800 text-white text-sm rounded-lg hover:bg-slate-700 font-semibold">
          + Kötvény hozzáadása
        </button>
      </div>

      <!-- Összesítő -->
      <div v-if="portfolio" class="grid grid-cols-2 sm:grid-cols-5 gap-px bg-slate-100">
        <div class="bg-white px-5 py-3 text-center">
          <p class="text-xs text-slate-400 mb-0.5">Befektetett</p>
          <p class="font-bold text-slate-800">{{ fmt(portfolio.totalInvested) }}</p>
        </div>
        <div class="bg-white px-5 py-3 text-center">
          <p class="text-xs text-slate-400 mb-0.5">Szerzett kamat</p>
          <p class="font-bold text-emerald-600">{{ fmt(portfolio.totalInterestEarned) }}</p>
        </div>
        <div class="bg-white px-5 py-3 text-center">
          <p class="text-xs text-slate-400 mb-0.5">Jelenlegi érték</p>
          <p class="font-bold text-slate-800">{{ fmt(portfolio.totalCurrentValue) }}</p>
        </div>
        <div class="bg-white px-5 py-3 text-center">
          <p class="text-xs text-slate-400 mb-0.5">Korai díj</p>
          <p class="font-bold text-red-500">{{ fmt(portfolio.totalEarlyRedemptionFees) }}</p>
        </div>
        <div class="bg-white px-5 py-3 text-center">
          <p class="text-xs text-slate-400 mb-0.5">Nettó kifizetés</p>
          <p class="font-bold text-blue-700">{{ fmt(portfolio.totalNetValueIfRedeemed) }}</p>
        </div>
      </div>

      <!-- Táblázat -->
      <div class="overflow-x-auto">
        <p v-if="!portfolio?.bonds?.length" class="text-center text-slate-400 py-10">
          Még nincsenek rögzített kötvények.
        </p>
        <table v-else class="w-full text-sm">
          <thead class="bg-slate-50 text-slate-500 text-xs uppercase">
            <tr>
              <th class="px-4 py-3 text-left">Név / Típus</th>
              <th class="px-4 py-3 text-right">Névérték</th>
              <th class="px-4 py-3 text-right">Lejárat</th>
              <th class="px-4 py-3 text-right">Kamat (dátumra)</th>
              <th class="px-4 py-3 text-right">Jelenlegi érték</th>
              <th class="px-4 py-3 text-right">Korai díj</th>
              <th class="px-4 py-3 text-right">Nettó kifizetés</th>
              <th class="px-4 py-3 text-center">Szabad ablak</th>
              <th class="px-4 py-3"></th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100">
            <tr v-for="b in portfolio.bonds" :key="b.id" class="hover:bg-slate-50">
              <td class="px-4 py-3">
                <p class="font-medium">{{ b.name || b.bondType }}</p>
                <p class="text-xs text-slate-400">{{ bondTypeLabel(b.bondType) }}</p>
              </td>
              <td class="px-4 py-3 text-right">{{ fmt(b.faceValue) }}</td>
              <td class="px-4 py-3 text-right text-slate-500">{{ b.maturityDate }}</td>
              <td class="px-4 py-3 text-right text-emerald-600 font-semibold">{{ fmt(b.interestEarned) }}</td>
              <td class="px-4 py-3 text-right font-semibold">{{ fmt(b.currentValue) }}</td>
              <td class="px-4 py-3 text-right text-red-500">{{ fmt(b.earlyRedemptionFee) }}</td>
              <td class="px-4 py-3 text-right text-blue-700 font-bold">{{ fmt(b.netValueIfRedeemed) }}</td>
              <td class="px-4 py-3 text-center">
                <span :class="b.inFreeRedemptionWindow ? 'text-emerald-600' : 'text-slate-300'">
                  {{ b.inFreeRedemptionWindow ? '✔ Igen' : '–' }}
                </span>
              </td>
              <td class="px-4 py-3 text-right">
                <button @click="confirmDelete(b)" class="text-xs text-red-400 hover:text-red-600">✕</button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>

    <!-- ════════════════════════════════════════════════════════════════════
         MODAL – Kötvény hozzáadása
    ═════════════════════════════════════════════════════════════════════ -->
    <Teleport to="body">
      <div v-if="bondModal.open"
           class="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4"
           @click.self="guardedClose(
             !!(bondForm.faceValue || bondForm.name || bondForm.purchaseDate || bondForm.maturityDate),
             () => bondModal.open = false
           )">
        <div class="bg-white rounded-2xl shadow-2xl w-full max-w-2xl max-h-[90vh] overflow-y-auto">
          <div class="sticky top-0 bg-white border-b border-slate-100 px-6 py-4 flex items-center justify-between">
             <h3 class="font-bold text-slate-800">+ Új állampapír hozzáadása</h3>
             <button @click="guardedClose(
               !!(bondForm.faceValue || bondForm.name || bondForm.purchaseDate || bondForm.maturityDate),
               () => bondModal.open = false
             )" class="text-slate-400 hover:text-slate-700 text-lg">✕</button>
          </div>
          <form @submit.prevent="addBond" class="p-6 space-y-4">

            <!-- Alapadatok -->
            <p class="text-xs text-slate-500 font-semibold uppercase">Alapadatok</p>
            <div class="grid grid-cols-2 gap-4">
              <BondField label="Megnevezés" v-model="bondForm.name" />
              <div>
                <label class="block text-xs text-slate-500 mb-1 font-medium">Típus</label>
                <select v-model="bondForm.bondType"
                        class="w-full border border-slate-200 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-slate-300">
                  <option v-for="t in bondTypes" :key="t.value" :value="t.value">{{ t.label }}</option>
                </select>
              </div>
              <BondField label="Vásárlás dátuma" v-model="bondForm.purchaseDate" type="date" />
              <BondField label="Kamatszámítás kezdete" v-model="bondForm.bondStartingDate" type="date" />
              <BondField label="Lejárat dátuma" v-model="bondForm.maturityDate" type="date" />
              <BondField label="Névérték (Ft)" v-model.number="bondForm.faceValue" type="number" :format="true" />
            </div>

            <!-- Kamat -->
            <p class="text-xs text-slate-500 font-semibold uppercase mt-2">Kamat</p>
            <div class="flex items-center gap-3 mb-2">
              <label class="flex items-center gap-2 text-sm cursor-pointer">
                <input type="radio" v-model="bondForm.rateMode" value="flat" /> Fix kamat
              </label>
              <label class="flex items-center gap-2 text-sm cursor-pointer">
                <input type="radio" v-model="bondForm.rateMode" value="stepped" /> Lépcsős kamat (pl. MÁP Plusz)
              </label>
            </div>
            <div v-if="bondForm.rateMode === 'flat'" class="grid grid-cols-2 gap-4">
              <BondField label="Éves kamat (%)" v-model.number="bondForm.interestRatePercent" type="number" step="0.001" />
            </div>
            <div v-else class="grid grid-cols-3 gap-4">
              <BondField label="Kezdő kamat (%)" v-model.number="bondForm.startingInterestRatePercent" type="number" step="0.001" />
              <BondField label="Záró kamat (%)"  v-model.number="bondForm.endingInterestRatePercent"   type="number" step="0.001" />
              <BondField label="Lépcső (hónap)"  v-model.number="bondForm.interestStepMonths"           type="number" />
            </div>

            <!-- Korai kiváltás -->
            <p class="text-xs text-slate-500 font-semibold uppercase mt-2">Korai kiváltás (opcionális)</p>
            <div class="grid grid-cols-3 gap-4">
              <BondField label="Korai kiváltási díj (%)" v-model.number="bondForm.earlyRedemptionFeePercent" type="number" step="0.001" />
              <BondField label="Ingyenes ablak (hónap)" v-model.number="bondForm.freeRedemptionPeriodMonths" type="number" />
              <BondField label="Ablak hossza (nap)"     v-model.number="bondForm.freeRedemptionWindowDays"   type="number" />
            </div>

            <!-- Egyéb -->
            <p class="text-xs text-slate-500 font-semibold uppercase mt-2">Egyéb</p>
            <div class="grid grid-cols-2 gap-4">
              <BondField label="Futamidő (hónap)"       v-model.number="bondForm.durationMonths" type="number" />
              <BondField label="Megjegyzés"              v-model="bondForm.notes" />
            </div>

            <div class="flex gap-3 pt-2">
              <button type="submit" :disabled="bondModal.saving"
                      class="flex-1 py-2.5 bg-slate-800 text-white rounded-xl font-semibold hover:bg-slate-700 disabled:opacity-50">
                {{ bondModal.saving ? 'Mentés…' : '💾 Mentés' }}
              </button>
              <button type="button" @click="bondModal.open = false"
                      class="px-4 py-2.5 bg-slate-100 text-slate-600 rounded-xl font-semibold hover:bg-slate-200">
                Mégsem
              </button>
            </div>
          </form>
        </div>
      </div>
    </Teleport>

    <!-- ════════════════════════════════════════════════════════════════════
         MODAL – Törlés megerősítése
    ═════════════════════════════════════════════════════════════════════ -->
    <Teleport to="body">
      <div v-if="deleteModal.open"
           class="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4"
           @click.self="deleteModal.open = false">
        <div class="bg-white rounded-2xl shadow-2xl p-8 w-full max-w-sm text-center">
          <p class="text-2xl mb-3">🗑</p>
          <h3 class="font-bold text-slate-800 mb-2">Kötvény törlése</h3>
          <p class="text-sm text-slate-500 mb-6">
            Biztosan törli a <strong>{{ deleteModal.bond?.name || deleteModal.bond?.bondType }}</strong> kötvényt?
            Ez a művelet nem visszavonható.
          </p>
          <div class="flex gap-3">
            <button @click="doDelete" :disabled="deleteModal.loading"
                    class="flex-1 py-2.5 bg-red-600 text-white rounded-xl font-semibold hover:bg-red-700 disabled:opacity-50">
              {{ deleteModal.loading ? 'Törlés…' : 'Igen, törlés' }}
            </button>
            <button @click="deleteModal.open = false"
                    class="flex-1 py-2.5 bg-slate-100 text-slate-600 rounded-xl font-semibold hover:bg-slate-200">
              Mégsem
            </button>
          </div>
        </div>
      </div>
    </Teleport>

  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, defineComponent, h } from 'vue'
import { savingsApi } from '../api/index.js'
import { formatNum, parseNum } from '../utils/numberFormat.js'
import { guardedClose } from '../composables/useModalGuard.js'

// ── Formázó ───────────────────────────────────────────────────────────────────
const fmt = (val) => val != null
  ? new Intl.NumberFormat('hu-HU', { style: 'currency', currency: 'HUF', maximumFractionDigits: 0 }).format(val)
  : '–'

const bondTypeLabel = (t) => ({
  MAP_PLUS:    'MÁP Plusz',
  DKJ:         'DKJ',
  FIX_MAP:     'Fix MÁP',
  BONUS_MAP:   'Bónusz MÁP',
  PREMIUM_MAP: 'Prémium MÁP',
  BABA_KOTVENY:'Baba Kötvény',
}[t] || t)

const bondTypes = [
  { value: 'MAP_PLUS',    label: 'MÁP Plusz'     },
  { value: 'DKJ',         label: 'DKJ'            },
  { value: 'FIX_MAP',     label: 'Fix MÁP'        },
  { value: 'BONUS_MAP',   label: 'Bónusz MÁP'     },
  { value: 'PREMIUM_MAP', label: 'Prémium MÁP'    },
  { value: 'BABA_KOTVENY',label: 'Baba Kötvény'   },
]

// ── Kis segédkomponensek ──────────────────────────────────────────────────────
const SummaryCard = defineComponent({
  props: ['label', 'value', 'sub', 'big', 'green', 'warn'],
  setup(p) {
    return () => h('div', {
      class: `bg-white rounded-xl shadow p-4 ${p.big ? 'col-span-1' : ''}`,
    }, [
      h('p', { class: 'text-xs text-slate-400 mb-1' }, p.label),
      h('p', {
        class: [
          p.big   ? 'text-2xl font-extrabold' : 'text-lg font-bold',
          p.green ? 'text-emerald-600' : p.warn ? 'text-red-500' : 'text-slate-800',
        ].join(' '),
      }, new Intl.NumberFormat('hu-HU', { style: 'currency', currency: 'HUF', maximumFractionDigits: 0 }).format(p.value ?? 0)),
      p.sub && h('p', { class: 'text-xs text-slate-400 mt-0.5' }, p.sub),
    ])
  },
})

const ProfileField = defineComponent({
  props: ['label', 'hint', 'modelValue'],
  emits: ['update:modelValue'],
  setup(p, { emit }) {
    return () => h('div', [
      h('label', { class: 'block text-xs text-slate-500 mb-1 font-medium' }, p.label),
      h('input', {
        type: 'text',
        inputmode: 'numeric',
        class: 'w-full border border-slate-200 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-slate-300',
        value: formatNum(p.modelValue),
        onInput: e => emit('update:modelValue', parseNum(e.target.value)),
      }),
      p.hint && h('p', { class: 'text-xs text-slate-400 mt-0.5' }, p.hint),
    ])
  },
})

const BondField = defineComponent({
  props: ['label', 'modelValue', 'type', 'step', 'format'],
  emits: ['update:modelValue'],
  setup(p, { emit }) {
    return () => {
      const isFormatted = p.format && p.type === 'number'
      return h('div', [
        h('label', { class: 'block text-xs text-slate-500 mb-1 font-medium' }, p.label),
        h('input', {
          type: isFormatted ? 'text' : (p.type || 'text'),
          inputmode: isFormatted ? 'numeric' : undefined,
          step: isFormatted ? undefined : p.step,
          class: 'w-full border border-slate-200 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-slate-300',
          value: isFormatted ? formatNum(p.modelValue) : p.modelValue,
          onInput: e => emit('update:modelValue', isFormatted ? parseNum(e.target.value) : p.type === 'number' ? +e.target.value : e.target.value),
        }),
      ])
    }
  },
})

// ── Profil állapot ────────────────────────────────────────────────────────────
const profile = ref({
  currentSavings: 0, monthlyContribution: 0, partnerContribution: 0, fundamentaAmount: 0,
  applicantAge: 30, partnerAge: 26, isMarried: false,
  existingChildren: 0, plannedChildren: 0, isFirstHome: true,
  netHouseholdIncome: 0, existingMonthlyDebt: 0,
})
const profileSaving = ref(false)
const householdOpen = ref(true)

async function loadProfile() {
  const res = await savingsApi.getProfile()
  profile.value = res.data.data
}

async function saveProfile() {
  profileSaving.value = true
  try {
    const res = await savingsApi.saveProfile(profile.value)
    profile.value = res.data.data
  } finally {
    profileSaving.value = false
  }
}

// ── Vetítés állapot ───────────────────────────────────────────────────────────
const projection = reactive({
  targetYearMonth:    new Date(Date.now() + 365 * 24 * 3600 * 1000).toISOString().slice(0, 7),
  includeBondInterest: true,
  ignoreFees:         false,
  loading:            false,
  result:             null,
})

async function runProjection() {
  projection.loading = true
  projection.result  = null
  try {
    const res = await savingsApi.project({
      targetYearMonth:    projection.targetYearMonth,
      includeBondInterest: projection.includeBondInterest,
      ignoreFees:         projection.ignoreFees,
    })
    projection.result = res.data.data
  } finally {
    projection.loading = false
  }
}

// ── Kötvény portfólió ─────────────────────────────────────────────────────────
const portfolio = ref(null)
const bondDate  = ref(new Date().toISOString().slice(0, 10))

async function loadBonds() {
  const res = await savingsApi.getBonds(bondDate.value)
  portfolio.value = res.data.data
}

// ── Kötvény hozzáadása ────────────────────────────────────────────────────────
const emptyBondForm = () => ({
  name: '', bondType: 'MAP_PLUS',
  purchaseDate: '', bondStartingDate: '', maturityDate: '',
  durationMonths: null, faceValue: null,
  rateMode: 'flat',
  interestRatePercent: null,
  startingInterestRatePercent: null, endingInterestRatePercent: null, interestStepMonths: null,
  earlyRedemptionFeePercent: null, freeRedemptionPeriodMonths: null, freeRedemptionWindowDays: null,
  notes: '',
})

const bondForm  = ref(emptyBondForm())
const bondModal = ref({ open: false, saving: false })

async function addBond() {
  bondModal.value.saving = true
  try {
    const { rateMode, ...rest } = bondForm.value
    const payload = {
      ...rest,
      // Lépcsős mód esetén fix kamat null
      interestRatePercent:         rateMode === 'flat'    ? rest.interestRatePercent : null,
      startingInterestRatePercent: rateMode === 'stepped' ? rest.startingInterestRatePercent : null,
      endingInterestRatePercent:   rateMode === 'stepped' ? rest.endingInterestRatePercent   : null,
      interestStepMonths:          rateMode === 'stepped' ? rest.interestStepMonths           : null,
    }
    await savingsApi.saveBond(payload)   // was: addBond (bug fix)
    bondForm.value  = emptyBondForm()
    bondModal.value.open = false
    await loadBonds()
  } finally {
    bondModal.value.saving = false
  }
}

// ── Kötvény törlése ────────────────────────────────────────────────────────────
const deleteModal = ref({ open: false, bond: null, loading: false })

function confirmDelete(bond) {
  deleteModal.value = { open: true, bond, loading: false }
}

async function doDelete() {
  deleteModal.value.loading = true
  try {
    await savingsApi.removeBond(deleteModal.value.bond.id)
    deleteModal.value.open = false
    await loadBonds()
  } finally {
    deleteModal.value.loading = false
  }
}

// ── Megtakarítási trajektória ─────────────────────────────────────────────────

const CHT_W = 600
const CHT_H = 100

const trajectoryGoal = ref(null)

/**
 * Builds month-by-month trajectory data from the savings profile and bond portfolio.
 * Face values are already included in currentSavings; at maturity we add the interest gain.
 */
const trajectoryChartData = computed(() => {
  const startSavings = Number(profile.value.currentSavings || 0)
  const monthly      = Number(profile.value.monthlyContribution || 0)
  const bonds        = portfolio.value?.bonds ?? []

  // Determine horizon: at least 36 months, or last bond maturity + 6 months
  const today = new Date()
  let horizonMonths = 36
  bonds.forEach(b => {
    if (!b.maturityDate) return
    const mat  = new Date(b.maturityDate)
    const diff = (mat.getFullYear() - today.getFullYear()) * 12 + mat.getMonth() - today.getMonth()
    if (diff + 6 > horizonMonths) horizonMonths = diff + 6
  })
  horizonMonths = Math.min(horizonMonths, 120) // cap at 10 years

  // Build monthly data points
  const pts = []
  for (let m = 0; m <= horizonMonths; m++) {
    const date  = new Date(today.getFullYear(), today.getMonth() + m, 1)
    let total   = startSavings + monthly * m
    // At bond maturity month, add the interest earned (maturity value - face value)
    bonds.forEach(b => {
      if (!b.maturityDate) return
      const mat = new Date(b.maturityDate)
      const isMaturityMonth = mat.getFullYear() === date.getFullYear() && mat.getMonth() === date.getMonth()
      if (isMaturityMonth) {
        total += Math.max(0, Number(b.expectedMaturityValue || b.faceValue || 0) - Number(b.faceValue || 0))
      }
    })
    pts.push({ m, date, total })
  }

  const maxVal  = Math.max(...pts.map(p => p.total), trajectoryGoal.value || 0) * 1.08
  if (maxVal <= 0) return { line: '', area: '', maturities: [], yearTicks: [], horizonMonths, finalValue: 0, goalY: null }

  const toX = (m)   => (m / horizonMonths) * CHT_W
  const toY = (val) => CHT_H - (val / maxVal) * (CHT_H - 12)   // leave 12px top margin for goal line label

  // SVG paths
  const linePts = pts.map((p, i) => `${i === 0 ? 'M' : 'L'} ${toX(p.m).toFixed(1)},${toY(p.total).toFixed(1)}`).join(' ')
  const area    = `${linePts} L ${toX(horizonMonths).toFixed(1)},${CHT_H} L 0,${CHT_H} Z`

  // Bond maturity dots — find the month where each bond matures
  const maturities = []
  bonds.forEach(b => {
    if (!b.maturityDate) return
    const mat  = new Date(b.maturityDate)
    const mIdx = (mat.getFullYear() - today.getFullYear()) * 12 + mat.getMonth() - today.getMonth()
    if (mIdx >= 0 && mIdx <= horizonMonths) {
      const pt = pts[mIdx]
      maturities.push({ x: parseFloat(toX(mIdx).toFixed(1)), cy: parseFloat(toY(pt.total).toFixed(1)) })
    }
  })

  // Year tick labels (every January)
  const yearTicks = []
  for (let m = 0; m <= horizonMonths; m++) {
    const d = new Date(today.getFullYear(), today.getMonth() + m, 1)
    if (d.getMonth() === 0) {   // January
      yearTicks.push({ x: parseFloat(toX(m).toFixed(1)), label: String(d.getFullYear()) })
    }
  }

  const goalY = trajectoryGoal.value
    ? parseFloat(toY(Number(trajectoryGoal.value)).toFixed(1))
    : null

  return {
    line: linePts,
    area,
    maturities,
    yearTicks,
    horizonMonths,
    finalValue: Math.round(pts.at(-1)?.total ?? 0),
    goalY,
  }
})

// ── Betöltés ──────────────────────────────────────────────────────────────────
onMounted(async () => {
  await Promise.all([loadProfile(), loadBonds()])
})
</script>

