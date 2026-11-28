import { ref, onMounted, onUnmounted } from 'vue'

/**
 * 屏幕分辨率缩放 & 字号档位响应式 Hook
 * 用于在 JS 中计算与 CSS REM 同步的缩放比例，实现 ElTable 列宽等属性的响应式缩放
 */
export function useScale() {
  const scale = ref(1)

  const updateScale = () => {
    const DESIGN_WIDTH = 1920
    const MIN_WIDTH = 1080
    const MAX_SCALE = 1

    const width = document.documentElement.clientWidth || window.innerWidth || DESIGN_WIDTH
    const safeWidth = width < MIN_WIDTH ? MIN_WIDTH : width
    const s = safeWidth / DESIGN_WIDTH

    // 读取本地存储的用户字号缩放比例，保持与 rem.ts 的字号档位公式强一致
    let factor = 0
    try {
      const stored = localStorage.getItem('maps_font_size')
      if (stored === 'large') factor = 0.125
      else if (stored === 'xlarge') factor = 0.25
    } catch {
      // ignore
    }

    scale.value = Math.min(s, MAX_SCALE) * (1 + factor)
  }

  const scalePx = (px: number) => {
    return Math.round(px * scale.value)
  }

  onMounted(() => {
    updateScale()
    window.addEventListener('resize', updateScale)
    window.addEventListener('maps:font-size-change', updateScale as EventListener)
  })

  onUnmounted(() => {
    window.removeEventListener('resize', updateScale)
    window.removeEventListener('maps:font-size-change', updateScale as EventListener)
  })

  return {
    scale,
    scalePx,
  }
}
