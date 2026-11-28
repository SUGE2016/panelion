/**
 * PC-only rem adaptation + 用户字号档位
 *
 * 公式：rootFontSize = baseSize × min(scale, MAX_SCALE) × (1 + sizeFactor)
 *  - scale       = max(clientWidth, MIN_WIDTH) / DESIGN_WIDTH
 *  - baseSize    = window.__APP_CONFIG__.baseSize 或 16（与 postcss rootValue 一致，禁止单边修改）
 *  - sizeFactor  = 用户在头部切换的“字号档位”相对放大系数
 *
 * 注意：postcss.config.js 的 rootValue 与此处 baseSize 强耦合，单改任意一边都会让全站尺寸错位。
 */

const DESIGN_WIDTH = 1920
const MIN_WIDTH = 1080
const MAX_SCALE = 1
const FALLBACK_BASE_SIZE = 16
const STORAGE_KEY = 'maps_font_size'

export interface FontSizeOption {
  label: string
  value: string
  factor: number
}

export const FONT_SIZE_OPTIONS: FontSizeOption[] = [
  { label: '标准', value: 'standard', factor: 0 },
  { label: '大', value: 'large', factor: 0.125 },
  { label: '超大', value: 'xlarge', factor: 0.25 },
]

const DEFAULT_FONT_SIZE = 'standard'

const getBaseSize = (): number => {
  const configured = Number(window.__APP_CONFIG__?.baseSize)
  if (Number.isFinite(configured) && configured > 0) return configured
  return FALLBACK_BASE_SIZE
}

const findOption = (value: string | null | undefined): FontSizeOption => {
  const matched = FONT_SIZE_OPTIONS.find(item => item.value === value)
  return matched || FONT_SIZE_OPTIONS.find(item => item.value === DEFAULT_FONT_SIZE)!
}

export const getCurrentFontSize = (): FontSizeOption => {
  try {
    return findOption(localStorage.getItem(STORAGE_KEY))
  } catch {
    return findOption(DEFAULT_FONT_SIZE)
  }
}

export const refreshRem = (): void => {
  const width = document.documentElement.clientWidth || window.innerWidth || DESIGN_WIDTH
  const safeWidth = width < MIN_WIDTH ? MIN_WIDTH : width
  const scale = safeWidth / DESIGN_WIDTH
  const factor = getCurrentFontSize().factor
  const fontSize = getBaseSize() * Math.min(scale, MAX_SCALE) * (1 + factor)
  document.documentElement.style.fontSize = `${fontSize}px`
}

export const FONT_SIZE_CHANGE_EVENT = 'maps:font-size-change'

export const setCurrentFontSize = (value: string): FontSizeOption => {
  const next = findOption(value)
  try {
    localStorage.setItem(STORAGE_KEY, next.value)
  } catch {
    // ignore storage failure (隐私模式等)
  }
  refreshRem()
  window.dispatchEvent(new CustomEvent(FONT_SIZE_CHANGE_EVENT, { detail: next }))
  return next
}

refreshRem()
window.addEventListener('resize', refreshRem)
window.addEventListener('pageshow', (event: PageTransitionEvent) => {
  if (event.persisted) refreshRem()
})
