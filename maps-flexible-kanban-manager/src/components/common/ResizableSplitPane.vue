<template>
  <div
    ref="rootRef"
    class="resizable-split"
    :class="{ 'is-dragging': dragging }"
  >
    <template v-if="enabled && hasLeft">
      <div
        class="split-pane split-pane-left"
        :style="leftPaneStyle"
      >
        <slot name="left" />
      </div>

      <div
        class="split-divider"
        :style="dividerStyle"
        tabindex="0"
        title="拖动调整分栏宽度（双击重置）"
        @mousedown="onDividerMouseDown"
        @dblclick="resetToDefault"
        @keydown.left.prevent="nudge(-nudgeStepPx)"
        @keydown.right.prevent="nudge(nudgeStepPx)"
      />
    </template>

    <div class="split-pane split-pane-right">
      <slot name="right" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { isVNode } from 'vue'
import { Comment, Fragment, Text, computed, onBeforeUnmount, ref, useSlots, watch } from 'vue'

const props = withDefaults(
  defineProps<{
    enabled?: boolean
    modelValue?: number
    defaultLeftPercent?: number
    minLeftPx?: number
    minRightPx?: number
    storageKey?: string
    dividerHit?: number
    nudgeStepPx?: number
  }>(),
  {
    enabled: true,
    modelValue: undefined,
    defaultLeftPercent: 22,
    minLeftPx: 220,
    minRightPx: 760,
    storageKey: '',
    dividerHit: 10,
    nudgeStepPx: 12,
  }
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: number): void
  (e: 'change', value: number): void
}>()

const slots = useSlots()
const rootRef = ref<HTMLElement | null>(null)
const dragging = ref(false)
const leftPercent = ref(22)

let startX = 0
let startLeftPx = 0
let containerWidth = 0
let rafId = 0

const isRenderableVNode = (node: unknown): boolean => {
  if (!isVNode(node)) return false
  if (node.type === Comment) return false
  if (node.type === Text) return String(node.children || '').trim().length > 0
  if (node.type === Fragment) {
    const children = Array.isArray(node.children) ? node.children : []
    return children.some((child) => isRenderableVNode(child))
  }
  return true
}

const hasLeft = computed(() => {
  const nodes = slots.left?.() || []
  return nodes.some(node => isRenderableVNode(node))
})

const clampPercent = (percent: number) => {
  if (!Number.isFinite(percent)) return props.defaultLeftPercent
  return Math.min(95, Math.max(5, percent))
}

const clampLeftPx = (leftPx: number, width: number) => {
  const minLeft = Math.max(Number(props.minLeftPx) || 0, 0)
  const minRight = Math.max(Number(props.minRightPx) || 0, 0)
  const maxLeft = Math.max(minLeft, width - minRight)
  return Math.min(maxLeft, Math.max(minLeft, leftPx))
}

const loadPersisted = () => {
  if (!props.storageKey) return null
  try {
    const value = window.localStorage.getItem(props.storageKey)
    if (!value) return null
    const num = Number(value)
    return Number.isFinite(num) ? clampPercent(num) : null
  } catch {
    return null
  }
}

const persist = (value: number) => {
  if (!props.storageKey) return
  try {
    window.localStorage.setItem(props.storageKey, String(value))
  } catch {
    // ignore
  }
}

const updateLeftPercent = (value: number, triggerChange = false) => {
  const next = clampPercent(value)
  leftPercent.value = next
  emit('update:modelValue', next)
  if (triggerChange) {
    emit('change', next)
    persist(next)
  }
}

const syncInitial = () => {
  if (typeof props.modelValue === 'number' && Number.isFinite(props.modelValue)) {
    leftPercent.value = clampPercent(props.modelValue)
    return
  }
  const persisted = loadPersisted()
  if (typeof persisted === 'number') {
    leftPercent.value = persisted
    return
  }
  leftPercent.value = clampPercent(props.defaultLeftPercent)
}

