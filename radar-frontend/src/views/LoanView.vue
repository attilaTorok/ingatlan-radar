<template>
  <div class="space-y-6">
    <h2 class="text-xl font-bold text-slate-700">🏦 Hiteltervező</h2>

    <div class="grid grid-cols-1 xl:grid-cols-3 gap-6 items-start">

      <!-- ── BAL OSZLOP ────────────────────────────────────────────────────── -->
      <div class="xl:col-span-2 space-y-6">

        <!-- Forgatókönyv alapadatai -->
        <div class="bg-white rounded-2xl shadow p-6">
          <h3 class="font-semibold text-slate-600 mb-4">Forgatókönyv részletei</h3>
          <div class="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div class="sm:col-span-2">
              <Field label="Megnevezés" v-model="form.name" type="text" />
            </div>
            <Field label="Ingatlan ára (Ft)"             v-model.number="form.propertyPrice"    type="number" :format="true" />
            <Field label="Önerő (Ft)"                    v-model.number="form.ownContribution"  type="number" :format="true" />
            <Field label="Havi nettó jövedelem (Ft)"     v-model.number="form.netMonthlyIncome" type="number" :format="true" />
            <Field label="Megjegyzés (opcionális)"        v-model="form.notes"                   type="text" />
          </div>

          <!-- Felújítási költség -->
          <label class="flex items-start gap-3 cursor-pointer select-none mt-5 pt-5 border-t border-slate-100">
            <input type="checkbox" v-model="form.includeRenovationCosts"
                   class="mt-0.5 h-4 w-4 rounded border-slate-300 accent-slate-700 cursor-pointer shrink-0" />
            <span class="text-sm text-slate-600">
              <span class="font-medium">Felújítási és szerzési költségek beleszámítása</span>
              <span class="block text-xs text-slate-400 mt-0.5">
                <strong>10% felújítási tartalék</strong> + <strong>4% vagyonszerzési illeték</strong>
                az ingatlan árára — pl. 80 M → 91,2 M összköltség. A fedezetlen rész is ehhez igazodik.
              </span>
            </span>
          </label>
        </div>

        <!-- Hitelkonstrukciók -->
        <div>
          <h3 class="font-semibold text-slate-600 mb-3">Hitelkombináció kiválasztása</h3>

          <div v-if="loadingTypes" class="text-center text-slate-400 py-10 text-sm">
            Hitelkonstrukciók betöltése…
          </div>

          <div v-else-if="typeError"
               class="bg-red-50 border border-red-200 text-red-600 rounded-xl p-4 text-sm">
            {{ typeError }}
          </div>

          <div v-else class="space-y-3">
            <div v-for="comp in components" :key="comp.code"
                 class="bg-white rounded-2xl shadow overflow-hidden border-2 transition-all duration-150"
                 :class="comp.enabled ? 'border-slate-700' : 'border-transparent'">

              <!-- Card header / toggle row -->
              <div class="flex items-start gap-4 px-6 py-4 cursor-pointer"
                   @click="comp.enabled = !comp.enabled">
                <div class="pt-0.5 shrink-0">
                  <input type="checkbox" :checked="comp.enabled"
                         @click.stop="comp.enabled = !comp.enabled"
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

              <!-- Expanded detail fields -->
              <transition name="slide">
                <div v-if="comp.enabled"
                     class="border-t border-slate-100 px-6 pt-4 pb-5 grid grid-cols-1 sm:grid-cols-2 gap-4 bg-slate-50/60">

                  <Field :label="comp.maxAmount
                                  ? `Összeg (Ft, max ${fmtShort(comp.maxAmount)})`
                                  : 'Összeg (Ft)'"
                         v-model.number="comp.requestedAmount"
                         type="number" :format="true"
                         :placeholder="comp.maxAmount
                                         ? `Üres → max (${fmtShort(comp.maxAmount)})`
                                         : 'Adja meg az összeget'" />

                  <Field :label="`Futamidő (év, max ${comp.maxTermYears})`"
                         v-model.number="comp.termYears"
                         type="number"
                         :placeholder="`Üres → max (${comp.maxTermYears})`" />

                  <!-- Piaci: kötelező kamat megadása -->
                  <Field v-if="comp.requiresUserRate"
                         label="Kamatláb (%) – kötelező"
                         v-model.number="comp.interestRatePercent"
                         type="number" step="0.1" placeholder="pl. 7.0" />

                  <!-- Gyermek-mezők: BABAVARO + CSOK_PLUSZ -->
                  <template v-if="comp.hasChildEvents">
                    <Field v-if="comp.code === 'CSOK_PLUSZ'"
                           label="Meglévő gyermekek száma"
                           v-model.number="comp.childrenExisting"
                           type="number" placeholder="0" />

                    <Field :label="comp.code === 'BABAVARO'
                                    ? 'Vállalt gyermekek'
                                    : 'Összes gyermek (meglévő + vállalt)'"
                           v-model.number="comp.childrenUndertaken"
                           type="number" placeholder="0" />

                    <Field label="Igénylés óta született gyermekek"
                           v-model.number="comp.childrenBorn"
                           type="number" placeholder="0" />

                    <!-- Babaváró büntetőkamat -->
                    <div v-if="comp.code === 'BABAVARO'" class="sm:col-span-2">
                      <Field label="Büntetőkamat referencia (%, alap: 12%)"
                             v-model.number="comp.penaltyReferenceRatePercent"
                             type="number" step="0.1" placeholder="12" />
                      <p class="text-xs text-slate-400 mt-1">
                        Csak az „5 éven belül nem született gyermek" forgatókönyvhöz töltse ki.
                      </p>
                    </div>
                  </template>

                </div>
              </transition>

            </div>
          </div>
        </div>

        <!-- Actions -->
        <div class="flex gap-3">
          <button @click="calculate" :disabled="calculating || !canCalculate"
                  class="flex-1 py-3 bg-slate-800 text-white rounded-xl text-sm font-semibold
                         hover:bg-slate-700 disabled:opacity-40 disabled:cursor-not-allowed transition-colors">
            {{ calculating ? '⏳ Számítás folyamatban…' : '⚡ Forgatókönyv kiszámítása' }}
          </button>
          <button @click="saveProfile" :disabled="!canSaveProfile"
                  title="Profil mentése az Ingatlanok oldalon való felhasználáshoz"
                  class="px-5 py-3 border-2 rounded-xl text-sm font-semibold transition-colors
                         disabled:opacity-40 disabled:cursor-not-allowed"
                  :class="form.profileId
                    ? 'border-violet-500 bg-violet-50 text-violet-700 hover:bg-violet-100'
                    : 'border-violet-300 text-violet-600 hover:bg-violet-50'">
            {{ form.profileId ? '📌 Profil frissítése' : '📌 Profil mentése' }}
          </button>
          <button @click="resetForm"
                  class="px-5 py-3 border border-slate-200 text-slate-500 rounded-xl text-sm
                         hover:bg-slate-50 transition-colors">
            Törlés
          </button>
        </div>

        <p v-if="calcError"
           class="text-red-500 text-sm bg-red-50 border border-red-200 rounded-xl px-4 py-3">
          {{ calcError }}
        </p>
      </div>

      <!-- ── RIGHT COLUMN: results ─────────────────────────────────────────── -->
      <div class="xl:sticky xl:top-6 space-y-4">
        <div class="bg-white rounded-2xl shadow p-6">
          <h3 class="font-semibold text-slate-600 mb-4">Eredmények</h3>

          <div v-if="!result" class="flex flex-col items-center justify-center py-12 text-center">
            <p class="text-3xl mb-2">🏗️</p>
            <p class="text-slate-400 text-sm">
              Adja meg a paramétereket, majd kattintson a <strong>Kiszámítása</strong> gombra.
            </p>
          </div>

          <div v-else class="space-y-5">

            <!-- Összesítők -->
            <div class="space-y-3">
              <Stat label="Szükséges hitel összesen"   :value="fmt(result.totalLoanAmount)" big />
              <Stat label="Havi törlesztő (1. év)"      :value="fmt(result.totalMonthlyPaymentYear1)" />
              <Stat label="Havi törlesztő (2. évtől)"   :value="fmt(result.totalMonthlyPayment)" big accent />
              <Stat label="Teljes visszafizetés"         :value="fmt(result.totalEffectiveRepayment)" />
              <Stat v-if="result.totalForgiven && result.totalForgiven !== '0'"
                    label="Elengedett tőke"
                    :value="fmt(result.totalForgiven)" />
            </div>

            <!-- Fedezettség sáv -->
            <div class="rounded-xl px-4 py-3 text-sm font-medium"
                 :class="result.fundingGap > 0
                   ? 'bg-red-50 border border-red-200 text-red-700'
                   : 'bg-emerald-50 border border-emerald-200 text-emerald-700'">
              <span v-if="result.fundingGap > 0">
                ⚠ Fedezetlen rész: {{ fmt(result.fundingGap) }}
              </span>
              <span v-else-if="result.fundingGap < 0">
                ✅ Teljesen fedezve ({{ fmt(Math.abs(result.fundingGap)) }} többlet)
              </span>
              <span v-else>✅ Pontosan fedezve – nincs fedezetlen rész</span>
            </div>

            <!-- JTM Affordability gauge -->
            <div class="space-y-2">
              <p class="text-xs font-semibold text-slate-500 uppercase tracking-wide">📊 JTM Megfelelőség</p>

              <!-- Nincs jövedelem -->
              <div v-if="!jtmStats"
                   class="text-xs text-slate-400 italic bg-slate-50 rounded-lg px-3 py-2">
                {{ result.jtmNote }}
              </div>

              <!-- Full gauge -->
              <template v-else>
                <!-- Bar -->
                <div class="relative pt-6">
                  <!-- Limit label (floats above the marker) -->
                  <div class="absolute top-0 -translate-x-1/2 text-[10px] font-semibold whitespace-nowrap"
                       :style="`left: ${jtmStats.limitPct}%`"
                       :class="jtmStats.isExceeded ? 'text-red-600' : 'text-slate-500'">
                    {{ jtmStats.limitPct }}% JTM limit
                  </div>

                  <!-- Track -->
                  <div class="relative h-4 bg-slate-100 rounded-full overflow-hidden">
                    <!-- Fill -->
                    <div class="h-full rounded-full transition-all duration-700"
                         :style="`width: ${jtmStats.barPct}%`"
                         :class="{
                           'bg-emerald-500': jtmStats.status === 'safe',
                           'bg-amber-400':   jtmStats.status === 'warning',
                           'bg-red-500':     jtmStats.status === 'exceeded',
                         }" />
                  </div>

                  <!-- Limit marker line (sits on top of track, not clipped) -->
                  <div class="absolute top-6 bottom-0 w-0.5 -translate-x-1/2 pointer-events-none"
                       :style="`left: ${jtmStats.limitPct}%`"
                       :class="jtmStats.isExceeded ? 'bg-red-500' : 'bg-slate-500'" />
                </div>

                <!-- Percentage labels -->
                <div class="flex justify-between text-[10px] text-slate-400 px-0.5">
                  <span>0 %</span>
                  <span :class="{
                    'text-emerald-600 font-semibold': jtmStats.status === 'safe',
                    'text-amber-600 font-semibold':   jtmStats.status === 'warning',
                    'text-red-600 font-bold':          jtmStats.status === 'exceeded',
                  }">{{ jtmStats.usedPct }} % used</span>
                  <span>100 %</span>
                </div>

                <!-- Summary row -->
                <div class="flex items-center justify-between text-xs pt-1 border-t border-slate-100">
                  <span class="text-slate-500">
                    Havi törlesztő: <strong>{{ fmt(jtmStats.monthly) }}</strong>
                  </span>
                  <span class="text-slate-500">
                    Korlát: <strong>{{ fmt(jtmStats.limit) }}</strong>
                  </span>
                </div>

                <!-- Exceeded warning -->
                <div v-if="jtmStats.isExceeded"
                     class="bg-red-50 border border-red-200 text-red-700 rounded-xl px-3 py-2 text-xs font-semibold">
                  ⚠ Havi törlesztő túllépi a JTM-korlátot {{ fmt(jtmStats.monthly - jtmStats.limit) }}-vel!
                </div>

                <!-- Near-limit warning -->
                <div v-else-if="jtmStats.status === 'warning'"
                     class="bg-amber-50 border border-amber-200 text-amber-700 rounded-xl px-3 py-2 text-xs">
                  ⚡ Közel a JTM-korláthoz – csak {{ fmt(jtmStats.limit - jtmStats.monthly) }} tartalék maradt.
                </div>
              </template>
            </div>

            <!-- Felújítási / szerzési költség -->
            <div v-if="result.renovationCosts != null"
                 class="rounded-xl bg-amber-50 border border-amber-200 p-4 text-sm space-y-1">
              <p class="font-semibold text-amber-800 mb-2">📐 Teljes szerzési költség</p>
              <div class="flex justify-between text-slate-600">
                <span>Ingatlan ára</span>
                <span class="font-medium">{{ fmt(result.propertyPrice) }}</span>
              </div>
              <div class="flex justify-between text-slate-600">
                <span>Felújítási tartalék (10%)</span>
                <span class="font-medium text-amber-700">+ {{ fmt(result.renovationCosts) }}</span>
              </div>
              <div class="flex justify-between text-slate-600">
                <span>Vagyonszerzési illeték (4%)</span>
                <span class="font-medium text-amber-700">+ {{ fmt(result.transferTax) }}</span>
              </div>
              <div class="flex justify-between border-t border-amber-200 pt-2 mt-1 font-bold text-amber-900">
                <span>Teljes szerzési összköltség</span>
                <span>{{ fmt(result.totalAcquisitionCost) }}</span>
              </div>
            </div>

            <!-- Hitelenként -->
            <div v-if="result.components?.length" class="space-y-2">
              <p class="text-xs font-semibold text-slate-500 uppercase tracking-wide">Hitelenként</p>
              <div v-for="c in result.components" :key="c.loanType"
                   class="bg-slate-50 rounded-xl p-4 text-sm space-y-1.5">
                <p class="font-semibold text-slate-700">{{ c.loanTypeName }}</p>
                <div class="grid grid-cols-2 gap-x-4 gap-y-1 text-xs text-slate-500">
                  <span>Jóváhagyott</span>    <span class="text-right font-medium text-slate-700">{{ fmt(c.approvedAmount) }}</span>
                  <span>Kamat</span>           <span class="text-right">{{ c.interestRatePercent }} %</span>
                  <span>Futamidő</span>        <span class="text-right">{{ c.termYears }} év</span>
                  <span>Havi (2. évtől)</span> <span class="text-right font-medium text-emerald-700">{{ fmt(c.monthlyPaymentFromYear2) }}</span>
                  <template v-if="c.totalForgiven && c.totalForgiven !== '0'">
                    <span>Elengedve</span>    <span class="text-right font-medium text-emerald-600">{{ fmt(c.totalForgiven) }}</span>
                  </template>
                  <template v-if="c.amountCapped">
                    <span class="col-span-2 text-orange-500 font-medium">⚠ Összeg törvényi maximumra korlátozva</span>
                  </template>
                </div>

                <!-- Gyermek-kedvezmények -->
                <div v-if="c.events?.length" class="mt-1 pt-2 border-t border-slate-200 space-y-1">
                  <p class="text-xs font-medium text-slate-500">Gyermek-kedvezmények:</p>
                  <p v-for="(ev, i) in c.events" :key="i" class="text-xs text-slate-400 leading-snug">
                    • {{ ev.description }}
                  </p>
                </div>

                <!-- ── Törlesztési ütemterv ── -->
                <div class="mt-1 pt-2 border-t border-slate-200">
                  <button @click="toggleSchedule(c.loanType)"
                          class="text-xs text-slate-500 hover:text-slate-700 font-medium flex items-center gap-1 transition-colors">
                    <span>{{ expandedSchedules[c.loanType] ? '▲' : '▼' }}</span>
                    <span>{{ expandedSchedules[c.loanType] ? 'Törlesztési ütemterv elrejtése' : 'Törlesztési ütemterv megjelenítése' }}</span>
                  </button>

                  <div v-if="expandedSchedules[c.loanType]" class="mt-3 space-y-3">

                    <!-- Fennálló tőke grafikon -->
                    <div class="rounded-lg bg-white border border-slate-200 p-3">
                      <p class="text-[10px] text-slate-400 mb-2 font-medium uppercase tracking-wide">
                        Fennálló tőke időben
                      </p>
                      <svg :viewBox="`0 0 ${SVG_W} ${SVG_H}`" class="w-full" preserveAspectRatio="none">
                        <defs>
                          <linearGradient :id="`grad-${c.loanType}`" x1="0" y1="0" x2="0" y2="1">
                            <stop offset="0%" stop-color="#10b981" stop-opacity="0.35"/>
                            <stop offset="100%" stop-color="#10b981" stop-opacity="0.04"/>
                          </linearGradient>
                        </defs>
                        <!-- Area fill -->
                        <path :d="chartPathFor(c).area" :fill="`url(#grad-${c.loanType})`"/>
                        <!-- Balance line -->
                        <path :d="chartPathFor(c).line"
                              fill="none" stroke="#10b981" stroke-width="2"
                              stroke-linecap="round" stroke-linejoin="round"/>
                        <!-- Event dots -->
                        <circle v-for="pt in chartPathFor(c).eventPts" :key="pt.x"
                                :cx="pt.x" :cy="pt.y" r="3.5"
                                fill="#f59e0b" stroke="white" stroke-width="1.5"/>
                      </svg>
                      <div class="flex justify-between text-[9px] text-slate-400 mt-1 px-0.5">
                        <span>0</span>
                        <span>{{ Math.round(c.termYears / 2) }}. év</span>
                        <span>{{ c.termYears }}. év</span>
                      </div>
                      <div class="flex items-center gap-3 mt-1.5 text-[9px] text-slate-400">
                        <span class="flex items-center gap-1"><span class="w-3 h-0.5 bg-emerald-500 inline-block rounded"/>Fennálló tőke</span>
                        <span v-if="chartPathFor(c).eventPts.length" class="flex items-center gap-1">
                          <span class="w-2.5 h-2.5 rounded-full bg-amber-400 inline-block"/>Kedvezmény esemény
                        </span>
                      </div>
                    </div>

                    <!-- Éves ütemterv tábla -->
                    <div class="overflow-x-auto rounded-lg border border-slate-200">
                      <table class="w-full text-xs">
                        <thead class="bg-slate-100">
                          <tr>
                            <th class="px-3 py-1.5 text-left  text-slate-500 font-medium">Év</th>
                            <th class="px-3 py-1.5 text-right text-slate-500 font-medium">Fizetett</th>
                            <th class="px-3 py-1.5 text-right text-red-400    font-medium">Kamat</th>
                            <th class="px-3 py-1.5 text-right text-slate-500 font-medium">Tőke</th>
                            <th class="px-3 py-1.5 text-right text-slate-500 font-medium">Fennmaradó</th>
                          </tr>
                        </thead>
                        <tbody class="divide-y divide-slate-100">
                          <template v-for="row in schedulesById[c.loanType]" :key="row.year">
                            <tr :class="row.note ? 'bg-emerald-50/70' : 'hover:bg-white/70'">
                              <td class="px-3 py-1.5 font-medium text-slate-600">{{ row.year }}</td>
                              <td class="px-3 py-1.5 text-right text-slate-600">{{ fmtM(row.payment) }}</td>
                              <td class="px-3 py-1.5 text-right text-red-400">{{ fmtM(row.interest) }}</td>
                              <td class="px-3 py-1.5 text-right text-slate-600">{{ fmtM(row.principal) }}</td>
                              <td class="px-3 py-1.5 text-right font-semibold"
                                  :class="row.balance === 0 ? 'text-emerald-600' : 'text-slate-700'">
                                {{ fmtM(row.balance) }}
                              </td>
                            </tr>
                            <tr v-if="row.note">
                              <td colspan="5" class="px-3 pb-2 text-[10px] text-emerald-700 italic bg-emerald-50/70">
                                🎉 {{ row.note }}
                              </td>
                            </tr>
                          </template>
                        </tbody>
                      </table>
                    </div>
                    <p class="text-[10px] text-slate-400 italic">
                      * Az esemény időzítése modellezett (1., 3., 5. év). A szünetelt hónapok nem láthatók a táblában.
                    </p>

                  </div>
                </div>

              </div>
            </div>

            <!-- Save to comparison -->
            <div class="pt-2 border-t border-slate-100">
              <button @click="saveToComparison"
                      class="w-full py-2 rounded-xl border-2 border-dashed border-slate-300 text-slate-500 text-xs
                             font-semibold hover:border-slate-500 hover:text-slate-700 transition-colors">
                💾 Mentés összehasonlítási táblázatba
              </button>
            </div>

          </div>
        </div>
      </div>

    </div>

    <!-- ── Forgatókönyv összehasonlítás ───────────────────────────────────── -->
    <div v-if="savedScenarios.length" class="bg-white rounded-2xl shadow overflow-hidden">
      <div class="flex items-center justify-between px-6 py-4 border-b border-slate-100">
        <h3 class="font-semibold text-slate-600">
          📋 Forgatókönyvek összehasonlítása
          <span class="ml-2 text-xs font-normal text-slate-400">({{ savedScenarios.length }} mentve · delta az elsőhöz képest)</span>
        </h3>
        <button @click="savedScenarios = []"
                class="text-xs text-red-400 hover:text-red-600 transition-colors">
          Összes törlése
        </button>
      </div>

      <div class="overflow-x-auto">
        <table class="w-full text-sm">
          <thead>
            <tr class="bg-slate-50 border-b border-slate-100">
              <th class="px-4 py-3 text-left text-xs text-slate-400 font-medium w-44 sticky left-0 bg-slate-50">
                Jellemző
              </th>
              <th v-for="(s, i) in savedScenarios" :key="s.id"
                  class="px-4 py-3 text-right text-xs min-w-[10rem]"
                  :class="i === 0 ? 'bg-slate-100/60' : ''">
                <div class="flex items-start justify-between gap-2">
                  <span class="text-left font-semibold"
                        :class="i === 0 ? 'text-slate-700' : 'text-slate-600'">
                    {{ s.name }}
                    <span v-if="i === 0"
                          class="ml-1 text-[9px] bg-slate-300 text-slate-600 rounded px-1 align-middle">
                      alap
                    </span>
                  </span>
                  <button @click="savedScenarios.splice(i, 1)"
                          class="text-red-300 hover:text-red-500 shrink-0 text-base leading-none">
                    ✕
                  </button>
                </div>
                <div class="text-slate-400 font-normal text-left mt-0.5">{{ s.savedAt }}</div>
              </th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-50">
            <tr v-for="metric in comparisonMetrics" :key="metric.key"
                class="hover:bg-slate-50/70 transition-colors">
              <td class="px-4 py-2.5 text-xs text-slate-500 font-medium sticky left-0 bg-white">
                {{ metric.label }}
              </td>
              <td v-for="(s, i) in savedScenarios" :key="s.id"
                  class="px-4 py-2.5 text-right align-top"
                  :class="i === 0 ? 'bg-slate-50/40' : ''">
                <!-- Primary value -->
                <span class="font-medium text-slate-700 text-xs">
                  {{ metric.fmt(s[metric.key]) }}
                </span>
                <!-- Delta badge (non-reference scenarios only) -->
                <template v-if="i > 0 && s[metric.key] != null && savedScenarios[0][metric.key] != null && metric.dir">
                  <span class="block text-[10px] font-semibold mt-0.5"
                        :class="deltaClass(metric, Number(s[metric.key]), Number(savedScenarios[0][metric.key]))">
                    {{ deltaStr(metric, Number(s[metric.key]), Number(savedScenarios[0][metric.key])) }}
                  </span>
                </template>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- ── Mentett hitelprofilok ───────────────────────────────────────────── -->
    <div v-if="savedProfiles.length || profilesLoading" class="bg-white rounded-2xl shadow overflow-hidden">
      <div class="flex items-center justify-between px-6 py-4 border-b border-slate-100">
        <h3 class="font-semibold text-slate-600">
          📌 Mentett hitelprofilok
          <span class="ml-2 text-xs font-normal text-slate-400">
            ({{ savedProfiles.length }} profil · használható az Ingatlanok oldalon)
          </span>
        </h3>
        <button v-if="savedProfiles.length" @click="clearAllProfiles"
                class="text-xs text-red-400 hover:text-red-600 transition-colors">
          Összes törlése
        </button>
      </div>
      <div v-if="profilesLoading" class="text-center text-slate-400 text-sm py-8">
        Profilok betöltése…
      </div>
      <div v-else class="p-4 grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-3">
        <div v-for="profile in savedProfiles" :key="profile.id"
             class="relative flex flex-col gap-2 p-4 rounded-xl border transition-colors"
             :class="form.profileId === profile.id
               ? 'bg-violet-50 border-violet-300'
               : 'bg-slate-50 border-slate-100'">
          <button @click="deleteProfile(profile.id)"
                  class="absolute top-3 right-3 text-red-300 hover:text-red-500 text-sm font-bold leading-none">
            ✕
          </button>
          <!-- Load into form button -->
          <button @click="loadProfile(profile)"
                  class="text-left">
            <p class="font-semibold text-slate-700 text-sm pr-5">{{ profile.name }}</p>
            <p class="text-[10px] text-slate-400 mt-0.5">
              {{ fmtDateTime(profile.updatedAt) }}
              <span v-if="form.profileId === profile.id"
                    class="ml-1 text-violet-600 font-semibold">· aktív</span>
            </p>
          </button>
          <div class="flex flex-wrap gap-2 text-xs text-slate-500">
            <span v-if="profile.propertyPrice">🏠 {{ fmtShort(profile.propertyPrice) }}</span>
            <span v-if="profile.ownContribution">💰 {{ fmtShort(profile.ownContribution) }}</span>
            <span v-if="profile.netMonthlyIncome">💵 {{ fmtShort(profile.netMonthlyIncome) }}/hó</span>
          </div>
          <div class="flex flex-wrap gap-1">
            <span v-for="comp in profile.components" :key="comp.loanType"
                  class="text-[10px] bg-violet-100 text-violet-700 rounded-full px-2 py-0.5 font-medium">
              {{ loanTypeDisplayName(comp.loanType) }}{{ comp.termYears ? ' · ' + comp.termYears + ' év' : '' }}
            </span>
          </div>
        </div>
      </div>
    </div>

  </div>
