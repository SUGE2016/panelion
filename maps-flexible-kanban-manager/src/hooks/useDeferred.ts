import { ref, onUnmounted } from 'vue'

/**
 * 分批渲染 Hook
 * 用于将大量 DOM 的渲染分散到多个动画帧中，避免阻塞主线程
 * 
 * @param max 渲染的最大数量
 * @param step 每一帧渲染增加的数量（默认 3）
 * @returns { deferredCount, reset, start }
 */
export function useDeferred(max: number = Infinity, step: number = 3) {
  const deferredCount = ref(0)
  let frameId = 0

  const start = () => {
    const tick = () => {
      if (deferredCount.value >= max) {
        return
      }
      deferredCount.value += step
      frameId = requestAnimationFrame(tick)
    }
    frameId = requestAnimationFrame(tick)
  }

  const reset = (newMax?: number) => {
    cancelAnimationFrame(frameId)
    deferredCount.value = 0
    if (newMax !== undefined) {
      max = newMax
    }
    start()
  }

  onUnmounted(() => {
    cancelAnimationFrame(frameId)
  })

  return {
    deferredCount,
    reset,
    start
  }
}
