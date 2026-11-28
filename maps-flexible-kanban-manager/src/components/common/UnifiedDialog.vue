<template>
  <el-dialog
    :model-value="modelValue"
    :width="scaledWidth"
    :style="dialogStyle"
    :close-on-click-modal="false"
    :show-close="showClose"
    class="unified-dialog"
    @close="onCancel"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <template #header>
      <div class="dialog-header">
        <slot name="title">
          <div class="dialog-title">
            {{ title }}
          </div>
        </slot>
      </div>
    </template>
    <div class="dialog-body">
      <slot />
    </div>
    <template
      v-if="showFooter"
      #footer
    >
      <slot name="footer">
        <div class="dialog-footer">
          <el-button
            class="cancel-btn"
            @click="onCancel"
          >
            {{ cancelText }}
          </el-button>
          <el-button
            class="confirm-btn"
            type="primary"
            :loading="loading"
            @click="$emit('confirm')"
          >
            {{ confirmText }}
          </el-button>
        </div>
      </slot>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useScale } from '@/hooks/useScale'

const { scale } = useScale()

const props = withDefaults(
  defineProps<{
    modelValue: boolean
    title: string
    width?: string | number
    minWidth?: string | number
    minHeight?: string | number
    maxHeight?: string | number
    loading?: boolean
    confirmText?: string
    cancelText?: string
    showFooter?: boolean
    showClose?: boolean
  }>(),
  {
    width: 560,
    minWidth: 560,
    minHeight: 363,
    maxHeight: 'calc(100vh - 48px)',
    loading: false,
    confirmText: '确定',
    cancelText: '取消',
    showFooter: true,
    showClose: false,
  }
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'confirm'): void
  (e: 'cancel'): void
}>()

const scaledWidth = computed(() => {
  const s = scale.value
  const w = props.width
  if (typeof w === 'number') {
    return `${Math.round(w * s)}px`
  }
  if (typeof w === 'string' && w.endsWith('px')) {
    const num = parseFloat(w)
    if (!isNaN(num)) {
      return `${Math.round(num * s)}px`
    }
  }
  return w
})

const toSize = (value?: string | number) => {
  if (value === undefined || value === null) return undefined
  const s = scale.value
  if (typeof value === 'number') {
    return `${Math.round(value * s)}px`
  }
  if (typeof value === 'string' && value.endsWith('px')) {
    const num = parseFloat(value)
    if (!isNaN(num)) {
      return `${Math.round(num * s)}px`
    }
  }
  return value
}

const dialogStyle = computed(() => {
  return {
    '--unified-min-width': toSize(props.minWidth),
    '--unified-min-height': toSize(props.minHeight),
    '--unified-max-height': toSize(props.maxHeight),
  }
})

const onCancel = () => {
  emit('update:modelValue', false)
  emit('cancel')
}
</script>

<style scoped lang="scss">
.dialog-header {
  width: 100%;
  display: flex;
  justify-content: center;
}

.dialog-title {
  width: 100%;
  text-align: center;
  color: #183560;
  font-size: 20px;
  font-weight: 700;
  line-height: 1.2;
  margin-top: 15px;
}

.dialog-body {
  padding: 12px 16px 8px;
}

.dialog-footer {
  display: flex;
  justify-content: center;
  gap: 14px;
  padding: 6px 0 12px;
}

.cancel-btn {
  width: 160px;
  height: 50px;
  font-size: 16px;
  border-radius: 0;
  background: #dce1e9;
  border-color: #dce1e9;
  color: #183560;
}

.confirm-btn {
  width: 160px;
  height: 50px;
  font-size: 16px;
  border-radius: 0;
  background: #183560;
  border-color: #183560;
}

:deep(.el-dialog) {
  border-radius: 0;
  border: 1px solid #cad5e5;
  overflow: hidden;
  box-shadow: 0 10px 28px rgba(22, 34, 51, 0.16);
  min-width: var(--unified-min-width);
  max-height: var(--unified-max-height);
  display: flex;
  flex-direction: column;
  margin: 24px auto !important;
}

:deep(.el-dialog__header) {
  border-bottom: none;
  margin-right: 0;
  padding: 14px 18px 4px;
}

:deep(.el-dialog__body) {
  padding: 8px 18px 4px;
  min-height: var(--unified-min-height);
  flex: 1;
  min-height: 0;
  overflow: auto;
}

:deep(.el-dialog__footer) {
  padding-top: 0;
}
</style>