const removeDragListeners = () => {
  window.removeEventListener('mousemove', onWindowMouseMove)
  window.removeEventListener('mouseup', onWindowMouseUp)
}

const clearDraggingState = () => {
  dragging.value = false
  document.body.classList.remove('is-dragging')
  document.body.style.userSelect = ''
  removeDragListeners()
}

const onWindowMouseMove = (e: MouseEvent) => {
  if (!dragging.value || !containerWidth) return
  e.preventDefault()
  const delta = e.clientX - startX
  const nextLeftPx = clampLeftPx(startLeftPx + delta, containerWidth)
  const nextPercent = (nextLeftPx / containerWidth) * 100
  if (rafId) cancelAnimationFrame(rafId)
  rafId = requestAnimationFrame(() => {
    updateLeftPercent(nextPercent, false)
  })
}

const onWindowMouseUp = () => {
  if (!dragging.value) return
  clearDraggingState()
  updateLeftPercent(leftPercent.value, true)
}

const onDividerMouseDown = (e: MouseEvent) => {
  if (!props.enabled || !hasLeft.value) return
  if (e.button !== 0) return
  const root = rootRef.value
  if (!root) return
  const rect = root.getBoundingClientRect()
  containerWidth = rect.width
  startX = e.clientX
  startLeftPx = (containerWidth * leftPercent.value) / 100

  dragging.value = true
  document.body.classList.add('is-dragging')
  document.body.style.userSelect = 'none'

  window.addEventListener('mousemove', onWindowMouseMove, { passive: false })
  window.addEventListener('mouseup', onWindowMouseUp, { passive: true })
}

const resetToDefault = () => {
  updateLeftPercent(props.defaultLeftPercent, true)
}

const nudge = (deltaPx: number) => {
  if (!props.enabled || !hasLeft.value) return
  const root = rootRef.value
  if (!root) return
  const width = root.getBoundingClientRect().width
  if (!width) return
  const currentPx = (width * leftPercent.value) / 100
  const nextPx = clampLeftPx(currentPx + deltaPx, width)
  const nextPercent = (nextPx / width) * 100
  updateLeftPercent(nextPercent, true)
}

const leftPaneStyle = computed(() => ({
  flex: `0 0 ${leftPercent.value}%`,
}))

const dividerStyle = computed(() => ({
  flex: `0 0 ${Math.max(props.dividerHit, 6)}px`,
}))

watch(
  () => props.modelValue,
  value => {
    if (typeof value !== 'number' || !Number.isFinite(value)) return
    leftPercent.value = clampPercent(value)
  }
)

syncInitial()

onBeforeUnmount(() => {
  clearDraggingState()
  if (rafId) cancelAnimationFrame(rafId)
})
</script>

<style scoped lang="scss">
.resizable-split {
  width: 100%;
  height: 100%;
  min-width: 0;
  min-height: 0;
  display: flex;
  align-items: stretch;
}

.split-pane {
  min-width: 0;
  min-height: 0;
  overflow: hidden;
}

.split-pane-right {
  flex: 1 1 auto;
}

.split-divider {
  position: relative;
  cursor: col-resize;
  user-select: none;
  background: transparent;
  outline: none;
}

.split-divider::before {
  content: '';
  position: absolute;
  left: 50%;
  top: 0;
  transform: translateX(-50%);
  width: 1px;
  height: 100%;
  background: #d8e1ec;
}

.split-divider::after {
  content: '||';
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  font-size: 11px;
  color: #9aa9bf;
  opacity: 0;
  transition: opacity 0.12s ease;
  pointer-events: none;
}

.split-divider:hover::before,
.resizable-split.is-dragging .split-divider::before {
  background: #3a7afe;
  box-shadow: 0 0 0 2px rgba(58, 122, 254, 0.12);
}

.split-divider:hover::after,
.resizable-split.is-dragging .split-divider::after {
  opacity: 1;
}
</style>

