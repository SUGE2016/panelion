<template>
  <div class="pro-query-bar">
    <el-form
      :inline="true"
      :model="model"
      class="query-form"
      @submit.prevent
    >
      <slot />
      <div class="form-actions">
        <slot name="actions">
          <el-button
            type="primary"
            @click="$emit('search')"
          >
            查询
          </el-button>
          <el-button @click="$emit('reset')">
            重置
          </el-button>
        </slot>
        <slot name="extra-actions" />
      </div>
    </el-form>
  </div>
</template>

<script setup lang="ts">
defineProps<{
  model: Record<string, unknown>
}>()

defineEmits<{
  (e: 'search'): void
  (e: 'reset'): void
}>()
</script>

<style scoped lang="scss">
.pro-query-bar {
  padding: 14px 12px 10px;
  border-radius: 4px 4px 0 0;
}

.query-form {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
}

.form-actions {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 12px;
}

:deep(.el-form-item) {
  margin-right: 0;
  margin-bottom: 0;
}

:deep(.el-form-item__label) {
  color: #2d4663;
  font-size: 13px;
  font-weight: 500;
}

:deep(.el-input__wrapper),
:deep(.el-select__wrapper) {
  width: 180px;
}
</style>