</template>

<script setup>
import { ref, computed, onMounted, defineComponent, h } from 'vue'
import { loanApi } from '../api/index.js'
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
              : (props.type === 'number'
                  ? (e.target.value === '' ? null : Number(e.target.value))
                  : e.target.value)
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

const form = ref({
  profileId: null,   // server ID when this form is linked to a saved profile
  name: '',
  propertyPrice: null,
  ownContribution: null,
  netMonthlyIncome: null,
  notes: '',
  includeRenovationCosts: false,
})

// One reactive entry per loan type, initialised from GET /api/loan/types
const components = ref([])

// ── Lifecycle ─────────────────────────────────────────────────────────────────

onMounted(async () => {
  try {
    const res = await loanApi.getTypes()
    components.value = (res.data.data ?? []).map(lt => ({
      // metadata from API
      code:                     lt.code,
      displayName:              lt.displayName,
      fixedInterestRatePercent: lt.fixedInterestRatePercent,
      maxAmount:                lt.maxAmount,
      maxTermYears:             lt.maxTermYears,
      requiresUserRate:         lt.requiresUserRate,
      hasChildEvents:           lt.hasChildEvents,
      notes:                    lt.notes,
      // user inputs (all start empty/off)
      enabled:                     false,
      requestedAmount:             null,
      termYears:                   null,
      interestRatePercent:         null,
      childrenExisting:            null,
      childrenUndertaken:          null,
      childrenBorn:                null,
      penaltyReferenceRatePercent: null,
    }))
  } catch {
    typeError.value = 'Nem sikerült betölteni a hitelkonstrukciókat. Fut a backend?'
  } finally {
    loadingTypes.value = false
  }
  loadProfiles()   // fire-and-forget – profiles load independently
})

