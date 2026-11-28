<template>
  <!-- 骨架对齐总览 docs/契约-表单抽屉.md；Manager 用普通 px，不要抄 192 rem -->
  <el-drawer
    :model-value="modelValue"
    :size="size"
    :with-header="true"
    :show-close="showClose"
    :close-on-click-modal="false"
    class="unified-drawer overlay-drawer"
    @close="onCancel"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <template #header>
      <div class="drawer-header">
        <slot name="title">
          <div class="drawer-title">
            {{ title }}
          </div>
        </slot>
      </div>
    </template>

    <div class="drawer-body">
      <slot />
    </div>

    <template
      v-if="showFooter"
      #footer
    >
      <slot name="footer">
        <div class="drawer-footer">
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
  </el-drawer>
</template>

<script setup lang="ts">
const props = withDefaults(
  defineProps<{
    modelValue: boolean
    title: string
    size?: string | number
    minWidth?: string | number
    loading?: boolean
    confirmText?: string
    cancelText?: string
    showFooter?: boolean
    showClose?: boolean
  }>(),
  {
    size: 560,
    minWidth: 383,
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

const minDrawerWidth = typeof props.minWidth === 'number' ? `${props.minWidth}px` : props.minWidth

const onCancel = () => {
  emit('update:modelValue', false)
  emit('cancel')
}
</script>

<style scoped lang="scss">
.drawer-header {
  width: 100%;
}

.drawer-title {
  color: #183560;
  font-size: 22px;
  font-weight: 700;
  line-height: 1.2;
}

.drawer-body {
  height: 100%;
}

.drawer-footer {
  display: flex;
  justify-content: center;
  gap: 14px;
  width: 100%;
}

.cancel-btn {
  flex: 1;
  height: 50px;
  font-size: 16px;
  border-radius: 0;
  background: #dce1e9;
  border-color: #dce1e9;
  color: #183560;
}

.confirm-btn {
  flex: 1;
  height: 50px;
  font-size: 16px;
  border-radius: 0;
  background: #183560;
  border-color: #183560;
}

:deep(.el-drawer) {
  border-left: 1px solid #cad5e5;
  min-width: v-bind(minDrawerWidth);
}

:deep(.el-drawer__body) {
  padding: 14px 16px 12px;
}

:deep(.el-drawer__footer) {
  padding: 8px 16px 16px;
  border-top: none;
}
</style>
