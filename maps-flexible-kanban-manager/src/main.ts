import { createApp } from 'vue'
import App from './App.vue'
import router from './router'
import { createPinia } from 'pinia'
import piniaPluginPersistedstate from 'pinia-plugin-persistedstate'
import { setupI18n, getElementPlusLocale } from './i18n'
import ElementPlus from 'element-plus'
// 导入样式（包含 Element Plus 主题配置）
import './styles/main.scss'
import type { GlobalConfig } from './env'
import { refreshRem } from './utils/rem'
import SvgIcon from '@/components/svg-icon/SvgIcon.vue'
import { useConfigStore } from '@/store'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'

/**
 * 加载全局配置
 */
async function loadJsonConfig(url: string): Promise<GlobalConfig | null> {
  try {
    const response = await fetch(url)
    if (!response.ok) return null
    return await response.json() as GlobalConfig
  } catch {
    return null
  }
}

async function loadGlobalConfig(): Promise<GlobalConfig> {
  const config = (await loadJsonConfig('./config.json')) || {}
  const local = await loadJsonConfig('./config.local.json')
  return local ? { ...config, ...local } : config
}

/**
 * 初始化应用
 */
async function initApp() {
  // 加载全局配置
  const globalConfig = await loadGlobalConfig()

  const app = createApp(App)

  // 挂载全局配置到 Vue 实例
  app.config.globalProperties.$config = globalConfig

  // 挂载全局配置到 window 对象，供非 Vue 组件使用（如 axios）
  window.__APP_CONFIG__ = globalConfig
  refreshRem()

  // Pinia 状态管理
  const pinia = createPinia()
  pinia.use(piniaPluginPersistedstate)
  app.use(pinia)

  const configStore = useConfigStore(pinia)
  configStore.resetViewConfig()
  configStore.setSystemConfig(globalConfig)
  configStore.bootstrapRegion(globalConfig.regionData)

  // i18n 多语言
  const i18n = setupI18n()
  app.use(i18n)

  // Element Plus
  app.use(ElementPlus, {
    locale: getElementPlusLocale(),
  })

  // 全局注册所有 Element Plus 图标，确保动态路由图标解析正常
  for (const [key, component] of Object.entries(ElementPlusIconsVue)) {
    app.component(key, component)
  }

  // 路由
  app.use(router)

  app.component('SvgIcon', SvgIcon)

  app.mount('#app')
}

// 启动应用
initApp()