// ── Computed ──────────────────────────────────────────────────────────────────

const canCalculate = computed(() =>
  form.value.propertyPrice > 0 && components.value.some(c => c.enabled)
)

/**
 * Derives all values needed by the JTM gauge from the current result.
 * Returns null when no income was supplied (gauge cannot be rendered).
 */
const jtmStats = computed(() => {
  const r = result.value
  if (!r || !r.netMonthlyIncome || !r.jtmLimit) return null
  const income  = Number(r.netMonthlyIncome)
  const monthly = Number(r.totalMonthlyPayment)
  const limit   = Number(r.jtmLimit)
  const usedPct   = Math.round((monthly / income) * 100)
  const limitPct  = Math.round((limit   / income) * 100)   // 50 or 60
  const barPct    = Math.min(usedPct, 100)
  const isExceeded = r.jtmExceeded
  // "warning" = within 10 percentage-points of the limit but not yet exceeded
  const status = isExceeded ? 'exceeded' : usedPct >= limitPct - 10 ? 'warning' : 'safe'
  return { income, monthly, limit, usedPct, limitPct, barPct, isExceeded, status }
})

// ── Scenario comparison ───────────────────────────────────────────────────────

const savedScenarios = ref([])

/** Snapshot the current result into the comparison table. */
function saveToComparison() {
  const r = result.value
  if (!r) return
  savedScenarios.value.push({
    id:                      Date.now(),
    name:                    r.name || 'Névtelen',
    savedAt:                 new Date().toLocaleTimeString('hu-HU', { hour: '2-digit', minute: '2-digit' }),
    products:                r.components?.map(c => c.loanTypeName).join(' + ') || '—',
    propertyPrice:           Number(r.propertyPrice)           || null,
    ownContribution:         Number(r.ownContribution)         || null,
    totalLoanAmount:         Number(r.totalLoanAmount)         || null,
    totalMonthlyPaymentYear1: Number(r.totalMonthlyPaymentYear1) || null,
    totalMonthlyPayment:     Number(r.totalMonthlyPayment)     || null,
    totalEffectiveRepayment: Number(r.totalEffectiveRepayment) || null,
    totalForgiven:           Number(r.totalForgiven)           || null,
    fundingGap:              r.fundingGap != null ? Number(r.fundingGap) : null,
    jtmPct:                  jtmStats.value?.usedPct           ?? null,
    totalAcquisitionCost:    r.totalAcquisitionCost != null ? Number(r.totalAcquisitionCost) : null,
  })
}

