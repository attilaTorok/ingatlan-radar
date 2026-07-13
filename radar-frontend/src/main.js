import { createApp } from 'vue'
import { createRouter, createWebHistory } from 'vue-router'
import App from './App.vue'
import './style.css'

import IngatlanokView       from './views/IngatlanokView.vue'
import MegtakaritasokView   from './views/MegtakaritasokView.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/',                  redirect: '/ingatlanok' },
    { path: '/ingatlanok',        component: IngatlanokView      },
    { path: '/megtakaritasok',    component: MegtakaritasokView  },
  ],
})

createApp(App).use(router).mount('#app')
