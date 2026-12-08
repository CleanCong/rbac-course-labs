import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'

import './styles/variables.css'
import './styles/reset.css'
import 'element-plus/dist/index.css'
import './styles/global.css'

import App from './App.vue'
import router from './router'
import { onUnauthorized } from './utils/request'
import { useAuthStore } from './stores/auth'

const app = createApp(App)

app.use(createPinia())
app.use(router)
app.use(ElementPlus, { locale: zhCn })

// 注册全部图标，供 el-icon 直接使用
for (const [key, component] of Object.entries(ElementPlusIconsVue)) {
  app.component(key, component)
}

// 401 登录过期：请求层不直接依赖 router，避免循环引用，这里注入跳转实现。
// 必须同时清 Pinia：只清 localStorage 的话 token 字段还在，路由守卫会把用户
// 从 /login 再送回业务页，表现为“过期了但一直跳不回登录页”。
onUnauthorized(() => {
  const auth = useAuthStore()
  auth.resetAuth()
  const redirect = router.currentRoute.value.fullPath
  router.replace({
    path: '/login',
    query: redirect && redirect !== '/login' ? { redirect } : {}
  })
})

app.mount('#app')