/**
 * Metric definitions for the comparison table.
 * dir: 'lower' = lower is better (green), 'higher' = higher is better, null = no delta colour.
 */
const comparisonMetrics = [
  { key: 'products',               label: 'Hitelkombináció',          fmt: v => v ?? '—',                      dir: null    },
  { key: 'propertyPrice',          label: 'Ingatlan ára',              fmt: v => fmtOrDash(v),                  dir: null    },
  { key: 'ownContribution',        label: 'Önerő',                    fmt: v => fmtOrDash(v),                  dir: null    },
  { key: 'totalLoanAmount',        label: 'Szükséges hitel összesen',  fmt: v => fmtOrDash(v),                  dir: 'lower' },
  { key: 'totalMonthlyPayment',    label: 'Havi törlesztő (2. év) ★', fmt: v => fmtOrDash(v),                  dir: 'lower' },
  { key: 'totalMonthlyPaymentYear1', label: 'Havi törlesztő (1. év)', fmt: v => fmtOrDash(v),                  dir: 'lower' },
  { key: 'totalEffectiveRepayment', label: 'Teljes visszafizetés',    fmt: v => fmtOrDash(v),                  dir: 'lower' },
  { key: 'totalForgiven',          label: 'Elengedett tőke',           fmt: v => fmtOrDash(v),                  dir: 'higher'},
  { key: 'fundingGap',             label: 'Fedezetlen rész',           fmt: v => v != null ? fmtOrDash(v) : '—', dir: 'lower' },
  { key: 'jtmPct',                 label: 'JTM kihasználtság',         fmt: v => v != null ? v + ' %' : '—',   dir: 'lower' },
  { key: 'totalAcquisitionCost',   label: 'Teljes szerzési költség',   fmt: v => fmtOrDash(v),                  dir: 'lower' },
]

