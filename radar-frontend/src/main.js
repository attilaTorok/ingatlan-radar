import { createApp } from 'vue'
import { createRouter, createWebHistory } from 'vue-router'
import App from './App.vue'
import './style.css'

import IngatlanokView     from './views/IngatlanokView.vue'
import MegtakaritasokView from './views/MegtakaritasokView.vue'
import LoanView           from './views/LoanView.vue'
import PortfolioView      from './views/PortfolioView.vue'
import NewsView           from './views/NewsView.vue'
import AdminView          from './views/AdminView.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/',               redirect: '/ingatlanok' },
    { path: '/ingatlanok',     component: IngatlanokView     },
    { path: '/megtakaritasok', component: MegtakaritasokView },
    { path: '/hitel',          component: LoanView           },
    { path: '/portfolio',      component: PortfolioView      },
    { path: '/hirek',          component: NewsView           },
    { path: '/admin',          component: AdminView          },
  ],
})

createApp(App).use(router).mount('#app')
