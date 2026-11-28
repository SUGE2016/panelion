import { createI18n } from 'vue-i18n'
import { watch } from 'vue'
import zh from './locales/zh'
import en from './locales/en'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import enLocale from 'element-plus/es/locale/lang/en'

const messages = {
  zh,
  en,
}

const savedLocale = localStorage.getItem('language') || 'zh'

const i18n = createI18n({
  legacy: false,
  locale: savedLocale,
  fallbackLocale: 'zh',
  messages,
})

// Element Plus 语言映射
const elementPlusLocaleMap: Record<string, typeof zhCn> = {
  zh: zhCn,
  en: enLocale,
}

// 获取当前 Element Plus 语言
export function getElementPlusLocale() {
  return elementPlusLocaleMap[i18n.global.locale.value] || zhCn
}

// 监听语言切换并保存到 localStorage
watch(
  () => i18n.global.locale.value,
  (newLocale) => {
    localStorage.setItem('language', newLocale)
  }
)

export function setupI18n() {
  return i18n
}

export default i18n