/** Tailwind colour class for a delta cell. */
function deltaClass(metric, val, ref) {
  const diff = val - ref
  if (diff === 0) return 'text-slate-400'
  if (metric.dir === 'lower')  return diff < 0 ? 'text-emerald-600' : 'text-red-500'
  if (metric.dir === 'higher') return diff > 0 ? 'text-emerald-600' : 'text-red-500'
  return 'text-slate-400'
}

/** Formatted delta string, e.g. "+1 500 000" or "-250 000" or "+3 pp". */
function deltaStr(metric, val, ref) {
  const diff = val - ref
  if (diff === 0) return '='
  const sign = diff > 0 ? '+' : ''
  if (metric.key === 'jtmPct') return sign + diff + ' pp'
  return sign + new Intl.NumberFormat('hu-HU', { maximumFractionDigits: 0 }).format(diff)
}

// ── Actions ───────────────────────────────────────────────────────────────────

async function calculate() {  calcError.value = null
  calculating.value = true
  try {
    const payload = {
      name:                   form.value.name || 'Névtelen forgatókönyv',
      propertyPrice:          form.value.propertyPrice,
      ownContribution:        form.value.ownContribution,
      netMonthlyIncome:       form.value.netMonthlyIncome,
      notes:                  form.value.notes || null,
      includeRenovationCosts: form.value.includeRenovationCosts,
      components: components.value
        .filter(c => c.enabled)
        .map(c => ({
          loanType:                    c.code,
          requestedAmount:             c.requestedAmount             || null,
          termYears:                   c.termYears                   || null,
          interestRatePercent:         c.interestRatePercent         || null,
          childrenExisting:            c.childrenExisting            ?? null,
          childrenUndertaken:          c.childrenUndertaken          ?? null,
          childrenBorn:                c.childrenBorn                ?? null,
          penaltyReferenceRatePercent: c.penaltyReferenceRatePercent || null,
        })),
    }
    const res = await loanApi.calculate(payload)
    result.value = res.data.data
  } catch (e) {
    calcError.value = e?.response?.data?.message ?? 'Számítás sikertelen – ellenőrizze a backend naplókat.'
  } finally {
    calculating.value = false
  }
}

function resetForm() {
  form.value = { profileId: null, name: '', propertyPrice: null, ownContribution: null, netMonthlyIncome: null, notes: '', includeRenovationCosts: false }
  components.value.forEach(c => Object.assign(c, {
    enabled: false, requestedAmount: null, termYears: null, interestRatePercent: null,
    childrenExisting: null, childrenUndertaken: null, childrenBorn: null, penaltyReferenceRatePercent: null,
  }))
  result.value  = null
  calcError.value = null
  expandedSchedules.value = {}
}

// ── Amortisation schedule ─────────────────────────────────────────────────────

const SVG_W = 400
const SVG_H = 80

/** Which component cards have their schedule expanded (keyed by loanType). */
const expandedSchedules = ref({})

function toggleSchedule(loanType) {
  expandedSchedules.value = { ...expandedSchedules.value, [loanType]: !expandedSchedules.value[loanType] }
}

/**
 * Builds a year-end amortisation schedule from the already-computed component result.
 *
 * Event timing is approximated: 1st event → end of year 1, 2nd → year 3, 3rd → year 5.
 * Pause months are acknowledged in notes but not stretched into the timeline.
 */
function buildSchedule(comp) {
  const principal = Number(comp.approvedAmount)
  if (!principal) return []

  const rateM          = Number(comp.interestRatePercent) / 100 / 12
  const termMonths     = comp.termYears * 12
  const isCsok         = comp.loanType === 'CSOK_PLUSZ'
  const isBaba         = comp.loanType === 'BABAVARO'
  const monthlyAnnuity = Number(comp.monthlyPaymentFromYear2)

  // Map each event to an assumed trigger month (yr1=12, yr3=36, yr5=60)
  const TRIGGER_MONTHS = [12, 36, 60]
  const forgMap = {}, noteMap = {}
  ;(comp.events ?? []).forEach((ev, i) => {
    const m = TRIGGER_MONTHS[i] ?? (i + 1) * 24
    forgMap[m] = Number(ev.principalForgiven ?? 0)
    noteMap[m] = ev.description
  })

  let balance = principal
  const rows = []

  for (let year = 1; year <= comp.termYears; year++) {
    let yPayment = 0, yInterest = 0, yPrincipal = 0
    const yNotes = []

    for (let mo = 1; mo <= 12; mo++) {
      const month = (year - 1) * 12 + mo
      if (balance < 0.5) break

      // Apply forgiveness event at this month
      if (forgMap[month] > 0) {
        balance = Math.max(0, balance - forgMap[month])
        yNotes.push(noteMap[month])
        if (balance < 0.5) break
      }

      let interest, principalPmt
      if (isBaba) {
        // 0 % — equal principal instalments
        const left = termMonths - month + 1
        principalPmt = Math.min(balance, balance / Math.max(1, left))
        interest = 0
      } else if (isCsok && month <= 12) {
        // Year 1 interest-only for CSOK Plusz
        interest = balance * rateM
        principalPmt = 0
      } else {
        // Standard annuity
        interest = balance * rateM
        principalPmt = Math.min(monthlyAnnuity - interest, balance)
      }

      balance    = Math.max(0, balance - principalPmt)
      yPayment   += principalPmt + interest
      yInterest  += interest
      yPrincipal += principalPmt
    }

    rows.push({
      year,
      payment:   Math.round(yPayment),
      interest:  Math.round(yInterest),
      principal: Math.round(yPrincipal),
      balance:   Math.round(balance),
      note:      yNotes.join(' · ') || null,
    })
    if (balance < 0.5) break
  }

  return rows
}

/** Pre-computed schedules keyed by loanType – recalculated only when result changes. */
const schedulesById = computed(() => {
  if (!result.value?.components) return {}
  return Object.fromEntries(result.value.components.map(c => [c.loanType, buildSchedule(c)]))
})

/**
 * SVG path data for the balance chart of a single component.
 * Returns { line, area, eventPts } where eventPts are amber dots for forgiveness events.
 */
function chartPathFor(comp) {
  const rows = schedulesById.value[comp.loanType]
  if (!rows?.length) return { line: '', area: '', eventPts: [] }
  const principal = Number(comp.approvedAmount)

  const toX = (yr)  => (yr / comp.termYears) * SVG_W
  const toY = (bal) => (1 - bal / principal) * SVG_H   // 0=top(full), SVG_H=bottom(zero)

  // Start at year 0 with full balance, then year-end snapshots
  const pts = [{ x: 0, y: toY(principal) }, ...rows.map(r => ({ x: toX(r.year), y: toY(r.balance) }))]

  const linePts = pts.map((p, i) => `${i === 0 ? 'M' : 'L'} ${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(' ')
  const area    = `${linePts} L ${pts.at(-1).x.toFixed(1)},${SVG_H} L 0,${SVG_H} Z`

  // Amber dots at event-triggered years (rows with a note)
  const eventPts = rows
    .filter(r => r.note)
    .map(r => ({ x: parseFloat(toX(r.year).toFixed(1)), y: parseFloat(toY(r.balance).toFixed(1)) }))

  return { line: linePts, area, eventPts }
}

/** Compact millions formatter: 45 000 000 → "45.0 M", 500 000 → "500 E" */
function fmtM(val) {
  if (val == null) return '–'
  const n = Number(val)
  const abs = Math.abs(n)
  if (abs >= 1_000_000) return (n / 1_000_000).toLocaleString('hu-HU', { minimumFractionDigits: 1, maximumFractionDigits: 1 }) + ' M'
  if (abs >= 1_000)     return (n / 1_000).toLocaleString('hu-HU', { maximumFractionDigits: 0 }) + ' E'
  return n.toLocaleString('hu-HU', { maximumFractionDigits: 0 })
}

// ── Formatting ────────────────────────────────────────────────────────────────

const fmt = (val) => val != null
  ? new Intl.NumberFormat('hu-HU', { style: 'currency', currency: 'HUF', maximumFractionDigits: 0 }).format(val)
  : '–'

const fmtOrDash = (val) => val != null
  ? new Intl.NumberFormat('hu-HU', { style: 'currency', currency: 'HUF', maximumFractionDigits: 0 }).format(val)
  : '—'

function fmtShort(val) {
  if (val == null) return '–'
  const n = Number(val)
  if (n >= 1_000_000) return (n / 1_000_000).toLocaleString('hu-HU', { maximumFractionDigits: 0 }) + ' M'
  if (n >= 1_000)     return (n / 1_000).toLocaleString('hu-HU', { maximumFractionDigits: 0 }) + ' E'
  return String(n)
}

function fmtDateTime(iso) {
  if (!iso) return '–'
  const d = new Date(iso)
  return d.toLocaleDateString('hu-HU') + ' ' + d.toLocaleTimeString('hu-HU', { hour: '2-digit', minute: '2-digit' })
}

/** Look up the Hungarian display name for a loan type code. */
function loanTypeDisplayName(code) {
  const comp = components.value.find(c => c.code === code)
  if (comp) return comp.displayName
  // Fallback names if component list not yet loaded
  const names = { BABAVARO: 'Babaváró Hitel', CSOK_PLUSZ: 'CSOK Plusz', OTTHON_START: 'OtthonStart Hitel', PIACI: 'Piaci Hitel' }
  return names[code] ?? code
}

/**
 * Loads a saved profile back into the form + components panel so the user
 * can review, tweak, and re-save (which will update, not duplicate).
 */
function loadProfile(profile) {
  form.value = {
    profileId:              profile.id,
    name:                   profile.name,
    propertyPrice:          profile.propertyPrice   != null ? Number(profile.propertyPrice)   : null,
    ownContribution:        profile.ownContribution != null ? Number(profile.ownContribution) : null,
    netMonthlyIncome:       profile.netMonthlyIncome != null ? Number(profile.netMonthlyIncome) : null,
    notes:                  profile.notes ?? '',
    includeRenovationCosts: profile.includeRenovationCosts ?? false,
  }
  // Reset all components then apply saved ones
  components.value.forEach(c => Object.assign(c, {
    enabled: false, requestedAmount: null, termYears: null, interestRatePercent: null,
    childrenExisting: null, childrenUndertaken: null, childrenBorn: null, penaltyReferenceRatePercent: null,
  }))
  ;(profile.components ?? []).forEach(saved => {
    const comp = components.value.find(c => c.code === saved.loanType)
    if (!comp) return
    comp.enabled              = true
    comp.requestedAmount      = saved.requestedAmount             != null ? Number(saved.requestedAmount)             : null
    comp.termYears            = saved.termYears                   != null ? Number(saved.termYears)                   : null
    comp.interestRatePercent  = saved.interestRatePercent         != null ? Number(saved.interestRatePercent)         : null
    comp.childrenExisting     = saved.childrenExisting            != null ? Number(saved.childrenExisting)            : null
    comp.childrenUndertaken   = saved.childrenUndertaken          != null ? Number(saved.childrenUndertaken)          : null
    comp.childrenBorn         = saved.childrenBorn                != null ? Number(saved.childrenBorn)                : null
    comp.penaltyReferenceRatePercent = saved.penaltyReferenceRatePercent != null ? Number(saved.penaltyReferenceRatePercent) : null
  })
  result.value = null
  calcError.value = null
  expandedSchedules.value = {}
}

// ── Saved profiles ───────────────────────────────────────────────────────────

const savedProfiles    = ref([])
const profilesLoading  = ref(false)

/** Load all profiles from the backend. */
async function loadProfiles() {
  profilesLoading.value = true
  try {
    const res = await loanApi.getProfiles()
    savedProfiles.value = res.data.data ?? []
  } finally {
    profilesLoading.value = false
  }
}

/** Build the request payload from the current form + component state. */
function buildProfilePayload() {
  return {
    name:                   (form.value.name?.trim()) || 'Névtelen profil',
    propertyPrice:          form.value.propertyPrice         ?? null,
    ownContribution:        form.value.ownContribution       ?? null,
    netMonthlyIncome:       form.value.netMonthlyIncome      ?? null,
    notes:                  form.value.notes                 || null,
    includeRenovationCosts: form.value.includeRenovationCosts,
    components: components.value
      .filter(c => c.enabled)
      .map(c => ({
        loanType:                    c.code,
        requestedAmount:             c.requestedAmount             || null,
        termYears:                   c.termYears                   || null,
        interestRatePercent:         c.interestRatePercent         || null,
        childrenExisting:            c.childrenExisting            ?? null,
        childrenUndertaken:          c.childrenUndertaken          ?? null,
        childrenBorn:                c.childrenBorn                ?? null,
        penaltyReferenceRatePercent: c.penaltyReferenceRatePercent || null,
      })),
  }
}

/**
 * Save the current form as a profile.
 * - First save (form.profileId == null): POST → store returned id in form.profileId
 * - Subsequent saves (form.profileId != null): PUT → update in place
 */
async function saveProfile() {
  if (!canSaveProfile.value) return
  const payload = buildProfilePayload()
  try {
    if (form.value.profileId) {
      const res = await loanApi.updateProfile(form.value.profileId, payload)
      const updated = res.data.data
      savedProfiles.value = savedProfiles.value.map(p => p.id === updated.id ? updated : p)
    } else {
      const res = await loanApi.createProfile(payload)
      const created = res.data.data
      form.value.profileId = created.id
      savedProfiles.value = [created, ...savedProfiles.value]
    }
  } catch { /* interceptor already toasted */ }
}

/** Delete a saved profile. */
async function deleteProfile(id) {
  try {
    await loanApi.deleteProfile(id)
    savedProfiles.value = savedProfiles.value.filter(p => p.id !== id)
    // Unlink form if it was tied to this profile
    if (form.value.profileId === id) form.value.profileId = null
  } catch { /* interceptor already toasted */ }
}

/** Delete all profiles one by one. */
async function clearAllProfiles() {
  for (const p of [...savedProfiles.value]) {
    await deleteProfile(p.id)
  }
}

/** Save is possible when there's a name and at least one loan type enabled. */
const canSaveProfile = computed(() =>
  !!(form.value.name?.trim()) && components.value.some(c => c.enabled)
)
</script>

<style scoped>
.slide-enter-active,
.slide-leave-active {
  transition: max-height 0.25s ease, opacity 0.2s ease;
  overflow: hidden;
}
.slide-enter-from,
.slide-leave-to  { max-height: 0;    opacity: 0; }
.slide-enter-to,
.slide-leave-from { max-height: 900px; opacity: 1; }
</style>
